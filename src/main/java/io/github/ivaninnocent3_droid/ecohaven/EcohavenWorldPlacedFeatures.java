package io.github.ivaninnocent3_droid.ecohaven;

import io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation.VegetationFeature;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.data.worldgen.placement.PlacementUtils;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.BlockPredicateFilter;
import net.minecraft.world.level.levelgen.placement.CountPlacement;
import net.minecraft.world.level.levelgen.placement.EnvironmentScanPlacement;
import net.minecraft.world.level.levelgen.placement.InSquarePlacement;
import net.minecraft.world.level.levelgen.placement.OffsetPlacement;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.RarityFilter;

public class EcohavenWorldPlacedFeatures {

    public static final ResourceKey<PlacedFeature>
            REDUCED_LEAF_LITTER_PLACED_FEATURE_KEY = ResourceKey.create(
                    Registries.PLACED_FEATURE, Ecohaven.id("reduced_leaf_litter"));

    private static final ResourceKey<Feature> VANILLA_LEAF_LITTER_FEATURE_KEY =
            ResourceKey.create(Registries.FEATURE,
                    Identifier.fromNamespaceAndPath("minecraft", "leaf_litter"));

    public static void configure(BootstrapContext<PlacedFeature> context) {
        HolderGetter<Feature> features = context.lookup(Registries.FEATURE);

        // Tree placement.
        for (EcohavenTreeProfiles.BiomeProfile profile : EcohavenTreeProfiles.profiles()) {
            for (EcohavenTreeProfiles.TreeSpawn tree : profile.trees()) {
                registerTreePlacement(context, features, tree,
                        EcohavenTreeProfiles.allowsSnowGround(profile));
            }
        }

        // Each ground-object category gets one rare attempt over several
        // chunks. This replaces the old 1-3 attempts in every single chunk.
        for (EcohavenGroundFeatureProfiles.Category category : EcohavenGroundFeatureProfiles.categories()) {
            PlacementUtils.register(context,
                    EcohavenGroundFeatureProfiles.placedFeatureKey(category.id()),
                    features.getOrThrow(EcohavenGroundFeatureProfiles.featureKey(category.id())),
                    RarityFilter.onAverageOnceEvery(category.averageChunksBetweenAttempts()),
                    // NO_LEAVES: ground objects run after the trees, and the live
                    // OCEAN_FLOOR heightmap would put the origin on top of the
                    // canopy. This one sees through leaves (and stops at water).
                    InSquarePlacement.spread(), PlacementUtils.HEIGHTMAP_NO_LEAVES,
                    BiomeFilter.biome(),
                    BlockPredicateFilter.forPredicate(BlockPredicate.allOf(
                            BlockPredicate.ONLY_IN_AIR_PREDICATE,
                            BlockPredicate.anyOf(
                                    // minecraft:dirt covers grass, dirt, coarse dirt,
                                    // podzol, mycelium, moss, rooted dirt, mud and
                                    // Ecology's patched grass (woodland floor).
                                    BlockPredicate.matchesTag(Direction.DOWN, BlockTags.DIRT),
                                    // Sand/red sand and terracotta: desert and
                                    // badlands objects (sandy rocks, bones,
                                    // burrows, termite mounds).
                                    BlockPredicate.matchesTag(Direction.DOWN, BlockTags.SAND),
                                    BlockPredicate.matchesTag(Direction.DOWN, BlockTags.TERRACOTTA),
                                    BlockPredicate.matchesBlocks(Direction.DOWN,
                                            Blocks.STONE,
                                            Blocks.COBBLESTONE,
                                            Blocks.MOSSY_COBBLESTONE,
                                            Blocks.ANDESITE,
                                            Blocks.DIORITE,
                                            Blocks.GRANITE,
                                            Blocks.TUFF,
                                            Blocks.CALCITE,
                                            Blocks.DRIPSTONE_BLOCK,
                                            Blocks.DEEPSLATE,
                                            Blocks.GRAVEL,
                                            Blocks.SNOW_BLOCK,
                                            Blocks.SANDSTONE,
                                            Blocks.RED_SANDSTONE,
                                            Blocks.BASALT,
                                            Blocks.BLACKSTONE)))));
        }

        // Woodland surface, vegetation and ground details cover the whole
        // chunk and check the biome per column/attempt themselves, so they
        // have no origin BiomeFilter (which made a whole chunk follow the
        // biome at one random point: straight lines at biome borders).
        PlacementUtils.register(context, WoodlandSurfaceFeature.PLACED_FEATURE_KEY,
                features.getOrThrow(WoodlandSurfaceFeature.FEATURE_KEY),
                CountPlacement.of(1), InSquarePlacement.spread(),
                PlacementUtils.HEIGHTMAP_OCEAN_FLOOR);

        PlacementUtils.register(context, VegetationFeature.PLACED_FEATURE_KEY,
                features.getOrThrow(VegetationFeature.FEATURE_KEY),
                CountPlacement.of(1), InSquarePlacement.spread(),
                PlacementUtils.HEIGHTMAP_OCEAN_FLOOR);

        PlacementUtils.register(context, GroundFeature.PLACED_FEATURE_KEY,
                features.getOrThrow(GroundFeature.FEATURE_KEY),
                CountPlacement.of(1), InSquarePlacement.spread(),
                PlacementUtils.HEIGHTMAP_OCEAN_FLOOR);

        PlacementUtils.register(context, REDUCED_LEAF_LITTER_PLACED_FEATURE_KEY,
                features.getOrThrow(VANILLA_LEAF_LITTER_FEATURE_KEY),
                CountPlacement.of(32), InSquarePlacement.spread(),
                PlacementUtils.HEIGHTMAP_WORLD_SURFACE, BiomeFilter.biome(),
                OffsetPlacement.ofTriangle(7, 3),
                BlockPredicateFilter.forPredicate(BlockPredicate.allOf(
                        BlockPredicate.ONLY_IN_AIR_PREDICATE,
                        // Litter runs after the woodland surface, so the covered
                        // forest floor is patched grass (in #minecraft:dirt).
                        BlockPredicate.anyOf(
                                BlockPredicate.matchesBlocks(Direction.DOWN, Blocks.GRASS_BLOCK),
                                BlockPredicate.matchesTag(Direction.DOWN, BlockTags.DIRT)))));
    }

