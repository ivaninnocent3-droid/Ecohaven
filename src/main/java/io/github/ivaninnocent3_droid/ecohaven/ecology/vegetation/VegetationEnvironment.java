package io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

/**
 * What a plant would experience at one spot. All values are 0 … 1 except
 * {@code relief} (-1 … 1).
 *
 * @param shade    canopy and solid blocks overhead
 * @param moisture nearby water (weighted by distance and height above it),
 *                 climate humidity, hollows and wet ground
 * @param exposure wind and sun: ridges and altitude raise it, hollows lower
 *                 it (0.5 on flat lowland)
 * @param relief   ridge (+) or hollow (-): the spot against the mean height
 *                 of the 5×5 around it
 * @param slope    height range of the 5×5 around the spot (1 = 6+ blocks)
 * @param altitude height above sea level (0 up to 24 above, 1 at 144 above)
 * @param warmth   climate temperature at the spot, cooled by altitude
 * @param edge     forest edge: 1 where open ground meets canopy, 0 deep in
 *                 the open or deep in a forest
 * @param shelter  rocks, logs, stumps and trunks right beside the spot
 *                 (worldgen only; 0 at runtime)
 * @param lushness large-scale lushness ({@link Lushness}): 0 sparse … 1 lush
 * @param ground   the block the plant would stand on
 */
