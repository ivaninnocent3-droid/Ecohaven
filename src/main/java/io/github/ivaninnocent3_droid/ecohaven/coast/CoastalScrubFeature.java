package io.github.ivaninnocent3_droid.ecohaven.coast;

import com.mojang.serialization.MapCodec;

import io.github.ivaninnocent3_droid.ecohaven.Ecohaven;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/**
 * Coastal scrub on exposed coasts, where {@link CoastalTreeFilter} keeps
 * trees out: low leaf shrubs, bushes, bracken (ferns), bramble (sweet
 * berries) and long grass in clumps, thinning out through the stunted-tree
 * band. Cold coasts lean to spruce shrubs and berries, dry ones to dry grass
 * and dead bushes with no ferns.
 *
 * Runs before vegetation, so the scrub claims the ground first. Bounded:
 * inland chunks stop after four cached openness lookups; otherwise a fixed
 * number of attempts, each a small clump within 2 blocks.
 */
public final class CoastalScrubFeature implements Feature {

    public static final MapCodec<CoastalScrubFeature> CODEC = MapCodec.unit(new CoastalScrubFeature());

    public static final ResourceKey<Feature> FEATURE_KEY =
            ResourceKey.create(Registries.FEATURE, Ecohaven.id("coastal_scrub"));
    public static final ResourceKey<PlacedFeature> PLACED_FEATURE_KEY =
            ResourceKey.create(Registries.PLACED_FEATURE, Ecohaven.id("coastal_scrub"));

    private static final int ATTEMPTS = 14;
    /** Clump chance at full scrub strength. */
    private static final float DENSITY = 0.85F;

    private enum Clump { SHRUB, BUSH, BRACKEN, BRAMBLE, GRASS, DRY_GRASS }

    public CoastalScrubFeature() {}

    /** Safe to call from both normal initialization and datagen initialization. */
    public static void register() {
        Identifier id = Ecohaven.id("coastal_scrub");
        if (!BuiltInRegistries.FEATURE_TYPE.containsKey(id)) {
            Registry.register(BuiltInRegistries.FEATURE_TYPE, id, CODEC);
        }
    }

