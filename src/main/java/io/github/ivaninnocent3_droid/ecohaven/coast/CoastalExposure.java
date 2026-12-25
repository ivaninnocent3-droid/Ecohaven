package io.github.ivaninnocent3_droid.ecohaven.coast;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * How exposed a spot is to the open sea, from the biomes around it. Works on
 * any terrain: it only reads the generator's biome source (ocean, beach,
 * stony shore and {@code #c:is_stony_shores} biomes such as Ecoscape's rock pools), never blocks or heightmaps, so it can look past the
 * chunks a feature may touch.
 *
 * Two measures:
 * <ul>
 *   <li><b>openness</b>: the share of 16 rays that meet ocean within
 *   {@link #OPEN_RADIUS} blocks, on a {@link #CELL}-block grid, interpolated.
 *   An open coast faces the sea over a wide angle; an estuary, a narrow
 *   inlet or a lake shore barely does, so they stay sheltered.</li>
 *   <li><b>distance</b> to the nearest ocean, beach or stony shore biome
 *   (4-block biome resolution), only measured where openness is above zero.</li>
 * </ul>
 *
 * The bands follow from these: within {@link #scrubWidth} of the shore no
 * trees grow (scrub, bracken, bramble, grass), then over
 * {@link #transitionWidth} trees come back small and sparse.
 *
 * Bounded: biome lookups are memoised per thread (one direct-mapped table
 * for biome cells, one for openness cells), and inland chunks stop at four
 * cached openness values.
 */
public final class CoastalExposure {

    /** Openness grid spacing, in blocks. */
    private static final int CELL = 16;
    private static final int RAYS = 16;
    private static final int OPEN_RADIUS = 96;
    private static final int OPEN_STEP = 16;
    /** The distance search reaches this far; beyond it a spot is inland. */
    private static final int MAX_DISTANCE = 64;
    private static final int DIST_RAYS = 12;
    private static final int DIST_STEP = 4;

    /** Openness where the shore starts to count as exposed, and fully exposed. */
    private static final float SHELTERED = 0.10F;
    private static final float EXPOSED = 0.40F;
    /** Treeless band width on a fully exposed coast, in blocks. */
    private static final float MAX_SCRUB = 24.0F;
    /** Width of the stunted-tree band behind it, fully exposed. */
    private static final float MAX_TRANSITION = 26.0F;
    /** The band edges wander by up to this many blocks. */
    private static final float EDGE_JITTER = 5.0F;

    /** A spot's coastal measures. {@code exposure} is 0 when sheltered or inland. */
    public record Shore(float distance, float openness, float exposure) {
        public static final Shore INLAND = new Shore(Float.MAX_VALUE, 0.0F, 0.0F);

        public boolean inland() {
            return exposure <= 0.0F;
        }

        public float scrubWidth() {
            return MAX_SCRUB * exposure;
        }

        public float transitionWidth() {
            return MAX_TRANSITION * exposure;
        }
    }

    private static final byte LAND = 1, SHORE = 2, OCEAN = 3;

    /** Conventional tag for rocky shores, e.g. Ecoscape's rock pools (ocean-side too, so they count as shore). */
    private static final net.minecraft.tags.TagKey<Biome> STONY_SHORES = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.BIOME,
            net.minecraft.resources.Identifier.fromNamespaceAndPath("c", "is_stony_shores"));

    private CoastalExposure() {}

    /** The coastal measures at a column. */
    public static Shore at(WorldGenLevel level, ChunkGenerator generator, int x, int z) {
        Resolver resolver = Resolver.of(level, generator);
        if (resolver == null) return Shore.INLAND;

        int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL);
        float fx = (x - cx * CELL) / (float) CELL, fz = (z - cz * CELL) / (float) CELL;
        float o00 = resolver.openness(cx, cz), o10 = resolver.openness(cx + 1, cz);
        float o01 = resolver.openness(cx, cz + 1), o11 = resolver.openness(cx + 1, cz + 1);
        if (Math.max(Math.max(o00, o10), Math.max(o01, o11)) <= 0.0F) return Shore.INLAND;
        float openness = lerp(fz, lerp(fx, o00, o10), lerp(fx, o01, o11));
        float exposure = smoothstep(SHELTERED, EXPOSED, openness);
        if (exposure <= 0.0F) return new Shore(Float.MAX_VALUE, openness, 0.0F);

        float distance = resolver.distance(x, z);
        if (distance > MAX_DISTANCE) return new Shore(distance, openness, 0.0F);
        // Roughen the band edges so they don't follow the biome border.
        distance += EDGE_JITTER * jitter(x, z);
        return new Shore(Math.max(0.0F, distance), openness, exposure);
    }

    /**
     * Full-size tree share at a spot, 0 … 1: 0 in the scrub band, rising
     * through the transition band, 1 beyond it and away from exposed coasts.
     */
    public static float treeFactor(Shore shore) {
        if (shore.inland()) return 1.0F;
        float scrub = shore.scrubWidth();
        if (shore.distance() < scrub) return 0.0F;
        float t = (shore.distance() - scrub) / Math.max(1.0F, shore.transitionWidth());
        return t >= 1.0F ? 1.0F : t;
    }

    /** Scrub strength at a spot, 0 … 1: 1 in the scrub band, fading through the transition band. */
    public static float scrubFactor(Shore shore) {
        if (shore.inland()) return 0.0F;
        float t = treeFactor(shore);
        return shore.distance() < shore.scrubWidth() ? 1.0F : (1.0F - t) * 0.6F;
    }

    /** Quick test for a whole chunk: true when none of its openness cells sees the sea. */
    public static boolean chunkInland(WorldGenLevel level, ChunkGenerator generator, int chunkX, int chunkZ) {
        Resolver resolver = Resolver.of(level, generator);
        if (resolver == null) return true;
        int c0x = Math.floorDiv(chunkX << 4, CELL), c0z = Math.floorDiv(chunkZ << 4, CELL);
        int c1x = Math.floorDiv((chunkX << 4) + 15, CELL) + 1, c1z = Math.floorDiv((chunkZ << 4) + 15, CELL) + 1;
        for (int cx = c0x; cx <= c1x; cx++) {
            for (int cz = c0z; cz <= c1z; cz++) {
                if (resolver.openness(cx, cz) > SHELTERED * 0.5F) return false;
            }
        }
        return true;
    }

    private static float lerp(float t, float a, float b) {
        return a + t * (b - a);
    }

    private static float smoothstep(float edge0, float edge1, float v) {
        float t = Math.clamp((v - edge0) / (edge1 - edge0), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    /** Smooth value noise in [-1, 1] on an 8-block lattice, seed-independent. */
    private static float jitter(int x, int z) {
        int gx = x >> 3, gz = z >> 3;
        float fx = (x & 7) / 8.0F, fz = (z & 7) / 8.0F;
        float v = lerp(fz, lerp(fx, hash(gx, gz), hash(gx + 1, gz)),
                lerp(fx, hash(gx, gz + 1), hash(gx + 1, gz + 1)));
        return v * 2.0F - 1.0F;
    }

    private static float hash(int x, int z) {
        long h = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        h ^= h >>> 29;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 32;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }

    /**
     * Per-thread biome resolver with memo tables, rebuilt when the world's
     * random state (or generator) changes.
     */
    private static final class Resolver {
        private static final int BIOME_BITS = 14, OPEN_BITS = 11;
        private static final ThreadLocal<Resolver> CURRENT = new ThreadLocal<>();

        private final RandomState state;
        private final ChunkGenerator generator;
        private final BiomeResolver biomes;
        private final int seaQuartY;
        private final long[] biomeKeys = new long[1 << BIOME_BITS];
        private final byte[] biomeValues = new byte[1 << BIOME_BITS];
        private final long[] openKeys = new long[1 << OPEN_BITS];
        private final float[] openValues = new float[1 << OPEN_BITS];

        private Resolver(RandomState state, ChunkGenerator generator) {
            this.state = state;
            this.generator = generator;
            this.biomes = generator.getBiomeSource().createUncachedResolver(state);
            this.seaQuartY = QuartPos.fromBlock(generator.getSeaLevel());
            java.util.Arrays.fill(biomeKeys, Long.MIN_VALUE);
            java.util.Arrays.fill(openKeys, Long.MIN_VALUE);
        }

        static Resolver of(WorldGenLevel level, ChunkGenerator generator) {
            if (level.getLevel() == null) return null;
            RandomState state = level.getLevel().getChunkSource().randomState();
            Resolver current = CURRENT.get();
            if (current == null || current.state != state || current.generator != generator) {
                current = new Resolver(state, generator);
                CURRENT.set(current);
            }
            return current;
        }

        /** Classification of the biome at a block column, at sea level. */
        byte kind(int x, int z) {
            int qx = QuartPos.fromBlock(x), qz = QuartPos.fromBlock(z);
            long key = ((long) qx << 32) ^ (qz & 0xFFFFFFFFL);
            int slot = (int) (mix(key) & ((1 << BIOME_BITS) - 1));
            if (biomeKeys[slot] == key) return biomeValues[slot];
            Holder<Biome> biome = biomes.getNoiseBiome(qx, seaQuartY, qz);
            byte kind = biome.is(BiomeTags.IS_OCEAN) ? OCEAN
                    : biome.is(BiomeTags.IS_BEACH) || biome.is(Biomes.STONY_SHORE) || biome.is(STONY_SHORES) ? SHORE
                    : LAND;
            biomeKeys[slot] = key;
            biomeValues[slot] = kind;
            return kind;
        }

        /** Share of rays from a grid cell corner that meet ocean within OPEN_RADIUS. */
        float openness(int cx, int cz) {
            long key = ((long) cx << 32) ^ (cz & 0xFFFFFFFFL);
            int slot = (int) (mix(key) & ((1 << OPEN_BITS) - 1));
            if (openKeys[slot] == key) return openValues[slot];
            int x0 = cx * CELL, z0 = cz * CELL;
            int open = 0;
            for (int i = 0; i < RAYS; i++) {
                double a = i * (Math.PI * 2 / RAYS);
                double dx = Math.cos(a), dz = Math.sin(a);
                for (int r = OPEN_STEP; r <= OPEN_RADIUS; r += OPEN_STEP) {
                    if (kind(x0 + (int) Math.round(dx * r), z0 + (int) Math.round(dz * r)) == OCEAN) {
                        open++;
                        break;
                    }
                }
            }
            float value = open / (float) RAYS;
            openKeys[slot] = key;
            openValues[slot] = value;
            return value;
        }

        /** Distance to the nearest ocean or shore biome along 12 rays, capped past MAX_DISTANCE. */
        float distance(int x, int z) {
            if (kind(x, z) != LAND) return 0.0F;
            float best = Float.MAX_VALUE;
            for (int i = 0; i < DIST_RAYS; i++) {
                double a = (i + 0.5) * (Math.PI * 2 / DIST_RAYS);
                double dx = Math.cos(a), dz = Math.sin(a);
                for (int r = DIST_STEP; r <= MAX_DISTANCE && r < best; r += DIST_STEP) {
                    if (kind(x + (int) Math.round(dx * r), z + (int) Math.round(dz * r)) != LAND) {
                        best = r;
                        break;
                    }
                }
            }
            return best;
        }

        private static long mix(long h) {
            h ^= h >>> 33;
            h *= 0xFF51AFD7ED558CCDL;
            h ^= h >>> 33;
            return h;
        }
    }
}
