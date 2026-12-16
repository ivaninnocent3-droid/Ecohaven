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
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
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
        MOSS, MUSHROOM, STONE, SOIL, MUD, CLAY, ORCHID
    }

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
        var biomeKey = level.getBiome(origin).unwrapKey();
        if (biomeKey.isEmpty()) {
            return false;
        }

        GroundFeatureProfiles.Profile profile =
                GroundFeatureProfiles.profileFor(biomeKey.get());
        if (profile == null || profile.totalWeight() == 0) {
            return false;
        }

        int startX = origin.getX() & ~15;
        int startZ = origin.getZ() & ~15;
        boolean changed = false;

        for (int attempt = 0; attempt < profile.attemptsPerChunk(); attempt++) {
            int x = startX + random.nextInt(16);
            int z = startZ + random.nextInt(16);
            int surfaceY = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
            BlockPos groundPos = new BlockPos(x, surfaceY, z);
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
                case STONE -> placeStone(level, groundPos, profile, random);
                case SOIL -> placeSoilPatch(level, groundPos, ground, random);
                case MUD -> placeWetSoil(level, groundPos, ground, Blocks.MUD, random);
                case CLAY -> placeWetSoil(level, groundPos, ground, Blocks.CLAY, random);
                case ORCHID -> placeOrchid(level, groundPos);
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
        roll -= profile.stoneWeight();
        if (roll < 0) return Detail.STONE;
        roll -= profile.soilWeight();
        if (roll < 0) return Detail.SOIL;
        roll -= profile.mudWeight();
        if (roll < 0) return Detail.MUD;
        roll -= profile.clayWeight();
        if (roll < 0) return Detail.CLAY;
        return Detail.ORCHID;
    }

    private static boolean isSuitableGround(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK)
                || state.is(Blocks.DIRT)
                || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.PODZOL)
                || state.is(Blocks.ROOTED_DIRT)
                || state.is(Blocks.MOSS_BLOCK)
                || state.is(Blocks.MUD)
                || state.is(Blocks.MYCELIUM);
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
                && (ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.DIRT))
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

    private static boolean placeStone(
            WorldGenLevel level,
            BlockPos groundPos,
            GroundFeatureProfiles.Profile profile,
            RandomSource random
    ) {
        GroundFeatureProfiles.StonePalette palette =
                GroundFeatureProfiles.stonePaletteFor(profile.biome());
        if (palette.totalWeight() <= 0) {
            return false;
        }

        int roll = random.nextInt(palette.totalWeight());
        Block slab;
        if ((roll -= palette.stoneWeight()) < 0) {
            slab = Blocks.STONE_SLAB;
        } else if ((roll -= palette.cobblestoneWeight()) < 0) {
            slab = Blocks.COBBLESTONE_SLAB;
        } else if ((roll -= palette.andesiteWeight()) < 0) {
            slab = Blocks.ANDESITE_SLAB;
        } else if ((roll -= palette.dioriteWeight()) < 0) {
            slab = Blocks.DIORITE_SLAB;
        } else if ((roll -= palette.graniteWeight()) < 0) {
            slab = Blocks.GRANITE_SLAB;
        } else if ((roll -= palette.tuffWeight()) < 0) {
            slab = Blocks.TUFF_SLAB;
        } else {
            slab = Blocks.STONE_BRICK_SLAB;
        }

        // Humidity is an independent condition modifier. Biome humidity
        // supplies the baseline; nearby water adds a local microclimate bonus.
        float humidity = Math.min(
                1.0F,
                palette.humidity() * 0.70F
                        + calculateMoisture(level, groundPos) * 0.30F
        );
        float mossChance = humidity * 0.65F;

        // Vanilla has a mossy cobblestone block but no mossy cobblestone slab.
        // Use the full block for that variant; other stone fragments remain slabs.
        if (slab == Blocks.COBBLESTONE_SLAB && random.nextFloat() < mossChance) {
            return placeAbove(
                    level,
                    groundPos,
                    Blocks.MOSSY_COBBLESTONE.defaultBlockState()
            );
        }

        if (slab == Blocks.STONE_BRICK_SLAB && random.nextFloat() < mossChance) {
            slab = Blocks.MOSSY_STONE_BRICK_SLAB;
        }

        BlockState state = slab.defaultBlockState()
                .setValue(SlabBlock.TYPE, SlabType.BOTTOM);
        return placeAbove(level, groundPos, state);
    }

    private static boolean placeSoilPatch(
            WorldGenLevel level, BlockPos groundPos, BlockState ground, RandomSource random
    ) {
        if (!ground.is(Blocks.GRASS_BLOCK) && !ground.is(Blocks.DIRT)) {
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
        if ((!ground.is(Blocks.GRASS_BLOCK) && !ground.is(Blocks.DIRT))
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
