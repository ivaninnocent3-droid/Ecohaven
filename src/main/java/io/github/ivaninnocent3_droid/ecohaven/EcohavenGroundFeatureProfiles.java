package io.github.ivaninnocent3_droid.ecohaven;

import com.mojang.serialization.codecs.RecordCodecBuilder;

import com.mojang.serialization.MapCodec;

import com.mojang.serialization.Codec;

import io.github.ivaninnocent3_droid.ecohaven.data.ProfileTable;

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

    /** How a category's templates are recoloured. */
    public enum MaterialKind {
        /** Biome wood palette, one wood per object (oak_* blocks are the source). */
        WOOD,
        /** Biome stone set, per-block mix (cobblestone family is the source), moss by humidity. */
        STONE,
        /** Placed exactly as built. */
        NONE
    }

    /**
     * @param biomes full biome ids this category may appear in; empty = every
     *               biome reached by the ground-object placement. Biome
     *               template folders still narrow it further.
     */
    public record Category(String id, int averageChunksBetweenAttempts,
            MaterialKind material, Set<String> biomes) {
        public Category {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("Ground-object category cannot be blank");
            }
            if (averageChunksBetweenAttempts < 1) {
                throw new IllegalArgumentException(
                        "Ground-object rarity must be positive: " + id
                );
            }
            if (material == null) {
                throw new IllegalArgumentException("Ground-object material kind missing: " + id);
            }
            biomes = Set.copyOf(biomes);
        }

        public boolean allowsBiome(String biomeId) {
            return biomes.isEmpty() || biomes.contains(biomeId);
        }
    }

    private static Category category(String id, int rarity, MaterialKind material, String... biomes) {
        Set<String> ids = new LinkedHashSet<>();
        for (String biome : biomes) {
            ids.add(biome.contains(":") ? biome : "minecraft:" + biome);
        }
        return new Category(id, rarity, material, ids);
    }

    // A category receives at most one placement attempt when its rarity roll
    // succeeds. These are average chunk intervals, not attempts per chunk.
    private static final List<Category> CATEGORIES = List.of(
            category("fallen_logs", 12, MaterialKind.WOOD),
            category("stumps", 18, MaterialKind.WOOD),
            category("wood_piles", 24, MaterialKind.WOOD),
            category("small_rocks", 6, MaterialKind.STONE),
            category("large_rocks", 16, MaterialKind.STONE),
            category("boulders", 32, MaterialKind.STONE),

            // Old stonework, recoloured with the local stone sets.
            category("cairns", 40, MaterialKind.STONE,
                    "plains", "snowy_plains", "meadow", "cherry_grove", "grove", "snowy_slopes",
                    "windswept_hills", "windswept_gravelly_hills", "windswept_forest",
                    "taiga", "snowy_taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga",
                    "savanna_plateau", "windswept_savanna", "badlands", "wooded_badlands",
                    "stony_shore"),
            category("ruined_walls", 56, MaterialKind.STONE,
                    "plains", "sunflower_plains", "meadow", "forest", "birch_forest",
                    "flower_forest", "dappled_forest", "dark_forest", "old_growth_birch_forest",
                    "taiga", "windswept_hills", "windswept_forest", "savanna", "savanna_plateau",
                    "snowy_plains"),

            // Animal signs and termite mounds: placed as built (user-designed
            // templates; categories with no templates yet are no-ops).
            category("animal_bones", 40, MaterialKind.NONE,
                    "desert", "badlands", "eroded_badlands", "wooded_badlands",
                    "savanna", "savanna_plateau", "windswept_savanna", "snowy_plains"),
            category("burrows", 24, MaterialKind.NONE,
                    "plains", "sunflower_plains", "meadow", "savanna", "savanna_plateau",
                    "forest", "birch_forest", "flower_forest", "dappled_forest",
                    "taiga", "snowy_taiga", "snowy_plains", "desert"),
            category("nests", 28, MaterialKind.NONE,
                    "forest", "birch_forest", "flower_forest", "dappled_forest", "dark_forest",
                    "old_growth_birch_forest", "taiga", "old_growth_pine_taiga",
                    "old_growth_spruce_taiga", "jungle", "sparse_jungle", "swamp"),
            category("termite_mounds", 10, MaterialKind.NONE,
                    "savanna", "savanna_plateau", "windswept_savanna",
                    "badlands", "wooded_badlands", "eroded_badlands")
    );

    /**
     * Categories placed only on level ground (every column of the footprint
     * on solid ground at the origin's height): long, low objects that would
     * float over a dip or bridge a slope (user, 2026-12-25). The rest are
     * seated on uneven ground instead (see {@link ObjectFooting}).
     */
    private static final Set<String> FLAT_ONLY = Set.of("fallen_logs", "wood_piles", "ruined_walls", "animal_bones");

    public static boolean flatOnly(String id) {
        return FLAT_ONLY.contains(id);
    }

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

    private static final Map<String, Category> CATEGORY_BY_ID = CATEGORIES.stream()
            .collect(java.util.stream.Collectors.toUnmodifiableMap(Category::id, c -> c));

    /** The category, or null for an unknown id. */
    public static Category categoryOrNull(String id) {
        return CATEGORY_BY_ID.get(id);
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

    /** A biome's ground-object wood palette, e.g. {"oak": 3, "birch": 1}. */
    public record WoodPalette(Map<String, Integer> woods) {
        public static final MapCodec<WoodPalette> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("woods").forGetter(WoodPalette::woods)
        ).apply(i, WoodPalette::new));

        public WoodPalette {
            for (Map.Entry<String, Integer> entry : woods.entrySet()) {
                if (entry.getKey().isBlank() || entry.getValue() < 1) {
                    throw new IllegalArgumentException("Invalid wood weight: " + entry.getKey());
                }
            }
            woods = Map.copyOf(woods);
        }
    }

    /**
     * Wood palettes by biome: derived from tree profiles and the overrides
     * above, plus datapack entries
     * (data/&lt;ns&gt;/ecohaven/ground_wood_palettes/*.json:
     * {"biome": "minecraft:plains", "woods": {"oak": 1}}). A wood may carry a
     * namespace ("somemod:maple"). Biomes with no palette get no wood objects.
     */
    public static final ProfileTable<ResourceKey<Biome>, WoodPalette> WOOD_TABLE =
            new ProfileTable<>("ground_wood_palettes", buildWoodPalettes());

    private static final Set<String> KNOWN_WOOD_TYPES = buildKnownWoodTypes();

    public static void registerData() {
        WOOD_TABLE.registerReloader(Ecohaven.id("ground_wood_palettes"), "ecohaven/ground_wood_palettes",
                "biome", ResourceKey.codec(Registries.BIOME), WoodPalette.MAP_CODEC);
    }

    /** Wood-family weights for a biome (empty if it has no palette). */
    public static Map<String, Integer> woodWeightsFor(ResourceKey<Biome> biome) {
        WoodPalette palette = WOOD_TABLE.getOrNull(biome);
        return palette == null ? Map.of() : palette.woods();
    }

    private static Map<ResourceKey<Biome>, WoodPalette> buildWoodPalettes() {
        Map<ResourceKey<Biome>, WoodPalette> palettes = new LinkedHashMap<>();
        buildWoodWeights().forEach((biome, weights) -> palettes.put(biome, new WoodPalette(weights)));
        return palettes;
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

        return byBiome;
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
