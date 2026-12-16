
package io.github.ivaninnocent3_droid.ecohaven;

import io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation.VegetationFeature;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.data.worldgen.placement.PlacementUtils;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.BlockPredicateFilter;
import net.minecraft.world.level.levelgen.placement.CountPlacement;
import net.minecraft.world.level.levelgen.placement.InSquarePlacement;
import net.minecraft.world.level.levelgen.placement.OffsetPlacement;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementModifier;

public class EcohavenWorldPlacedFeatures {

    public static final ResourceKey<PlacedFeature>
            REDUCED_LEAF_LITTER_PLACED_FEATURE_KEY =
            ResourceKey.create(
                    Registries.PLACED_FEATURE,
                    Ecohaven.id("reduced_leaf_litter")
            );

    private static final ResourceKey<Feature>
            VANILLA_LEAF_LITTER_FEATURE_KEY =
            ResourceKey.create(
                    Registries.FEATURE,
                    Identifier.fromNamespaceAndPath(
                            "minecraft",
                            "leaf_litter"
                    )
            );

    public static void configure(BootstrapContext<PlacedFeature> context) {
        HolderGetter<Feature> features = context.lookup(Registries.FEATURE);

        // Tree placement.
        for (EcohavenTreeProfiles.TreeSpawn tree :
                EcohavenTreeProfiles.allTreeSpawns()) {

            PlacementUtils.register(
                    context,
                    EcohavenTreeProfiles.placedFeatureKey(tree),
                    features.getOrThrow(
                            EcohavenTreeProfiles.featureKey(tree)
                    ),
                    treeCountPlacement(tree),
                    InSquarePlacement.spread(),
                    PlacementUtils.HEIGHTMAP_OCEAN_FLOOR,
                    BiomeFilter.biome(),
                    BlockPredicateFilter.forPredicate(
                            BlockPredicate.allOf(
                                    BlockPredicate.ONLY_IN_AIR_PREDICATE,
                                    BlockPredicate.wouldSurvive(tree.groundCheck())
                            )
                    )
            );
        }

        // Fallen logs are sparse, ground-level template placements.
        for (EcohavenGroundFeatureProfiles.LogSpawn logSpawn :
                EcohavenGroundFeatureProfiles.allLogSpawns()) {

            PlacementUtils.register(
                    context,
                    logSpawn.placedFeatureKey(),
                    features.getOrThrow(logSpawn.featureKey()),
                    CountPlacement.of(logSpawn.attemptsPerChunk()),
                    InSquarePlacement.spread(),
                    PlacementUtils.HEIGHTMAP_OCEAN_FLOOR,
                    BiomeFilter.biome(),
                    BlockPredicateFilter.forPredicate(
                            BlockPredicate.allOf(
                                    BlockPredicate.ONLY_IN_AIR_PREDICATE,
                                    BlockPredicate.matchesBlocks(
                                            Direction.DOWN,
                                            Blocks.GRASS_BLOCK,
                                            Blocks.DIRT,
                                            Blocks.COARSE_DIRT,
                                            Blocks.PODZOL,
                                            Blocks.MYCELIUM,
                                            Blocks.MOSS_BLOCK,
                                            Blocks.STONE,
                                            Blocks.COBBLESTONE,
                                            Blocks.MOSSY_COBBLESTONE,
                                            Blocks.ANDESITE,
                                            Blocks.DIORITE,
                                            Blocks.GRANITE,
                                            Blocks.TUFF,
                                            Blocks.DEEPSLATE,
                                            Blocks.GRAVEL
                                    )
                            )
                    )
            );
        }

        // Woodland surface feature.
        PlacementUtils.register(
                context,
                WoodlandSurfaceFeature.PLACED_FEATURE_KEY,
                features.getOrThrow(
                        WoodlandSurfaceFeature.FEATURE_KEY
                ),
                CountPlacement.of(1),
                InSquarePlacement.spread(),
                PlacementUtils.HEIGHTMAP_OCEAN_FLOOR,
                BiomeFilter.biome()
        );

        // Runtime vegetation feature.
        PlacementUtils.register(
                context,
                VegetationFeature.PLACED_FEATURE_KEY,
                features.getOrThrow(
                        VegetationFeature.FEATURE_KEY
                ),
                CountPlacement.of(1),
                InSquarePlacement.spread(),
                PlacementUtils.HEIGHTMAP_OCEAN_FLOOR,
                BiomeFilter.biome()
        );

        // Biome-aware ground details (moss, fungi, stones and wet-soil patches).
        PlacementUtils.register(
                context,
                GroundFeature.PLACED_FEATURE_KEY,
                features.getOrThrow(GroundFeature.FEATURE_KEY),
                CountPlacement.of(1),
                InSquarePlacement.spread(),
                PlacementUtils.HEIGHTMAP_OCEAN_FLOOR,
                BiomeFilter.biome()
        );

        // Reduced vanilla leaf litter.
        PlacementUtils.register(
                context,
                REDUCED_LEAF_LITTER_PLACED_FEATURE_KEY,
                features.getOrThrow(VANILLA_LEAF_LITTER_FEATURE_KEY),
                CountPlacement.of(32),
                InSquarePlacement.spread(),
                PlacementUtils.HEIGHTMAP_WORLD_SURFACE,
                BiomeFilter.biome(),
                OffsetPlacement.ofTriangle(7, 3),
                BlockPredicateFilter.forPredicate(
                        BlockPredicate.allOf(
                                BlockPredicate.ONLY_IN_AIR_PREDICATE,
                                BlockPredicate.matchesBlocks(
                                        Direction.DOWN,
                                        Blocks.GRASS_BLOCK
                                )
                        )
                )
        );
    }

    private static PlacementModifier treeCountPlacement(
            EcohavenTreeProfiles.TreeSpawn tree
    ) {
        if (tree.extraChance() == 0.0F) {
            return CountPlacement.of(tree.baseCount());
        }

        return PlacementUtils.countExtra(
                tree.baseCount(),
                tree.extraChance(),
                tree.extraCount()
        );
    }
}
