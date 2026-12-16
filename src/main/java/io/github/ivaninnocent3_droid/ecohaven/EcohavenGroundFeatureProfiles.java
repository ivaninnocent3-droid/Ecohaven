package io.github.ivaninnocent3_droid.ecohaven;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/**
 * Shared configuration for template-based ground objects.
 *
 * Wood eligibility and relative frequency are derived from the biome's
 * Ecohaven tree families. Thus a mixed oak/birch biome can produce both
 * oak and birch logs, stumps and wood piles.
 */
public final class EcohavenGroundFeatureProfiles {

    private EcohavenGroundFeatureProfiles() {}

    public record Category(String id, int attemptsPerChunk) {
        public Category {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("Ground-object category cannot be blank");
            }
            if (attemptsPerChunk < 1) {
                throw new IllegalArgumentException(
                        "Ground-object attempts must be positive: " + id
                );
            }
        }
    }

    private static final List<Category> CATEGORIES = List.of(
            new Category("fallen_logs", 1),
            new Category("stumps", 1),
            new Category("wood_piles", 1),
            new Category("small_rocks", 3),
            new Category("large_rocks", 2),
            new Category("boulders", 1)
    );

    private static final Set<String> CATEGORY_IDS = CATEGORIES.stream()
            .map(Category::id)
            .collect(java.util.stream.Collectors.toUnmodifiableSet());

    public static List<Category> categories() {
        return CATEGORIES;
    }

    public static List<String> categoryIds() {
        return CATEGORIES.stream().map(Category::id).toList();
    }

    public static boolean isKnownCategory(String id) {
        return CATEGORY_IDS.contains(id);
    }

    public static Category category(String id) {
        return CATEGORIES.stream()
                .filter(category -> category.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unknown ground-object category: " + id
                ));
    }

    public static ResourceKey<Feature> featureKey(String category) {
        return ResourceKey.create(
                Registries.FEATURE,
                Ecohaven.id("ground_objects/" + category)
        );
    }

    public static ResourceKey<PlacedFeature> placedFeatureKey(String category) {
        return ResourceKey.create(
                Registries.PLACED_FEATURE,
                Ecohaven.id("ground_object_placements/" + category)
        );
    }

    private static final Map<ResourceKey<Biome>, Map<String, Integer>>
            WOOD_WEIGHTS_BY_BIOME = buildWoodWeights();

    private static final Set<String> KNOWN_WOOD_TYPES = buildKnownWoodTypes();

    /**
     * Cached tree-family weights for the biome. This avoids walking the
     * complete tree-profile list during every world-generation attempt.
     */
    public static Map<String, Integer> woodWeightsFor(ResourceKey<Biome> biome) {
        return WOOD_WEIGHTS_BY_BIOME.getOrDefault(biome, Map.of());
    }

    private static Map<ResourceKey<Biome>, Map<String, Integer>> buildWoodWeights() {
        Map<ResourceKey<Biome>, Map<String, Integer>> byBiome = new LinkedHashMap<>();

        for (EcohavenTreeProfiles.BiomeProfile profile :
                EcohavenTreeProfiles.profiles()) {
            Map<String, Integer> weights =
                    new LinkedHashMap<>(byBiome.getOrDefault(profile.biome(), Map.of()));

            for (EcohavenTreeProfiles.TreeSpawn tree : profile.trees()) {
                for (EcohavenTreeProfiles.FamilySpawn family : tree.families()) {
                    weights.merge(family.family(), family.weight(), Math::addExact);
                }
            }

            byBiome.put(profile.biome(), Map.copyOf(weights));
        }

        return Map.copyOf(byBiome);
    }

    /**
     * Recognise vanilla wood keys even before Ecohaven has a tree profile for
     * that species, plus any custom tree-family names already configured.
     */
    public static Set<String> knownWoodTypes() {
        return KNOWN_WOOD_TYPES;
    }

    private static Set<String> buildKnownWoodTypes() {
        Set<String> materials = new LinkedHashSet<>(Set.of(
                "oak", "birch", "spruce", "jungle", "acacia", "dark_oak",
                "mangrove", "cherry", "bamboo", "pale_oak", "crimson", "warped"
        ));

        for (EcohavenTreeProfiles.BiomeProfile profile :
                EcohavenTreeProfiles.profiles()) {
            for (EcohavenTreeProfiles.TreeSpawn tree : profile.trees()) {
                for (EcohavenTreeProfiles.FamilySpawn family : tree.families()) {
                    materials.add(family.family());
                }
            }
        }

        return Set.copyOf(materials);
    }
}
