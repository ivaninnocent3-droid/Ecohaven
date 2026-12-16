package io.github.ivaninnocent3_droid.ecohaven;

import java.util.Map;
import java.util.Set;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

/**
 * Weighted rock-material availability by biome. Add or adjust entries here
 * without changing the template catalogue or runtime feature.
 */
public final class EcohavenRockMaterialProfiles {
    private EcohavenRockMaterialProfiles() {}

    private static final Set<String> KNOWN_MATERIALS = Set.of(
            "granite", "andesite", "diorite", "tuff", "deepslate", "calcite",
            "dripstone", "stone", "cobblestone", "sandstone", "red_sandstone",
            "basalt", "blackstone", "netherrack", "end_stone"
    );

    private static final Map<String, Integer> DEFAULT = Map.of(
            "granite", 2, "andesite", 2, "diorite", 1
    );

    private static final Map<String, Map<String, Integer>> BY_BIOME = Map.ofEntries(
            Map.entry("forest", Map.of("granite", 2, "andesite", 2, "diorite", 1, "tuff", 1)),
            Map.entry("birch_forest", Map.of("granite", 2, "andesite", 2, "diorite", 1)),
            Map.entry("flower_forest", Map.of("granite", 2, "andesite", 2, "diorite", 1)),
            Map.entry("dappled_forest", Map.of("granite", 2, "andesite", 2, "diorite", 1)),
            Map.entry("windswept_forest", Map.of("granite", 2, "andesite", 3, "diorite", 1, "tuff", 1)),
            Map.entry("grove", Map.of("granite", 3, "andesite", 2, "diorite", 2, "tuff", 2, "deepslate", 1)),
            Map.entry("meadow", Map.of("granite", 2, "andesite", 2, "diorite", 1)),
            Map.entry("windswept_hills", Map.of("granite", 3, "andesite", 3, "diorite", 2, "tuff", 2, "deepslate", 1)),
            Map.entry("windswept_gravelly_hills", Map.of("granite", 2, "andesite", 3, "diorite", 2, "tuff", 1)),
            Map.entry("cherry_grove", Map.of("granite", 2, "andesite", 2, "diorite", 1, "calcite", 1)),
            Map.entry("jungle", Map.of("granite", 2, "andesite", 2, "diorite", 1)),
            Map.entry("sparse_jungle", Map.of("granite", 2, "andesite", 2, "diorite", 1)),
            Map.entry("taiga", Map.of("granite", 2, "andesite", 2, "diorite", 1, "tuff", 1)),
            Map.entry("snowy_taiga", Map.of("granite", 2, "andesite", 2, "diorite", 1, "deepslate", 1)),
            Map.entry("old_growth_pine_taiga", Map.of("granite", 2, "andesite", 2, "diorite", 1, "tuff", 1)),
            Map.entry("old_growth_spruce_taiga", Map.of("granite", 2, "andesite", 2, "diorite", 1, "tuff", 1)),
            Map.entry("plains", Map.of("granite", 2, "andesite", 2, "diorite", 1)),
            Map.entry("sunflower_plains", Map.of("granite", 2, "andesite", 2, "diorite", 1)),
            Map.entry("savanna", Map.of("granite", 1, "andesite", 2, "sandstone", 2)),
            Map.entry("savanna_plateau", Map.of("granite", 1, "andesite", 2, "sandstone", 2)),
            Map.entry("windswept_savanna", Map.of("granite", 2, "andesite", 2, "sandstone", 1)),
            Map.entry("swamp", Map.of("granite", 1, "andesite", 1, "diorite", 1)),
            Map.entry("mangrove_swamp", Map.of("granite", 1, "andesite", 1, "diorite", 1)),
            Map.entry("snowy_plains", Map.of("granite", 1, "andesite", 1, "deepslate", 1)),
            Map.entry("ice_spikes", Map.of("granite", 1, "andesite", 1, "deepslate", 1)),
            Map.entry("wooded_badlands", Map.of("sandstone", 3, "red_sandstone", 3, "granite", 1))
    );

    public static Set<String> knownMaterials() {
        return KNOWN_MATERIALS;
    }

    public static Map<String, Integer> weightsFor(ResourceKey<Biome> biome) {
        String id = biome.identifier().toString();
        if (!id.startsWith("minecraft:")) return DEFAULT;
        return BY_BIOME.getOrDefault(id.substring("minecraft:".length()), DEFAULT);
    }
}
