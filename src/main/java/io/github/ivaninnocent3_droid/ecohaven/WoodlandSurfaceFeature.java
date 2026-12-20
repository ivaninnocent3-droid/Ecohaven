package io.github.ivaninnocent3_droid.ecohaven;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

public final class WoodlandSurfaceFeature implements Feature {

    public static final MapCodec<WoodlandSurfaceFeature> CODEC =
            MapCodec.unit(new WoodlandSurfaceFeature());

    public static final ResourceKey<Feature> FEATURE_KEY =
            ResourceKey.create(
                    Registries.FEATURE,
                    Ecohaven.id("woodland_surface")
            );

    public static final ResourceKey<PlacedFeature> PLACED_FEATURE_KEY =
            ResourceKey.create(
                    Registries.PLACED_FEATURE,
                    Ecohaven.id("woodland_surface")
            );

    private static final float PATCHED_GRASS_CHANCE = 0.90F;
    private static final int COVER_SCAN_HEIGHT = 16;

    public static void register() {
        Registry.register(
                BuiltInRegistries.FEATURE_TYPE,
                Ecohaven.id("woodland_surface"),
                CODEC
        );
    }

    @Override
    public MapCodec<WoodlandSurfaceFeature> codec() {
        return CODEC;
    }

    @Override
    public boolean place(
            WorldGenLevel level,
            ChunkGenerator chunkGenerator,
            RandomSource random,
            BlockPos origin
    ) {
        Block patchedGrass = EcologyBlocks.patchedGrass();

        if (patchedGrass == null) {
            // Ecology (optional) is not installed: forest floors keep their
            // vanilla grass. Ecohaven.onInitialize logs this once.
            return false;
        }

        int startX = origin.getX() & ~15;
        int startZ = origin.getZ() & ~15;

        // Pass 1: ground and biome kind per column (0 = not wooded,
        // 1 = woodland, 2 = forest floor). This feature is in every
        // overworld biome, so chunks without wooded columns stop here.
        int[] groundY = new int[256];
        byte[] kind = new byte[256];
        boolean anyWooded = false;
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = startX + dx;
                int z = startZ + dz;
                int surfaceY = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
                groundY[dx * 16 + dz] = surfaceY;
                // Per-column biome check: the feature runs once per chunk
                // (no origin biome filter), so a chunk straddling a forest
                // edge converts exactly its woodland columns.
                Holder<Biome> biome = level.getBiome(new BlockPos(x, surfaceY, z));
                if (biome.is(FOREST_FLOOR)) {
                    kind[dx * 16 + dz] = 2;
                } else if (biome.unwrapKey().map(Ecohaven::isWoodland).orElse(false)) {
                    kind[dx * 16 + dz] = 1;
                } else {
                    continue;
                }
                anyWooded = true;
            }
        }
        if (!anyWooded) return false;

        // Pass 2: canopy cover per column (also non-wooded ones: a forest
        // column next to them still needs them for the clearing test).
        boolean[] covered = new boolean[256];
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                covered[dx * 16 + dz] = hasOverheadCover(level,
                        new BlockPos(startX + dx, groundY[dx * 16 + dz], startZ + dz));
            }
        }

        boolean changed = false;
        for (int dx = 0; dx < 16; dx++) {
            for (int dz = 0; dz < 16; dz++) {
                int x = startX + dx;
                int z = startZ + dz;
                BlockPos groundPos = new BlockPos(x, groundY[dx * 16 + dz], z);
                BlockState groundState = level.getBlockState(groundPos);

                if (!groundState.is(Blocks.GRASS_BLOCK)
                        && !groundState.is(Blocks.DIRT)) {
                    continue;
                }
                // The ground height is the floor under water: never grass a river, lake or sea bed.
                if (!level.getFluidState(groundPos.above()).isEmpty()) {
                    continue;
                }

                if (kind[dx * 16 + dz] == 0) {
                    continue;
                }
                boolean forest = kind[dx * 16 + dz] == 2;

                // Forests: patched everywhere except clearings (no cover
                // within CLEARING_RADIUS). Other wooded biomes (plains,
                // meadow, swamp…): patched only under cover.
                boolean patched = forest
                        ? !isClearing(covered, dx, dz)
                        : covered[dx * 16 + dz];

                BlockState replacement;
                if (patched) {
                    replacement = random.nextFloat() < PATCHED_GRASS_CHANCE
                            ? patchedGrass.defaultBlockState()
                            : Blocks.DIRT.defaultBlockState();
                } else {
                    replacement = Blocks.GRASS_BLOCK.defaultBlockState();
                }

                if (!groundState.equals(replacement)) {
                    level.setBlock(groundPos, replacement, 2);
                    changed = true;
                }
            }
        }

        return changed;
    }

    /**
     * A clearing column: no covered column within CLEARING_RADIUS (square).
     * Only this chunk's columns are looked at: neighbouring chunks may not
     * have their trees yet, and guessing either way would draw straight
     * lines along chunk borders. Canopy that grows over later is turned
     * patched at runtime by Ecology.
     */
    private static boolean isClearing(boolean[] covered, int cx, int cz) {
        for (int dx = Math.max(0, cx - CLEARING_RADIUS); dx <= Math.min(15, cx + CLEARING_RADIUS); dx++) {
            for (int dz = Math.max(0, cz - CLEARING_RADIUS); dz <= Math.min(15, cz + CLEARING_RADIUS); dz++) {
                if (covered[dx * 16 + dz]) return false;
            }
        }
        return true;
    }

    /** Ecology's forest biomes (vanilla forests, taigas, jungles, windswept forest). */
    public static final TagKey<Biome> FOREST_FLOOR = TagKey.create(Registries.BIOME,
            Identifier.fromNamespaceAndPath("ecology", "forest_floor"));
    /** Same radius as Ecology's runtime ForestFloor.CLEARING_RADIUS. */
    private static final int CLEARING_RADIUS = 3;

    private static boolean hasOverheadCover(
            WorldGenLevel level,
            BlockPos groundPos
    ) {
        BlockPos.MutableBlockPos checkPos =
                groundPos.mutable();

        for (int y = 1; y <= COVER_SCAN_HEIGHT; y++) {

            checkPos.set(
                    groundPos.getX(),
                    groundPos.getY() + y,
                    groundPos.getZ()
            );

            BlockState state =
                    level.getBlockState(checkPos);

            if (state.is(BlockTags.LEAVES)
                || state.is(BlockTags.LOGS)
                || state.getLightDampening() >= 15) {
            return true;
        }
        }

        return false;
    }
}