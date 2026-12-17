package io.github.ivaninnocent3_droid.ecohaven;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/**
 * Generates small biome-aware details on suitable ground surfaces.
 *
 * The feature deliberately uses a bounded number of attempts per chunk and
 * only performs shade/moisture scans after a detail type has been selected.
 * It does not reshape terrain or scan neighbouring chunks.
 */
public final class GroundFeature implements Feature {

    public static final MapCodec<GroundFeature> CODEC =
            MapCodec.unit(new GroundFeature());

    public static final ResourceKey<Feature> FEATURE_KEY =
            ResourceKey.create(Registries.FEATURE, Ecohaven.id("ground_details"));

    public static final ResourceKey<PlacedFeature> PLACED_FEATURE_KEY =
            ResourceKey.create(Registries.PLACED_FEATURE, Ecohaven.id("ground_details"));

    private static final int SHADE_SCAN_HEIGHT = 8;
    private static final int MOISTURE_SCAN_RADIUS = 2;


    private enum Detail {
        MOSS, MUSHROOM, SOIL, MUD, CLAY, ORCHID, MOSS_CLEARING, THICKET
    }

    /** Moss clearings need a dense canopy over the centre. */
    private static final float CLEARING_MIN_SHADE = 0.6F;
    /** Thickets need open sky over the centre... */
    private static final float THICKET_MAX_SHADE = 0.25F;
    /** ...and at least this many of 8 surrounding samples under canopy. */
    private static final int THICKET_MIN_SHADED_SAMPLES = 2;
    private static final int THICKET_EDGE_DISTANCE = 5;

    public GroundFeature() {}

    public static void register() {
        Registry.register(
                BuiltInRegistries.FEATURE_TYPE,
                Ecohaven.id("ground_details"),
                CODEC
        );
    }

    @Override
    public MapCodec<GroundFeature> codec() {
        return CODEC;
    }

    @Override
    public boolean place(
            WorldGenLevel level,
            ChunkGenerator chunkGenerator,
            RandomSource random,
            BlockPos origin
    ) {
        int startX = origin.getX() & ~15;
        int startZ = origin.getZ() & ~15;
        boolean changed = false;

        // Each attempt uses the profile of the biome it lands in (no origin
        // biome filter), kept with probability attempts / max attempts so
        // every biome keeps its configured density. Using the origin's
        // profile made whole chunks follow one biome at biome borders.
        int maxAttempts = GroundFeatureProfiles.maxAttemptsPerChunk();
        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            int x = startX + random.nextInt(16);
            int z = startZ + random.nextInt(16);
            int surfaceY = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
            BlockPos groundPos = new BlockPos(x, surfaceY, z);

            var biomeKey = level.getBiome(groundPos).unwrapKey();
            GroundFeatureProfiles.Profile profile = biomeKey.isEmpty()
                    ? null
                    : GroundFeatureProfiles.profileFor(biomeKey.get());
            if (profile == null || profile.totalWeight() == 0
                    || random.nextInt(maxAttempts) >= profile.attemptsPerChunk()) {
                continue;
            }

            BlockState ground = level.getBlockState(groundPos);

            if (!isSuitableGround(ground) || !level.getBlockState(groundPos.above()).isAir()) {
                continue;
            }

            Detail detail = chooseDetail(profile, random);
            if (detail == null) {
                continue;
            }

            changed |= switch (detail) {
                case MOSS -> placeMoss(level, groundPos, ground, random);
                case MUSHROOM -> placeMushroom(level, groundPos, random);
                case SOIL -> placeSoilPatch(level, groundPos, ground, random);
                case MUD -> placeWetSoil(level, groundPos, ground, Blocks.MUD, random);
                case CLAY -> placeWetSoil(level, groundPos, ground, Blocks.CLAY, random);
                case ORCHID -> placeOrchid(level, groundPos);
                case MOSS_CLEARING -> placeMossClearing(level, groundPos, random);
                case THICKET -> placeThicket(level, groundPos, random);
            };
        }