    @Override
    public MapCodec<CoastalScrubFeature> codec() {
        return CODEC;
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        int chunkX = origin.getX() >> 4, chunkZ = origin.getZ() >> 4;
        if (CoastalExposure.chunkInland(level, generator, chunkX, chunkZ)) return false;

        boolean changed = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            int x = (chunkX << 4) + random.nextInt(16);
            int z = (chunkZ << 4) + random.nextInt(16);
            float strength = CoastalExposure.scrubFactor(CoastalExposure.at(level, generator, x, z));
            if (strength <= 0.0F || random.nextFloat() >= strength * DENSITY) continue;

            pos.set(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1, z);
            if (!isGround(level.getBlockState(pos)) || !level.isEmptyBlock(pos.above())) continue;

            Biome biome = level.getBiome(pos).value();
            changed |= placeClump(level, pos.immutable(), chooseClump(biome, random), biome, random);
        }
        return changed;
    }

    private static Clump chooseClump(Biome biome, RandomSource random) {
        float temperature = biome.getBaseTemperature();
        int roll = random.nextInt(100);
        if (!biome.hasPrecipitation() || temperature > 1.0F) {
            // Dry coasts: no ferns or brambles.
            return roll < 35 ? Clump.DRY_GRASS : roll < 65 ? Clump.BUSH : roll < 85 ? Clump.SHRUB : Clump.GRASS;
        }
        if (temperature < 0.3F) {
            return roll < 25 ? Clump.SHRUB : roll < 50 ? Clump.BRAMBLE : roll < 65 ? Clump.BRACKEN
                    : roll < 85 ? Clump.GRASS : Clump.BUSH;
        }
        return roll < 28 ? Clump.SHRUB : roll < 48 ? Clump.BUSH : roll < 72 ? Clump.BRACKEN
                : roll < 84 ? Clump.BRAMBLE : Clump.GRASS;
    }

    private static boolean placeClump(WorldGenLevel level, BlockPos center, Clump clump,
            Biome biome, RandomSource random) {
        if (clump == Clump.SHRUB) return placeShrub(level, center, biome, random);

        int plants = 3 + random.nextInt(6);
        boolean changed = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < plants; i++) {
            int x = center.getX() + (i == 0 ? 0 : random.nextInt(5) - 2);
            int z = center.getZ() + (i == 0 ? 0 : random.nextInt(5) - 2);
            pos.set(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1, z);
            if (Math.abs(pos.getY() - center.getY()) > 2) continue;
            if (!isGround(level.getBlockState(pos))) continue;
            BlockPos plantPos = pos.above();
            if (!level.isEmptyBlock(plantPos)) continue;
            changed |= placePlant(level, plantPos, plantFor(clump, random));
        }
        return changed;
    }

    private static BlockState plantFor(Clump clump, RandomSource random) {
        float roll = random.nextFloat();
        return switch (clump) {
            case BUSH -> roll < 0.8F ? Blocks.BUSH.defaultBlockState() : Blocks.SHORT_GRASS.defaultBlockState();
            case BRACKEN -> roll < 0.45F ? Blocks.LARGE_FERN.defaultBlockState()
                    : roll < 0.9F ? Blocks.FERN.defaultBlockState() : Blocks.BUSH.defaultBlockState();
            case BRAMBLE -> roll < 0.75F
                    ? Blocks.SWEET_BERRY_BUSH.defaultBlockState()
                            .setValue(SweetBerryBushBlock.AGE, 1 + random.nextInt(3))
                    : Blocks.BUSH.defaultBlockState();
            case GRASS -> roll < 0.55F ? Blocks.TALL_GRASS.defaultBlockState() : Blocks.SHORT_GRASS.defaultBlockState();
            case DRY_GRASS -> roll < 0.4F ? Blocks.TALL_DRY_GRASS.defaultBlockState()
                    : roll < 0.85F ? Blocks.SHORT_DRY_GRASS.defaultBlockState() : Blocks.DEAD_BUSH.defaultBlockState();
            case SHRUB -> Blocks.BUSH.defaultBlockState();
        };
    }

    /** Places a one- or two-block plant if it can survive there. */
    private static boolean placePlant(WorldGenLevel level, BlockPos pos, BlockState plant) {
        if (!plant.canSurvive(level, pos)) return false;
        if (plant.getBlock() instanceof DoublePlantBlock) {
            if (!level.isEmptyBlock(pos.above())) return false;
            DoublePlantBlock.placeAt(level, plant, pos, 2);
            return true;
        }
        return level.setBlock(pos, plant, 2);
    }

    /**
     * A low wind-cut shrub of persistent leaves: one or two blocks over the
     * centre and a few around it at ground level, with grass or bracken
     * at its foot.
     */
    private static boolean placeShrub(WorldGenLevel level, BlockPos center, Biome biome, RandomSource random) {
        BlockState leaves = shrubLeaves(biome, random);
        BlockPos base = center.above();
        boolean changed = setLeaves(level, base, leaves);
        if (!changed) return false;
        if (random.nextFloat() < 0.35F) setLeaves(level, base.above(), leaves);

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int sides = 1 + random.nextInt(4);
        for (int i = 0; i < sides; i++) {
            int dx = random.nextInt(3) - 1, dz = random.nextInt(3) - 1;
            if (dx == 0 && dz == 0) continue;
            pos.set(base.getX() + dx, base.getY(), base.getZ() + dz);
            if (!isGround(level.getBlockState(pos.below()))) continue;
            setLeaves(level, pos, leaves);
        }
        // Undergrowth at the shrub's foot.
        for (int i = 0; i < 3; i++) {
            int x = center.getX() + random.nextInt(5) - 2, z = center.getZ() + random.nextInt(5) - 2;
            pos.set(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z), z);
            if (Math.abs(pos.getY() - base.getY()) > 2 || !level.isEmptyBlock(pos)) continue;
            if (!isGround(level.getBlockState(pos.below()))) continue;
            placePlant(level, pos.immutable(), random.nextBoolean()
                    ? Blocks.SHORT_GRASS.defaultBlockState() : Blocks.FERN.defaultBlockState());
        }
        return true;
    }

    private static BlockState shrubLeaves(Biome biome, RandomSource random) {
        float temperature = biome.getBaseTemperature();
        var block = temperature < 0.3F ? Blocks.SPRUCE_LEAVES
                : !biome.hasPrecipitation() || temperature > 1.0F ? Blocks.ACACIA_LEAVES
                : random.nextFloat() < 0.8F ? Blocks.OAK_LEAVES : Blocks.BIRCH_LEAVES;
        return block.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
    }

    private static boolean setLeaves(WorldGenLevel level, BlockPos pos, BlockState leaves) {
        if (!level.isEmptyBlock(pos)) return false;
        return level.setBlock(pos, leaves, 2);
    }

    /** Soil the scrub grows on: grass, patched grass, dirt, podzol, coarse dirt, moss… (not sand). */
    private static boolean isGround(BlockState state) {
        return state.is(BlockTags.SUBSTRATE_OVERWORLD) && state.getFluidState().isEmpty();
    }
}
