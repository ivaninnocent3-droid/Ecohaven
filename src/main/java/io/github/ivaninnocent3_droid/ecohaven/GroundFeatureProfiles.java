package io.github.ivaninnocent3_droid.ecohaven;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import io.github.ivaninnocent3_droid.ecohaven.data.ProfileTable;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

/**
 * Biome preferences for small, non-vegetation ground details.
 *
 * These weights select the type of detail to attempt. GroundFeature then
 * applies local shade and moisture checks before placing it. Large terrain
 * changes and template-based objects are intentionally handled separately;
 * loose stones come only from the ground-object NBT templates.
 */
public final class GroundFeatureProfiles {

    private GroundFeatureProfiles() {}

    public record Profile(
            String id,
            ResourceKey<Biome> biome,
            int attemptsPerChunk,
            int mossWeight,
            int mushroomWeight,
            int soilWeight,
            int mudWeight,
            int clayWeight,
            int orchidWeight,
            int mossClearingWeight,
            int thicketWeight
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
            if (mossWeight < 0 || mushroomWeight < 0
                    || soilWeight < 0 || mudWeight < 0 || clayWeight < 0
                    || orchidWeight < 0 || mossClearingWeight < 0 || thicketWeight < 0) {
                throw new IllegalArgumentException("Ground feature weights cannot be negative: " + id);
            }
        }

        /**
         * Datapack form (data/&lt;ns&gt;/ecohaven/ground_detail_profiles/*.json):
         * {"biome": "minecraft:forest", "attempts_per_chunk": 19, "moss": 8,
         *  "mushroom": 5, "soil": 5, "mud": 1, "clay": 1, "orchid": 0,
         *  "moss_clearing": 1, "thicket": 2}
         * Missing weights are 0. The id is the biome path.
         */
        public static final MapCodec<Profile> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                ResourceKey.codec(Registries.BIOME).fieldOf("biome").forGetter(Profile::biome),
                Codec.INT.fieldOf("attempts_per_chunk").forGetter(Profile::attemptsPerChunk),
                Codec.INT.optionalFieldOf("moss", 0).forGetter(Profile::mossWeight),
                Codec.INT.optionalFieldOf("mushroom", 0).forGetter(Profile::mushroomWeight),
                Codec.INT.optionalFieldOf("soil", 0).forGetter(Profile::soilWeight),
                Codec.INT.optionalFieldOf("mud", 0).forGetter(Profile::mudWeight),
                Codec.INT.optionalFieldOf("clay", 0).forGetter(Profile::clayWeight),
                Codec.INT.optionalFieldOf("orchid", 0).forGetter(Profile::orchidWeight),
                Codec.INT.optionalFieldOf("moss_clearing", 0).forGetter(Profile::mossClearingWeight),
                Codec.INT.optionalFieldOf("thicket", 0).forGetter(Profile::thicketWeight)
        ).apply(i, (biome, attempts, moss, mushroom, soil, mud, clay, orchid, clearing, thicket) -> new Profile(
                biome.identifier().getPath(), biome, attempts, moss, mushroom, soil, mud, clay, orchid,
                clearing, thicket)));

        public int totalWeight() {
            return mossWeight + mushroomWeight + soilWeight
                    + mudWeight + clayWeight + orchidWeight
                    + mossClearingWeight + thicketWeight;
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
            int moss, int mushrooms, int soil,
            int mud, int clay, int orchids, int mossClearings, int thickets
    ) {
        return new Profile(id, biome(biome), attempts,
                moss, mushrooms, soil, mud, clay, orchids, mossClearings, thickets);
    }

    // Columns: attempts, moss, mushroom, soil, mud, clay, orchid,
    // moss clearing, thicket. Clearings and thickets are whole clusters and
    // need their own conditions (dense canopy / a forest edge), so their
    // weights are small; attempts were raised to keep the other details'
    // density unchanged.
    private static final List<Profile> PROFILES = List.of(
            // Temperate woodland: leaf mould, moss and fungi.
            profile("forest", "forest", 22, 8, 5, 5, 1, 1, 0, 1, 2),
            profile("birch_forest", "birch_forest", 20, 7, 4, 4, 1, 1, 0, 1, 2),
            profile("flower_forest", "flower_forest", 19, 5, 3, 3, 1, 1, 0, 0, 3),
            profile("dappled_forest", "dappled_forest", 25, 10, 7, 5, 2, 1, 0, 2, 2),
            profile("windswept_forest", "windswept_forest", 10, 3, 1, 4, 0, 0, 0, 0, 1),
            profile("dark_forest", "dark_forest", 27, 12, 8, 5, 2, 1, 0, 3, 1),
            profile("old_growth_birch_forest", "old_growth_birch_forest", 23, 8, 5, 4, 1, 1, 0, 2, 2),

            // Conifer woodland: thickets (sweet berries) along the edges.
            profile("taiga", "taiga", 12, 3, 2, 2, 0, 0, 0, 1, 3),
            profile("snowy_taiga", "snowy_taiga", 8, 1, 1, 1, 0, 0, 0, 0, 3),
            profile("old_growth_pine_taiga", "old_growth_pine_taiga", 14, 4, 3, 2, 0, 0, 0, 2, 2),
            profile("old_growth_spruce_taiga", "old_growth_spruce_taiga", 14, 4, 3, 2, 0, 0, 0, 2, 2),

            // Humid ground: more moss, muddy patches and clay near water.
            profile("jungle", "jungle", 30, 10, 5, 3, 9, 6, 3, 1, 0),
            profile("sparse_jungle", "sparse_jungle", 19, 6, 3, 5, 5, 3, 2, 0, 2),
            profile("swamp", "swamp", 26, 8, 5, 3, 10, 8, 0, 0, 1),
            profile("mangrove_swamp", "mangrove_swamp", 23, 7, 4, 3, 12, 8, 0, 0, 0)
    );

    /** Built-in profiles plus datapack overrides, keyed by "biome". */
    public static final ProfileTable<ResourceKey<Biome>, Profile> TABLE =
            new ProfileTable<>("ground_detail_profiles", PROFILES.stream().collect(Collectors.toMap(
                    Profile::biome,
                    Function.identity(),
                    (a, b) -> { throw new IllegalStateException("Duplicate ground profile: " + a.id()); },
                    java.util.LinkedHashMap::new
            )));

    private static volatile int maxAttemptsPerChunk = computeMaxAttempts();

    static {
        TABLE.onReload(() -> maxAttemptsPerChunk = computeMaxAttempts());
    }

    public static void registerData() {
        TABLE.registerReloader(Ecohaven.id("ground_detail_profiles"), "ecohaven/ground_detail_profiles",
                "biome", ResourceKey.codec(Registries.BIOME), Profile.MAP_CODEC);
    }

    /** The largest attemptsPerChunk of any current profile. */
    public static int maxAttemptsPerChunk() {
        return maxAttemptsPerChunk;
    }

    private static int computeMaxAttempts() {
        return TABLE.values().stream().mapToInt(Profile::attemptsPerChunk).max().orElse(1);
    }

    public static java.util.Collection<Profile> profiles() {
        return TABLE.values();
    }

    public static Profile profileFor(ResourceKey<Biome> biome) {
        return TABLE.getOrNull(biome);
    }
}
