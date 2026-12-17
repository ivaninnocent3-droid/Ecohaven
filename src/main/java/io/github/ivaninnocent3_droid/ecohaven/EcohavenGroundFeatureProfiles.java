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
 * Wood palettes are derived from Ecohaven's biome tree profiles. A small set
 * of explicit ground-wood overrides corrects profiles whose tree template
 * family is currently a placeholder (for example, jungle trees are authored
 * from oak NBTs, but jungle ground objects should still use jungle wood).
 * Rock palettes remain completely independent from tree profiles.
 */
public final class EcohavenGroundFeatureProfiles {

    private EcohavenGroundFeatureProfiles() {}

    public record Category(String id, int averageChunksBetweenAttempts) {
        public Category {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("Ground-object category cannot be blank");
            }
            if (averageChunksBetweenAttempts < 1) {
                throw new IllegalArgumentException(
                        "Ground-object rarity must be positive: " + id
                );
            }
        }
    }

    // A category receives at most one placement attempt when its rarity roll
    // succeeds. These are average chunk intervals, not attempts per chunk.
    private static final List<Category> CATEGORIES = List.of(
            new Category("fallen_logs", 12),
            new Category("stumps", 18),
            new Category("wood_piles", 24),
            new Category("small_rocks", 6),
            new Category("large_rocks", 16),
            new Category("boulders", 32)
    );

    private static final Set<String> CATEGORY_IDS = CATEGORIES.stream()
            .map(Category::id)
            .collect(java.util.stream.Collectors.toUnmodifiableSet());

    /**
     * Ground-object wood should reflect the biome's actual natural wood,
     * rather than the placeholder tree-template family used to render some
     * Ecohaven trees. Values retain the same relative-weight semantics as
     * FamilySpawn.weight in EcohavenTreeProfiles.
     */
    private static final Map<String, Map<String, Integer>> GROUND_WOOD_OVERRIDES =
            Map.ofEntries(
                    Map.entry("birch_forest", Map.of("birch", 1)),
                    Map.entry("flower_forest", Map.of("oak", 3, "birch", 1)),
                    Map.entry("dappled_forest", Map.of("oak", 3, "birch", 1)),
                    Map.entry("grove", Map.of("spruce", 1)),
                    Map.entry("cherry_grove", Map.of("cherry", 1)),
                    Map.entry("jungle", Map.of("jungle", 1)),
                    Map.entry("sparse_jungle", Map.of("jungle", 1)),
                    Map.entry("savanna", Map.of("acacia", 1)),
                    Map.entry("savanna_plateau", Map.of("acacia", 1)),
                    Map.entry("windswept_savanna", Map.of("acacia", 1)),
                    Map.entry("mangrove_swamp", Map.of("mangrove", 1))
            );

    // These wooded biomes have no custom tree-profile entry yet, but their
    // ground-object wood palettes are still explicitly defined here.
    private static final Map<String, Map<String, Integer>> EXTRA_WOOD_BIOMES =
            Map.of(
                    "dark_forest", Map.of("oak", 1, "dark_oak", 2),
                    "old_growth_birch_forest", Map.of("birch", 1)
            );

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

    /** Cached wood-family weights: no profile traversal during worldgen. */
    public static Map<String, Integer> woodWeightsFor(ResourceKey<Biome> biome) {
        return WOOD_WEIGHTS_BY_BIOME.getOrDefault(biome, Map.of());
    }

    private static Map<ResourceKey<Biome>, Map<String, Integer>> buildWoodWeights() {
        Map<ResourceKey<Biome>, Map<String, Integer>> byBiome = new LinkedHashMap<>();

        for (EcohavenTreeProfiles.BiomeProfile profile : EcohavenTreeProfiles.profiles()) {
            Map<String, Integer> weights = GROUND_WOOD_OVERRIDES.get(profile.id());
            if (weights == null) {
                Map<String, Integer> derived = new LinkedHashMap<>();
                for (EcohavenTreeProfiles.TreeSpawn tree : profile.trees()) {
                    for (EcohavenTreeProfiles.FamilySpawn family : tree.families()) {
                        derived.merge(family.family(), family.weight(), Math::addExact);
                    }
                }
                weights = Map.copyOf(derived);
            }
            if (!weights.isEmpty()) byBiome.put(profile.biome(), Map.copyOf(weights));
        }

        EXTRA_WOOD_BIOMES.forEach((biome, weights) -> byBiome.put(
                ResourceKey.create(Registries.BIOME,
                        Identifier.fromNamespaceAndPath("minecraft", biome)),
                Map.copyOf(weights)
        ));

        return Map.copyOf(byBiome);
    }

    /** Recognise vanilla wood keys and custom tree-family names. */
    public static Set<String> knownWoodTypes() {
        return KNOWN_WOOD_TYPES;
    }

    private static Set<String> buildKnownWoodTypes() {
        Set<String> materials = new LinkedHashSet<>(Set.of(
                "oak", "birch", "spruce", "jungle", "acacia", "dark_oak",
                "mangrove", "cherry", "bamboo", "pale_oak", "crimson", "warped"
        ));

        for (EcohavenTreeProfiles.BiomeProfile profile : EcohavenTreeProfiles.profiles()) {
            for (EcohavenTreeProfiles.TreeSpawn tree : profile.trees()) {
                for (EcohavenTreeProfiles.FamilySpawn family : tree.families()) {
                    materials.add(family.family());
                }
            }
        }
        GROUND_WOOD_OVERRIDES.values().forEach(weights -> materials.addAll(weights.keySet()));
        EXTRA_WOOD_BIOMES.values().forEach(weights -> materials.addAll(weights.keySet()));
        return Set.copyOf(materials);
    }
}
