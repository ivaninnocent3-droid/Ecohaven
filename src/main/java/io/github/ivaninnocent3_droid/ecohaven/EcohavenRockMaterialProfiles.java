package io.github.ivaninnocent3_droid.ecohaven;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import io.github.ivaninnocent3_droid.ecohaven.data.ProfileTable;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;

/**
 * Stone palettes for rock ground objects (small/large rocks, boulders).
 *
 * <p>A rock picks one <b>stone set</b> by the biome's set weights, so a single
 * rock always looks like one kind of stone (grey, red, white…). Each block of
 * the rock then picks a material from that set's own weights, so a grey rock
 * is a mix of cobblestone and andesite.
 *
 * <p>Materials that have a mossy variant (cobblestone → mossy cobblestone,
 * including its slab/stairs/wall) turn mossy per block with a chance that
 * grows with the biome's humidity and with nearby water. See
 * {@link #mossChance(RockProfile, float)}.
 *
 * <p>Add a set to {@link #SETS} and reference it from {@link #BY_BIOME};
 * biomes with no entry use {@link #DEFAULT}. Material names follow
 * GroundMaterialProcessor: a block family base name (granite, andesite…),
 * with {@code deepslate} meaning cobbled deepslate and {@code dripstone}
 * meaning the dripstone block. A namespace may be given (mod:marble).
 */
public final class EcohavenRockMaterialProfiles {
    private EcohavenRockMaterialProfiles() {}

