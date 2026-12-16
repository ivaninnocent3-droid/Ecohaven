package io.github.ivaninnocent3_droid.ecohaven;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

/**
 * Biome preferences for small, non-vegetation ground details.
 *
 * These weights select the type of detail to attempt. GroundFeature then
 * applies local shade and moisture checks before placing it. Large terrain
 * changes and template-based objects are intentionally handled separately.
 */
public final class GroundFeatureProfiles {

    private GroundFeatureProfiles() {}

    public record Profile(
            String id,
            ResourceKey<Biome> biome,
            int attemptsPerChunk,
            int mossWeight,
            int mushroomWeight,
            int stoneWeight,
            int soilWeight,
            int mudWeight,
            int clayWeight,
            int orchidWeight
    ) {
        public Profile {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("Ground profile id cannot be blank");
            }
            if (biome == null) {
                throw new IllegalArgumentException("Ground profile biome cannot be null: " + id);
            }
            if (attemptsPerChunk < 1) {
                throw new IllegalArgumentException("Ground profile attempts must be positive: " + id);
            }
            if (mossWeight < 0 || mushroomWeight < 0 || stoneWeight < 0
                    || soilWeight < 0 || mudWeight < 0 || clayWeight < 0
                    || orchidWeight < 0) {
                throw new IllegalArgumentException("Ground feature weights cannot be negative: " + id);
            }
        }

        public int totalWeight() {
            return mossWeight + mushroomWeight + stoneWeight + soilWeight
                    + mudWeight + clayWeight + orchidWeight;
        }
    }

    private static ResourceKey<Biome> biome(String path) {
        return ResourceKey.create(
                Registries.BIOME,
                Identifier.fromNamespaceAndPath("minecraft", path)
        );
    }

    private static Profile profile(
            String id, String biome, int attempts,
            int moss, int mushrooms, int stones, int soil,
            int mud, int clay, int orchids
    ) {
        return new Profile(id, biome(biome), attempts,
                moss, mushrooms, stones, soil, mud, clay, orchids);
    }

    private static final List<Profile> PROFILES = List.of(
            // Temperate woodland: leaf mould, moss, fungi and occasional stones.
            profile("forest", "forest", 22, 8, 5, 3, 5, 1, 1, 0),
            profile("birch_forest", "birch_forest", 20, 7, 4, 3, 4, 1, 1, 0),
            profile("flower_forest", "flower_forest", 18, 5, 3, 2, 3, 1, 1, 0),
            profile("dappled_forest", "dappled_forest", 24, 10, 7, 3, 5, 2, 1, 0),
            profile("windswept_forest", "windswept_forest", 16, 3, 1, 6, 4, 0, 0, 0),
            profile("dark_forest", "dark_forest", 26, 12, 8, 2, 5, 2, 1, 0),
            profile("old_growth_birch_forest", "old_growth_birch_forest", 22, 8, 5, 3, 4, 1, 1, 0),

            // Humid ground: more moss, muddy patches and clay near water.
            profile("jungle", "jungle", 30, 10, 5, 3, 3, 9, 6, 3),
            profile("sparse_jungle", "sparse_jungle", 20, 6, 3, 4, 5, 5, 3, 2),
            profile("swamp", "swamp", 26, 8, 5, 2, 3, 10, 8, 0),
            profile("mangrove_swamp", "mangrove_swamp", 24, 7, 4, 2, 3, 12, 8, 0)
    );

    private static final Map<ResourceKey<Biome>, Profile> BY_BIOME =
            PROFILES.stream().collect(Collectors.toUnmodifiableMap(
                    Profile::biome,
                    Function.identity()
            ));

    /**
     * The stone palette controls which small stone fragments can appear in a
     * biome. Humidity is a separate environmental modifier: it increases the
     * chance of moss-covered variants without changing the selected stone
     * family weights.
     */
    public record StonePalette(
            int stoneWeight,
            int cobblestoneWeight,
            int andesiteWeight,
            int dioriteWeight,
            int graniteWeight,
            int tuffWeight,
            int stoneBricksWeight,
            float humidity
    ) {
        public StonePalette {
            if (stoneWeight < 0 || cobblestoneWeight < 0 || andesiteWeight < 0
                    || dioriteWeight < 0 || graniteWeight < 0 || tuffWeight < 0
                    || stoneBricksWeight < 0) {
                throw new IllegalArgumentException("Stone weights cannot be negative");
            }
            if (humidity < 0.0F || humidity > 1.0F) {
                throw new IllegalArgumentException("Stone humidity must be in [0, 1]");
            }
        }

        public int totalWeight() {
            return stoneWeight + cobblestoneWeight + andesiteWeight
                    + dioriteWeight + graniteWeight + tuffWeight
                    + stoneBricksWeight;
        }
    }

    private static StonePalette stones(
            int stone, int cobble, int andesite, int diorite,
            int granite, int tuff, int stoneBricks, float humidity
    ) {
        return new StonePalette(
                stone, cobble, andesite, diorite,
                granite, tuff, stoneBricks, humidity
        );
    }

    private static final StonePalette DEFAULT_STONE_PALETTE =
            stones(3, 3, 2, 1, 1, 1, 1, 0.35F);

    private static final Map<ResourceKey<Biome>, StonePalette> STONE_PALETTES =
            Map.ofEntries(
                    Map.entry(biome("forest"), stones(2, 5, 2, 1, 1, 1, 1, 0.58F)),
                    Map.entry(biome("birch_forest"), stones(2, 4, 2, 1, 1, 1, 1, 0.52F)),
                    Map.entry(biome("flower_forest"), stones(3, 3, 2, 1, 1, 1, 1, 0.48F)),
                    Map.entry(biome("dappled_forest"), stones(2, 4, 2, 1, 1, 1, 1, 0.72F)),
                    Map.entry(biome("windswept_forest"), stones(3, 2, 4, 3, 3, 2, 1, 0.20F)),
                    Map.entry(biome("dark_forest"), stones(1, 6, 1, 1, 1, 1, 2, 0.88F)),
                    Map.entry(biome("old_growth_birch_forest"), stones(2, 4, 2, 1, 1, 1, 1, 0.58F)),
                    Map.entry(biome("jungle"), stones(1, 3, 1, 1, 1, 3, 1, 0.94F)),
                    Map.entry(biome("sparse_jungle"), stones(2, 3, 2, 1, 1, 2, 1, 0.72F)),
                    Map.entry(biome("swamp"), stones(1, 5, 1, 1, 1, 1, 2, 1.0F)),
                    Map.entry(biome("mangrove_swamp"), stones(1, 4, 1, 1, 1, 2, 2, 1.0F))
            );

    public static StonePalette stonePaletteFor(ResourceKey<Biome> biome) {
        return STONE_PALETTES.getOrDefault(biome, DEFAULT_STONE_PALETTE);
    }

    public static List<Profile> profiles() {
        return PROFILES;
    }

    public static Profile profileFor(ResourceKey<Biome> biome) {
        return BY_BIOME.get(biome);
    }
}
