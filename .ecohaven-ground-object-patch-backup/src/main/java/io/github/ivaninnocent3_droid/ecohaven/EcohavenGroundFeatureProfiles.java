package io.github.ivaninnocent3_droid.ecohaven;

import java.util.List;
import java.util.Map;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

/**
 * Biome-specific spawn settings for NBT-based ground details.
 *
 * Fallen logs are deliberately kept separate from tree placement and
 * surface-block replacement. Each spawn controls its own family weights
 * and number of placement attempts per chunk.
 */
public final class EcohavenGroundFeatureProfiles {

    private EcohavenGroundFeatureProfiles() {}

    public record FamilySpawn(
            String family,
            int weight,
            Map<String, Integer> variantWeights
    ) {
        public FamilySpawn {
            if (family == null || family.isBlank()) {
                throw new IllegalArgumentException(
                        "Ground-feature family cannot be blank"
                );
            }
            if (weight < 1) {
                throw new IllegalArgumentException(
                        "Ground-feature family weight must be at least 1"
                );
            }

            variantWeights = Map.copyOf(variantWeights);
            variantWeights.forEach((variant, variantWeight) -> {
                if (variant == null || variant.isBlank()) {
                    throw new IllegalArgumentException(
                            "Ground-feature variant cannot be blank"
                    );
                }
                if (variantWeight == null || variantWeight < 1) {
                    throw new IllegalArgumentException(
                            "Ground-feature variant weight must be at least 1: "
                                    + family + "_" + variant
                    );
                }
            });
        }

        public static FamilySpawn family(String family) {
            return new FamilySpawn(family, 1, Map.of());
        }

        public static FamilySpawn family(
                String family,
                int weight,
                Map<String, Integer> variantWeights
        ) {
            return new FamilySpawn(family, weight, variantWeights);
        }
    }

    public record LogSpawn(
            String id,
            ResourceKey<Biome> biome,
            List<FamilySpawn> families,
            int attemptsPerChunk
    ) {
        public LogSpawn {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException(
                        "Fallen-log spawn id cannot be blank"
                );
            }
            families = List.copyOf(families);
            if (families.isEmpty()) {
                throw new IllegalArgumentException(
                        "Fallen-log spawn must have at least one family: " + id
                );
            }
            if (attemptsPerChunk < 1) {
                throw new IllegalArgumentException(
                        "Fallen-log attempts must be at least 1: " + id
                );
            }
        }

        public ResourceKey<net.minecraft.world.level.levelgen.feature.Feature>
                featureKey() {
            return ResourceKey.create(
                    Registries.FEATURE,
                    Ecohaven.id("ground_features/fallen_logs/" + id)
            );
        }

        public ResourceKey<net.minecraft.world.level.levelgen.placement.PlacedFeature>
                placedFeatureKey() {
            return ResourceKey.create(
                    Registries.PLACED_FEATURE,
                    Ecohaven.id("ground_feature_placements/fallen_logs/" + id)
            );
        }
    }

    private static ResourceKey<Biome> biome(String path) {
        return ResourceKey.create(
                Registries.BIOME,
                Identifier.fromNamespaceAndPath("minecraft", path)
        );
    }

    private static LogSpawn oakLog(
            String id,
            String biome,
            int attemptsPerChunk
    ) {
        return new LogSpawn(
                id,
                biome(biome),
                List.of(
                        FamilySpawn.family("oak", 4, Map.of()),
                        FamilySpawn.family("small_rock", 5, Map.of()),
                        FamilySpawn.family("large_rock", 3, Map.of()),
                        FamilySpawn.family("boulder", 1, Map.of()),
                        FamilySpawn.family("wood_pile", 2, Map.of()),
                        FamilySpawn.family("stump", 3, Map.of())
                ),
                attemptsPerChunk
        );
    }

    /*
     * First implementation: oak logs in temperate woodland biomes.
     * Add birch, spruce, jungle and other families once their NBT templates
     * have been created in the corresponding family directory.
     */
    private static final List<LogSpawn> LOG_SPAWNS = List.of(
            oakLog("forest_oak_logs", "forest", 1),
            oakLog("flower_forest_oak_logs", "flower_forest", 1),
            oakLog("dappled_forest_oak_logs", "dappled_forest", 1),
            oakLog("windswept_forest_oak_logs", "windswept_forest", 1)
    );

    public static List<LogSpawn> allLogSpawns() {
        return LOG_SPAWNS;
    }
}