        return changed;
    }

    private static Detail chooseDetail(
            GroundFeatureProfiles.Profile profile,
            RandomSource random
    ) {
        int roll = random.nextInt(profile.totalWeight());
        roll -= profile.mossWeight();
        if (roll < 0) return Detail.MOSS;
        roll -= profile.mushroomWeight();
        if (roll < 0) return Detail.MUSHROOM;
        roll -= profile.soilWeight();
        if (roll < 0) return Detail.SOIL;
        roll -= profile.mudWeight();
        if (roll < 0) return Detail.MUD;
        roll -= profile.clayWeight();
        if (roll < 0) return Detail.CLAY;
        roll -= profile.orchidWeight();
        if (roll < 0) return Detail.ORCHID;
        roll -= profile.mossClearingWeight();
        if (roll < 0) return Detail.MOSS_CLEARING;
        return Detail.THICKET;
    }

    private static boolean isSuitableGround(BlockState state) {
        return isSoftSoil(state)
                || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.PODZOL)
                || state.is(Blocks.ROOTED_DIRT)
                || state.is(Blocks.MOSS_BLOCK)
                || state.is(Blocks.MUD)
                || state.is(Blocks.MYCELIUM);
    }

    /**
     * Grass, dirt and Ecology's patched grass. This feature runs after the
     * woodland surface, so covered forest floor is usually patched grass.
     */
    private static boolean isSoftSoil(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK)
                || state.is(Blocks.DIRT)
                || EcologyBlocks.isPatchedGrass(state);
    }

    private static boolean placeMoss(
            WorldGenLevel level, BlockPos groundPos, BlockState ground, RandomSource random
    ) {
        float shade = calculateShade(level, groundPos);
        float moisture = calculateMoisture(level, groundPos);
        if (shade < 0.20F && moisture < 0.20F) {
            return false;
        }

        if (random.nextInt(5) == 0
                && isSoftSoil(ground)
                && (shade >= 0.35F || moisture >= 0.45F)) {
            return level.setBlock(groundPos, Blocks.MOSS_BLOCK.defaultBlockState(), 2);
        }

        return placeAbove(level, groundPos, Blocks.MOSS_CARPET.defaultBlockState());
    }

    private static boolean placeMushroom(
            WorldGenLevel level, BlockPos groundPos, RandomSource random
    ) {
        if (calculateShade(level, groundPos) < 0.35F
                && calculateMoisture(level, groundPos) < 0.30F) {
            return false;
        }
        Block mushroom = random.nextBoolean() ? Blocks.BROWN_MUSHROOM : Blocks.RED_MUSHROOM;
        return placeAbove(level, groundPos, mushroom.defaultBlockState());
    }

    private static boolean placeSoilPatch(
            WorldGenLevel level, BlockPos groundPos, BlockState ground, RandomSource random
    ) {
        if (!isSoftSoil(ground)) {
            return false;
        }
        Block replacement = switch (random.nextInt(3)) {
            case 0 -> Blocks.COARSE_DIRT;
            case 1 -> Blocks.PODZOL;
            default -> Blocks.ROOTED_DIRT;
        };
        return level.setBlock(groundPos, replacement.defaultBlockState(), 2);
    }

    private static boolean placeWetSoil(
            WorldGenLevel level, BlockPos groundPos, BlockState ground,
            Block replacement, RandomSource random
    ) {
        if (!isSoftSoil(ground)
                || !hasNearbyWater(level, groundPos)) {
            return false;
        }
        // Clay is less common than mud, even in wet biomes.
        if (replacement == Blocks.CLAY && random.nextInt(3) != 0) {
            return false;
        }
        return level.setBlock(groundPos, replacement.defaultBlockState(), 2);
    }

    private static boolean placeOrchid(WorldGenLevel level, BlockPos groundPos) {
        return placeAbove(level, groundPos, Blocks.BLUE_ORCHID.defaultBlockState());
    }

    /**
     * A ragged patch (radius 2-4) of moss blocks with some moss carpet, only
     * under a dense canopy. Converts soft soil, podzol and coarse dirt;
     * keeps whatever already stands on the ground.
     */
    private static boolean placeMossClearing(WorldGenLevel level, BlockPos center, RandomSource random) {
        if (calculateShade(level, center) < CLEARING_MIN_SHADE) return false;

        int radius = 2 + random.nextInt(3);
        boolean changed = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                float edge = radius - random.nextFloat() * 1.5F;
                if (dx * dx + dz * dz > edge * edge) continue;
                int x = center.getX() + dx;
                int z = center.getZ() + dz;
                pos.set(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1, z);
                if (Math.abs(pos.getY() - center.getY()) > 2) continue;
                BlockState ground = level.getBlockState(pos);
                if (!isSoftSoil(ground) && !ground.is(Blocks.PODZOL) && !ground.is(Blocks.COARSE_DIRT)) continue;

                level.setBlock(pos, Blocks.MOSS_BLOCK.defaultBlockState(), 2);
                changed = true;
                BlockPos above = pos.above();
                if (level.isEmptyBlock(above) && random.nextFloat() < 0.35F) {
                    level.setBlock(above, Blocks.MOSS_CARPET.defaultBlockState(), 2);
                }
            }
        }
        return changed;
    }

    /**
     * A cluster of bushes at a forest edge: the centre is open, but canopy
     * lies a few blocks away in at least two directions (or a clearing).
     * Cold biomes get mostly sweet berries; elsewhere bushes with some
     * berries, rose bushes, and firefly bushes near water.
     */
    private static boolean placeThicket(WorldGenLevel level, BlockPos center, RandomSource random) {
        if (calculateShade(level, center) > THICKET_MAX_SHADE) return false;
        int shaded = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4.0;
            int x = center.getX() + (int) Math.round(Math.cos(angle) * THICKET_EDGE_DISTANCE);
            int z = center.getZ() + (int) Math.round(Math.sin(angle) * THICKET_EDGE_DISTANCE);
            pos.set(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1, z);
            if (calculateShade(level, pos) >= 0.5F) shaded++;
        }
        if (shaded < THICKET_MIN_SHADED_SAMPLES) return false;

        boolean cold = level.getBiome(center).value().getBaseTemperature() < 0.4F;
        boolean wet = hasNearbyWater(level, center);
        int plants = 3 + random.nextInt(5);
        boolean changed = false;
        for (int i = 0; i < plants; i++) {
            int x = center.getX() + random.nextInt(5) - 2;
            int z = center.getZ() + random.nextInt(5) - 2;
            pos.set(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1, z);
            if (Math.abs(pos.getY() - center.getY()) > 2) continue;
            BlockState ground = level.getBlockState(pos);
            if (!isSuitableGround(ground)) continue;
            BlockPos plantPos = pos.above();
            if (!level.isEmptyBlock(plantPos)) continue;

            float roll = random.nextFloat();
            BlockState plant;
            if (cold) {
                plant = roll < 0.65F ? berryBush(random) : Blocks.BUSH.defaultBlockState();
            } else if (roll < 0.55F) {
                plant = Blocks.BUSH.defaultBlockState();
            } else if (roll < 0.75F) {
                plant = berryBush(random);
            } else if (roll < 0.87F && wet) {
                plant = Blocks.FIREFLY_BUSH.defaultBlockState();
            } else if (roll < 0.95F) {
                // Rose bush: two blocks tall.
                BlockState rose = Blocks.ROSE_BUSH.defaultBlockState();
                if (level.isEmptyBlock(plantPos.above()) && rose.canSurvive(level, plantPos)) {
                    DoublePlantBlock.placeAt(level, rose, plantPos, 2);
                    changed = true;
                }
                continue;
            } else {
                plant = Blocks.BUSH.defaultBlockState();
            }
            if (plant.canSurvive(level, plantPos)) {
                level.setBlock(plantPos, plant, 2);
                changed = true;
            }
        }
        return changed;
    }

    private static BlockState berryBush(RandomSource random) {
        return Blocks.SWEET_BERRY_BUSH.defaultBlockState()
                .setValue(SweetBerryBushBlock.AGE, 1 + random.nextInt(3));
    }

    private static boolean placeAbove(
            WorldGenLevel level, BlockPos groundPos, BlockState state
    ) {
        BlockPos plantPos = groundPos.above();
        if (!level.getBlockState(plantPos).isAir() || !state.canSurvive(level, plantPos)) {
            return false;
        }
        return level.setBlock(plantPos, state, 2);
    }

    private static float calculateShade(WorldGenLevel level, BlockPos groundPos) {
        BlockPos.MutableBlockPos checkPos = groundPos.mutable();
        int shadePoints = 0;
        for (int y = 1; y <= SHADE_SCAN_HEIGHT; y++) {
            checkPos.set(groundPos.getX(), groundPos.getY() + y, groundPos.getZ());
            BlockState state = level.getBlockState(checkPos);
            if (state.is(BlockTags.LEAVES) || state.getLightDampening() >= 15) {
                shadePoints += 2;
            } else if (state.is(BlockTags.LOGS)) {
                shadePoints++;
            }
        }
        return Math.min(1.0F, shadePoints / 8.0F);
    }

    private static float calculateMoisture(WorldGenLevel level, BlockPos groundPos) {
        if (level.getFluidState(groundPos).is(FluidTags.WATER)) {
            return 1.0F;
        }
        int waterSamples = 0;
        int samples = 0;
        BlockPos.MutableBlockPos checkPos = groundPos.mutable();
        for (int dx = -MOISTURE_SCAN_RADIUS; dx <= MOISTURE_SCAN_RADIUS; dx++) {
            for (int dz = -MOISTURE_SCAN_RADIUS; dz <= MOISTURE_SCAN_RADIUS; dz++) {
                if (dx * dx + dz * dz > MOISTURE_SCAN_RADIUS * MOISTURE_SCAN_RADIUS) {
                    continue;
                }
                checkPos.set(groundPos.getX() + dx, groundPos.getY(), groundPos.getZ() + dz);
                samples++;
                if (level.getFluidState(checkPos).is(FluidTags.WATER)) {
                    waterSamples++;
                } else {
                    checkPos.move(0, 1, 0);
                    if (level.getFluidState(checkPos).is(FluidTags.WATER)) {
                        waterSamples++;
                    }
                }
            }
        }
        return samples == 0 ? 0.0F : waterSamples / (float) samples;
    }

    private static boolean hasNearbyWater(WorldGenLevel level, BlockPos groundPos) {
        BlockPos.MutableBlockPos checkPos = groundPos.mutable();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.abs(dx) + Math.abs(dz) > 3) continue;
                checkPos.set(groundPos.getX() + dx, groundPos.getY(), groundPos.getZ() + dz);
                if (level.getFluidState(checkPos).is(FluidTags.WATER)) return true;
                checkPos.move(0, 1, 0);
                if (level.getFluidState(checkPos).is(FluidTags.WATER)) return true;
            }
        }
        return false;
    }
}