    /** A named group of stones that look right together in one rock. */
    public record StoneSet(String id, Map<String, Integer> materials) {
        /** {"id": "grey", "materials": {"cobblestone": 1, "andesite": 1}} */
        public static final MapCodec<StoneSet> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.STRING.fieldOf("id").forGetter(StoneSet::id),
                Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("materials").forGetter(StoneSet::materials)
        ).apply(i, StoneSet::new));

        public StoneSet {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("Stone set id cannot be blank");
            }
            materials = sortedPositive(materials, "stone set " + id);
        }
    }

    /**
     * A biome's stone-set weights and humidity (0 = arid, 1 = swamp).
     * Set names are resolved when a rock is placed (sets can come from
     * datapacks too); unknown names are skipped.
     */
    public record RockProfile(Map<String, Integer> setWeights, float humidity) {
        /** {"biome": "minecraft:forest", "stone_sets": {"grey": 4, "red": 2}, "humidity": 0.6} */
        public static final MapCodec<RockProfile> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("stone_sets").forGetter(RockProfile::setWeights),
                Codec.FLOAT.fieldOf("humidity").forGetter(RockProfile::humidity)
        ).apply(i, RockProfile::new));

        public RockProfile {
            setWeights = sortedPositive(setWeights, "rock profile");
            if (humidity < 0.0F || humidity > 1.0F) {
                throw new IllegalArgumentException("Rock humidity must be in [0, 1]");
            }
        }
    }

    // ------------------------------------------------------------ stone sets

    private static final Map<String, StoneSet> DEFAULT_SETS = sets(
            new StoneSet("grey", Map.of("cobblestone", 1, "andesite", 1)),
            new StoneSet("red", Map.of("granite", 3, "dripstone", 1)),
            new StoneSet("white", Map.of("diorite", 3, "calcite", 1)),
            new StoneSet("dark", Map.of("tuff", 2, "deepslate", 1)),
            new StoneSet("sandy", Map.of("sandstone", 1)),
            new StoneSet("red_sandy", Map.of("red_sandstone", 1))
    );

    // --------------------------------------------------------- moss tuning

    /** Moss chance from humidity alone (humidity 1 → this much). */
    private static final float HUMIDITY_MOSS = 0.35F;
    /** Extra moss chance with water right next to the rock. */
    private static final float WATER_MOSS = 0.45F;
    /** Never more than this share of eligible blocks turns mossy. */
    private static final float MAX_MOSS = 0.80F;

    // ------------------------------------------------------- biome profiles

    private static final RockProfile DEFAULT =
            rocks(0.40F, "grey", 3, "red", 2, "white", 1);

    private static final Map<String, RockProfile> BY_BIOME = Map.ofEntries(
            // Temperate woodland
            Map.entry("forest", rocks(0.60F, "grey", 4, "red", 2, "white", 1, "dark", 1)),
            Map.entry("birch_forest", rocks(0.55F, "grey", 3, "red", 2, "white", 2)),
            Map.entry("flower_forest", rocks(0.50F, "grey", 3, "red", 2, "white", 1)),
            Map.entry("dappled_forest", rocks(0.70F, "grey", 4, "red", 1, "white", 1)),
            Map.entry("dark_forest", rocks(0.85F, "grey", 5, "red", 1, "dark", 1)),
            Map.entry("old_growth_birch_forest", rocks(0.60F, "grey", 3, "red", 2, "white", 2)),
            Map.entry("meadow", rocks(0.45F, "grey", 2, "red", 2, "white", 2)),
            Map.entry("cherry_grove", rocks(0.45F, "grey", 2, "red", 2, "white", 3)),

            // Mountains and windswept
            Map.entry("windswept_forest", rocks(0.30F, "grey", 3, "red", 2, "white", 1, "dark", 2)),
            Map.entry("windswept_hills", rocks(0.25F, "grey", 3, "red", 2, "white", 2, "dark", 3)),
            Map.entry("windswept_gravelly_hills", rocks(0.25F, "grey", 4, "red", 1, "white", 2, "dark", 1)),
            Map.entry("grove", rocks(0.30F, "grey", 2, "red", 2, "white", 2, "dark", 3)),

            // Taiga and snow
            Map.entry("taiga", rocks(0.55F, "grey", 4, "red", 2, "white", 1, "dark", 1)),
            Map.entry("old_growth_pine_taiga", rocks(0.65F, "grey", 4, "red", 2, "white", 1, "dark", 1)),
            Map.entry("old_growth_spruce_taiga", rocks(0.70F, "grey", 4, "red", 2, "white", 1, "dark", 1)),
            Map.entry("snowy_taiga", rocks(0.40F, "grey", 3, "red", 1, "white", 1, "dark", 2)),
            Map.entry("snowy_plains", rocks(0.30F, "grey", 2, "red", 1, "dark", 2)),
            Map.entry("ice_spikes", rocks(0.20F, "grey", 1, "white", 1, "dark", 2)),

            // Open land
            Map.entry("plains", rocks(0.40F, "grey", 3, "red", 2, "white", 1)),
            Map.entry("sunflower_plains", rocks(0.40F, "grey", 3, "red", 2, "white", 1)),

            // Warm and dry
            Map.entry("savanna", rocks(0.10F, "grey", 1, "red", 2, "sandy", 3)),
            Map.entry("savanna_plateau", rocks(0.10F, "grey", 1, "red", 2, "sandy", 3)),
            Map.entry("windswept_savanna", rocks(0.10F, "grey", 2, "red", 2, "sandy", 2)),
            Map.entry("desert", rocks(0.00F, "sandy", 4, "red", 1)),
            Map.entry("badlands", rocks(0.00F, "red_sandy", 4, "red", 1)),
            Map.entry("eroded_badlands", rocks(0.00F, "red_sandy", 4, "red", 1)),
            Map.entry("wooded_badlands", rocks(0.05F, "red_sandy", 3, "sandy", 2, "red", 1)),

            // Wet
            Map.entry("jungle", rocks(0.95F, "grey", 4, "red", 2, "white", 1)),
            Map.entry("sparse_jungle", rocks(0.75F, "grey", 3, "red", 2, "white", 1)),
            Map.entry("bamboo_jungle", rocks(0.95F, "grey", 4, "red", 2, "white", 1)),
            Map.entry("swamp", rocks(1.00F, "grey", 5, "red", 1, "white", 1)),
            Map.entry("mangrove_swamp", rocks(1.00F, "grey", 4, "red", 1, "white", 1))
    );

    /** Key under which a datapack can replace the fallback profile. */
    public static final ResourceKey<Biome> DEFAULT_KEY =
            ResourceKey.create(Registries.BIOME, Ecohaven.id("default"));

    /**
     * Stone sets: built-ins plus datapack entries
     * (data/&lt;ns&gt;/ecohaven/stone_sets/*.json, keyed by "id").
     */
    public static final ProfileTable<String, StoneSet> SET_TABLE =
            new ProfileTable<>("stone_sets", DEFAULT_SETS);

    /**
     * Rock profiles by biome: built-ins plus datapack entries
     * (data/&lt;ns&gt;/ecohaven/rock_profiles/*.json, keyed by "biome"; use
     * "ecohaven:default" to change the fallback for biomes without one).
     */
    public static final ProfileTable<ResourceKey<Biome>, RockProfile> PROFILE_TABLE =
            new ProfileTable<>("rock_profiles", buildDefaultProfiles());

    /** Every material any built-in set uses; also accepted in template filenames. */
    private static final Set<String> KNOWN_MATERIALS = buildKnownMaterials();

    static {
        // Built-in profiles must only name built-in sets.
        for (RockProfile profile : PROFILE_TABLE.defaults().values()) {
            for (String set : profile.setWeights().keySet()) {
                if (!DEFAULT_SETS.containsKey(set)) {
                    throw new IllegalStateException("Unknown stone set in rock profile: " + set);
                }
            }
        }
    }

    public static void registerData() {
        SET_TABLE.registerReloader(Ecohaven.id("stone_sets"), "ecohaven/stone_sets",
                "id", Codec.STRING, StoneSet.MAP_CODEC);
        PROFILE_TABLE.registerReloader(Ecohaven.id("rock_profiles"), "ecohaven/rock_profiles",
                "biome", ResourceKey.codec(Registries.BIOME), RockProfile.MAP_CODEC);
    }

    private static Map<ResourceKey<Biome>, RockProfile> buildDefaultProfiles() {
        Map<ResourceKey<Biome>, RockProfile> profiles = new LinkedHashMap<>();
        profiles.put(DEFAULT_KEY, DEFAULT);
        new TreeMap<>(BY_BIOME).forEach((path, profile) -> profiles.put(
                ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("minecraft", path)),
                profile));
        return profiles;
    }

    // ------------------------------------------------------------- queries

    public static Set<String> knownMaterials() {
        return KNOWN_MATERIALS;
    }

    /** The biome's profile, else the (overridable) default. */
    public static RockProfile profileFor(ResourceKey<Biome> biome) {
        RockProfile profile = PROFILE_TABLE.getOrNull(biome);
        if (profile == null) profile = PROFILE_TABLE.getOrNull(DEFAULT_KEY);
        return profile == null ? DEFAULT : profile;
    }

    /**
     * Rolls one stone set for a rock by the profile's set weights, among
     * the sets that currently exist. Null if none of its sets exist.
     */
    public static StoneSet chooseSet(RockProfile profile, RandomSource random) {
        int total = 0;
        for (Map.Entry<String, Integer> entry : profile.setWeights().entrySet()) {
            if (SET_TABLE.contains(entry.getKey())) total += entry.getValue();
        }
        if (total == 0) return null;

        int roll = random.nextInt(total);
        for (Map.Entry<String, Integer> entry : profile.setWeights().entrySet()) {
            StoneSet set = SET_TABLE.getOrNull(entry.getKey());
            if (set == null) continue;
            roll -= entry.getValue();
            if (roll < 0) return set;
        }
        return null;
    }

    /**
     * Per-block chance that a stone with a mossy variant turns mossy.
     *
     * @param waterProximity 1 with water right beside the rock, falling to 0
     *                       at the edge of the scan radius (or no water)
     */
    public static float mossChance(RockProfile profile, float waterProximity) {
        float chance = profile.humidity() * HUMIDITY_MOSS + waterProximity * WATER_MOSS;
        return Math.min(MAX_MOSS, Math.max(0.0F, chance));
    }

    // -------------------------------------------------------------- helpers

    private static Map<String, StoneSet> sets(StoneSet... sets) {
        Map<String, StoneSet> byId = new LinkedHashMap<>();
        for (StoneSet set : sets) {
            if (byId.put(set.id(), set) != null) {
                throw new IllegalArgumentException("Duplicate stone set: " + set.id());
            }
        }
        return Collections.unmodifiableMap(byId);
    }

    /** rocks(humidity, "set", weight, "set", weight, …) */
    private static RockProfile rocks(float humidity, Object... setWeightPairs) {
        if (setWeightPairs.length % 2 != 0) {
            throw new IllegalArgumentException("Stone set weights must come in pairs");
        }
        Map<String, Integer> weights = new LinkedHashMap<>();
        for (int i = 0; i < setWeightPairs.length; i += 2) {
            weights.put((String) setWeightPairs[i], (Integer) setWeightPairs[i + 1]);
        }
        return new RockProfile(weights, humidity);
    }

    /**
     * Sorted copy (stable rolls between JVM runs; Map.of order is random per
     * JVM) that rejects empty maps and non-positive weights.
     */
    private static Map<String, Integer> sortedPositive(Map<String, Integer> weights, String what) {
        if (weights == null || weights.isEmpty()) {
            throw new IllegalArgumentException("Empty weights for " + what);
        }
        Map<String, Integer> sorted = new TreeMap<>();
        weights.forEach((key, weight) -> {
            if (key == null || key.isBlank() || weight == null || weight < 1) {
                throw new IllegalArgumentException("Invalid weight in " + what + ": " + key);
            }
            sorted.put(key, weight);
        });
        return Collections.unmodifiableMap(sorted);
    }

    private static Set<String> buildKnownMaterials() {
        Set<String> materials = new java.util.TreeSet<>();
        for (StoneSet set : DEFAULT_SETS.values()) {
            materials.addAll(set.materials().keySet());
        }
        // Accepted in filenames even if no set uses them yet.
        materials.addAll(Set.of(
                "granite", "andesite", "diorite", "tuff", "deepslate", "calcite",
                "dripstone", "stone", "cobblestone", "sandstone", "red_sandstone",
                "basalt", "blackstone", "netherrack", "end_stone"
        ));
        return Collections.unmodifiableSet(materials);
    }
}