    private static void registerTreePlacement(
            BootstrapContext<PlacedFeature> context,
            HolderGetter<Feature> features,
            EcohavenTreeProfiles.TreeSpawn tree,
            boolean allowSnowGround
    ) {
        var feature = features.getOrThrow(EcohavenTreeProfiles.featureKey(tree));
        var key = EcohavenTreeProfiles.placedFeatureKey(tree);
        BlockPredicate survives = BlockPredicate.wouldSurvive(tree.groundCheck());

        if (!allowSnowGround) {
            PlacementUtils.register(context, key, feature,
                    treeCountPlacement(tree), InSquarePlacement.spread(),
                    PlacementUtils.HEIGHTMAP_OCEAN_FLOOR, BiomeFilter.biome(),
                    BlockPredicateFilter.forPredicate(BlockPredicate.allOf(
                            BlockPredicate.ONLY_IN_AIR_PREDICATE, survives)));
            return;
        }

        // Vanilla spruce_on_snow: climb out of powder snow, then accept a
        // snow block / powder snow floor as well as sapling-friendly ground.
        PlacementUtils.register(context, key, feature,
                treeCountPlacement(tree), InSquarePlacement.spread(),
                PlacementUtils.HEIGHTMAP_OCEAN_FLOOR, BiomeFilter.biome(),
                EnvironmentScanPlacement.scanningFor(Direction.UP,
                        BlockPredicate.not(BlockPredicate.matchesBlocks(Blocks.POWDER_SNOW)), 8),
                BlockPredicateFilter.forPredicate(BlockPredicate.allOf(
                        BlockPredicate.ONLY_IN_AIR_PREDICATE,
                        BlockPredicate.anyOf(
                                survives,
                                BlockPredicate.matchesBlocks(Direction.DOWN,
                                        Blocks.SNOW_BLOCK, Blocks.POWDER_SNOW)))));
    }

    private static net.minecraft.world.level.levelgen.placement.PlacementModifier
            treeCountPlacement(EcohavenTreeProfiles.TreeSpawn tree) {
        if (tree.extraChance() == 0.0F) return CountPlacement.of(tree.baseCount());
        return PlacementUtils.countExtra(tree.baseCount(), tree.extraChance(), tree.extraCount());
    }
}
