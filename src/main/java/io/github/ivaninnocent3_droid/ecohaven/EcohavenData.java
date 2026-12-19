package io.github.ivaninnocent3_droid.ecohaven;

import io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation.BiomeVegetationProfiles;

/**
 * Registers datapack reload listeners for Ecohaven's runtime profile tables
 * (`data/ProfileTable`, a copy of Ecology's: built-in Java defaults, overridable per key).
 *
 * <pre>
 * data/&lt;ns&gt;/ecohaven/vegetation_profiles/*.json    keyed by "biome"
 * data/&lt;ns&gt;/ecohaven/ground_detail_profiles/*.json keyed by "biome"
 * data/&lt;ns&gt;/ecohaven/rock_profiles/*.json          keyed by "biome" (or "ecohaven:default")
 * data/&lt;ns&gt;/ecohaven/stone_sets/*.json             keyed by "id"
 * data/&lt;ns&gt;/ecohaven/ground_wood_palettes/*.json   keyed by "biome"
 * </pre>
 *
 * Tree profiles are not here: trees are baked into generated worldgen JSON
 * at datagen (those files can themselves be overridden by a datapack).
 * Changes apply to newly generated chunks.
 */
public final class EcohavenData {

    private EcohavenData() {
    }

    public static void register() {
        BiomeVegetationProfiles.registerData();
        GroundFeatureProfiles.registerData();
        EcohavenRockMaterialProfiles.registerData();
        EcohavenGroundFeatureProfiles.registerData();
    }
}