public record VegetationEnvironment(
        float shade,
        float moisture,
        float exposure,
        float relief,
        float slope,
        float altitude,
        float warmth,
        float edge,
        float shelter,
        float lushness,
        GroundType ground
) {
    private static final int CANOPY_SCAN_HEIGHT = 12;
    private static final int MOISTURE_SCAN_RADIUS = 4;
    private static final int TERRAIN_SCAN_RADIUS = 2;
    private static final int EDGE_DISTANCE = 5;
    private static final int SHELTER_RADIUS = 2;
    private static final float FULL_SLOPE_BLOCKS = 6.0F;
    private static final int ALTITUDE_START = 24;
    private static final float ALTITUDE_RANGE = 120.0F;

    /*
     * Vanilla's climate parameters mostly fall within these ranges (its biome
     * table splits temperature at -0.45 … 0.55, humidity at -0.35 … 0.3).
     */
    private static final float TEMPERATURE_MIN = -0.7F;
    private static final float TEMPERATURE_MAX = 0.8F;
    private static final float HUMIDITY_MIN = -0.6F;
    private static final float HUMIDITY_MAX = 0.6F;

    /**
     * Measures spots in one level. Make one per feature call or tick; it
     * holds the climate sampler.
     */
    public static final class Probe {
        private final LevelReader level;
        private final Heightmap.Types terrain;
        private final boolean shelter;
        private final Climate.Sampler climate;
        private final long seed;
        private final boolean hasSeed;
        private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        private Probe(LevelReader level, Heightmap.Types terrain, boolean shelter, ServerLevel serverLevel) {
            this.level = level;
            this.terrain = terrain;
            this.shelter = shelter;
            this.climate = climateSampler(serverLevel);
            this.hasSeed = serverLevel != null;
            this.seed = hasSeed ? serverLevel.getSeed() : 0L;
        }

        /**
         * During world generation: terrain from the frozen worldgen
         * heightmap, so trees and objects placed by earlier features don't
         * count as terrain (and anything standing above it is an object).
         */
        public static Probe worldgen(LevelReader level, ServerLevel serverLevel) {
            return new Probe(level, Heightmap.Types.OCEAN_FLOOR_WG, true, serverLevel);
        }

        /** In a loaded world (runtime spreading). Shelter isn't measured. */
        public static Probe runtime(ServerLevel level) {
            return new Probe(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, false, level);
        }

        /** The ground block's Y in this column (top terrain block). */
        public int groundY(int x, int z) {
            return level.getHeight(terrain, x, z) - 1;
        }

        /** Large-scale lushness at a column (0.5 if the level is unknown). */
        public float lushness(int x, int z) {
            return hasSeed ? Lushness.at(seed, x, z) : 0.5F;
        }

        public VegetationEnvironment measure(BlockPos groundPos, GroundType ground) {
            float shade = shade(groundPos);

            // Terrain shape from the 5×5 around the spot.
            int centreY = groundPos.getY();
            int minY = centreY;
            int maxY = centreY;
            int sum = 0;
            int samples = 0;
            for (int dx = -TERRAIN_SCAN_RADIUS; dx <= TERRAIN_SCAN_RADIUS; dx++) {
                for (int dz = -TERRAIN_SCAN_RADIUS; dz <= TERRAIN_SCAN_RADIUS; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    int y = groundY(groundPos.getX() + dx, groundPos.getZ() + dz);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                    sum += y;
                    samples++;
                }
            }
            float relief = Mth.clamp((centreY - sum / (float) samples) / 2.0F, -1.0F, 1.0F);
            float slope = Math.min(1.0F, (maxY - minY) / FULL_SLOPE_BLOCKS);
            float altitude = Mth.clamp((centreY - level.getSeaLevel() - ALTITUDE_START) / ALTITUDE_RANGE, 0.0F, 1.0F);

            float temperature = 0.5F;
            float humidity = 0.5F;
            if (climate != null) {
                temperature = normalise(climate.temperature().sampleValue(groundPos.getX(), centreY, groundPos.getZ()),
                        TEMPERATURE_MIN, TEMPERATURE_MAX);
                humidity = normalise(climate.humidity().sampleValue(groundPos.getX(), centreY, groundPos.getZ()),
                        HUMIDITY_MIN, HUMIDITY_MAX);
            }
            float warmth = Mth.clamp(temperature - 0.25F * altitude, 0.0F, 1.0F);

            float shelterValue = shelter ? shelter(groundPos) : 0.0F;
            float hollow = Math.max(0.0F, -relief);
            float moisture = Mth.clamp(
                    water(groundPos)
                            + 0.30F * (humidity - 0.5F)
                            + 0.20F * hollow
                            + ground.moisture()
                            + 0.05F * shelterValue,
                    0.0F, 1.0F);
            float exposure = Mth.clamp(0.5F + 0.4F * relief + 0.3F * altitude, 0.0F, 1.0F);

            return new VegetationEnvironment(shade, moisture, exposure, relief, slope, altitude, warmth,
                    edge(groundPos, shade), shelterValue, lushness(groundPos.getX(), groundPos.getZ()), ground);
        }

        /** Leaves, logs and solid blocks in the 12 blocks above the ground. */
        public float shade(BlockPos groundPos) {
            int points = 0;
            for (int y = 1; y <= CANOPY_SCAN_HEIGHT; y++) {
                BlockState state = level.getBlockState(cursor.set(groundPos.getX(), groundPos.getY() + y, groundPos.getZ()));
                if (state.is(BlockTags.LEAVES)) {
                    points += 2;
                } else if (state.is(BlockTags.LOGS)) {
                    points++;
                } else if (state.getLightDampening() >= 15) {
                    points += 2;
                }
            }
            return Math.min(1.0F, points / 8.0F);
        }

        /**
         * Water within 4 blocks, at the ground's height or up to 2 below it
         * (a bank 1 block above a river is wet, 3 blocks above it much less).
         */
        private float water(BlockPos groundPos) {
            float wet = 0.0F;
            int r2 = MOISTURE_SCAN_RADIUS * MOISTURE_SCAN_RADIUS;
            for (int dx = -MOISTURE_SCAN_RADIUS; dx <= MOISTURE_SCAN_RADIUS; dx++) {
                for (int dz = -MOISTURE_SCAN_RADIUS; dz <= MOISTURE_SCAN_RADIUS; dz++) {
                    int d2 = dx * dx + dz * dz;
                    if (d2 > r2) continue;
                    float near = 1.0F - (float) Math.sqrt(d2) / (MOISTURE_SCAN_RADIUS + 1);
                    for (int dy = 0; dy >= -2; dy--) {
                        cursor.set(groundPos.getX() + dx, groundPos.getY() + dy, groundPos.getZ() + dz);
                        if (level.getFluidState(cursor).is(FluidTags.WATER)) {
                            wet += near * (dy == 0 ? 1.0F : dy == -1 ? 0.7F : 0.4F);
                            break;
                        }
                    }
                }
            }
            return Math.min(1.0F, wet / 5.0F);
        }

        /**
         * Forest edge from 8 columns 5 blocks away: a column is covered when
         * leaves lie 2–12 blocks above its terrain. Open spot → edge = share
         * of covered columns (½ or more = 1); shaded spot → share of open ones.
         *
         * <p>Block reads, not the leaf heightmaps: during worldgen those may
         * be missing in neighbouring chunks, and getHeight would then build
         * them on another thread's chunk.
         */
        private float edge(BlockPos groundPos, float shade) {
            int covered = 0;
            for (int i = 0; i < 8; i++) {
                double angle = i * Math.PI / 4.0;
                int x = groundPos.getX() + (int) Math.round(Math.cos(angle) * EDGE_DISTANCE);
                int z = groundPos.getZ() + (int) Math.round(Math.sin(angle) * EDGE_DISTANCE);
                if (hasCanopy(x, z)) {
                    covered++;
                }
            }
            float coveredShare = covered / 8.0F;
            float contrast = shade < 0.5F ? coveredShare : 1.0F - coveredShare;
            return Math.min(1.0F, contrast * 2.0F);
        }

        private boolean hasCanopy(int x, int z) {
            int terrainY = groundY(x, z);
            for (int y = terrainY + 2; y <= terrainY + CANOPY_SCAN_HEIGHT; y++) {
                if (level.getBlockState(cursor.set(x, y, z)).is(BlockTags.LEAVES)) {
                    return true;
                }
            }
            return false;
        }

        /**
         * Solid non-leaf blocks standing above the terrain within 2 blocks
         * (1–2 blocks up): fallen logs, rocks, stumps, trunks. Needs the
         * worldgen heightmap, which ignores them.
         */
        private float shelter(BlockPos groundPos) {
            int blocks = 0;
            for (int dx = -SHELTER_RADIUS; dx <= SHELTER_RADIUS; dx++) {
                for (int dz = -SHELTER_RADIUS; dz <= SHELTER_RADIUS; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    int x = groundPos.getX() + dx;
                    int z = groundPos.getZ() + dz;
                    int terrainY = groundY(x, z);
                    for (int dy = 1; dy <= 2; dy++) {
                        int y = groundPos.getY() + dy;
                        if (y <= terrainY) continue;
                        BlockState state = level.getBlockState(cursor.set(x, y, z));
                        if (!state.isAir() && !state.canBeReplaced() && !state.is(BlockTags.LEAVES)
                                && state.getFluidState().isEmpty()) {
                            blocks++;
                            break;
                        }
                    }
                }
            }
            return Math.min(1.0F, blocks / 4.0F);
        }
    }

    private static float normalise(float value, float min, float max) {
        return Mth.clamp((value - min) / (max - min), 0.0F, 1.0F);
    }

    private record CachedSampler(RandomState state, Climate.Sampler sampler) {}

    private static volatile CachedSampler cached;

    /**
     * The level's climate sampler (temperature and humidity noise, smooth
     * across biome borders), or {@code null} if unavailable. Uncached and
     * stateless, so it can be shared between worldgen threads.
     */
    private static Climate.Sampler climateSampler(ServerLevel level) {
        if (level == null) return null;
        RandomState state = level.getChunkSource().randomState();
        CachedSampler current = cached;
        if (current == null || current.state() != state) {
            current = new CachedSampler(state, state.createClimateSampler(SamplerContext.EMPTY_UNCACHED));
            cached = current;
        }
        return current.sampler();
    }
}
