package io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation;

import io.github.ivaninnocent3_droid.ecohaven.data.ProfileTable;
import io.github.ivaninnocent3_droid.ecohaven.Ecohaven;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Defines the vegetation communities used by vanilla biomes.
 *
 * This class describes vegetation only.
 * Actual placement is handled by the vegetation generation system.
 */
public final class BiomeVegetationProfiles {

    private BiomeVegetationProfiles() {
    }

    private static ResourceKey<Biome> biome(String id) {
        return ResourceKey.create(
                Registries.BIOME,
                Identifier.fromNamespaceAndPath("minecraft", id)
        );
    }

    private static VegetationProfile profile(
            String id,
            String biome,
            List<PlantSpecies> species,
            int attemptsPerChunk,
            float dominantPatchChance,
            float smallPlantChance
    ) {
        return new VegetationProfile(
                id,
                biome(biome),
                species,
                attemptsPerChunk,
                dominantPatchChance,
                smallPlantChance
        );
    }

    /**
     * As above, with an explicit flower rate on Ecology's patched grass
     * relative to ordinary grass (0-1). The default is
     * {@link VegetationProfile#DEFAULT_PATCHED_GRASS_FLOWER_CHANCE}.
     * Patched grass forms under canopy, so this mainly tunes how flowery
     * the shaded forest floor is.
     */
    private static VegetationProfile profile(
            String id,
            String biome,
            List<PlantSpecies> species,
            int attemptsPerChunk,
            float dominantPatchChance,
            float smallPlantChance,
            float patchedGrassFlowerChance
    ) {
        return new VegetationProfile(
                id,
                biome(biome),
                species,
                attemptsPerChunk,
                dominantPatchChance,
                smallPlantChance,
                patchedGrassFlowerChance
        );
    }

    private static final List<VegetationProfile> PROFILES = List.of(

            /*
             * ============================================================
             * TEMPERATE WOODLAND
             * ============================================================
             */

        profile(
                "forest",
                "forest",
                List.of(
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.TALL_GRASS,
                        PlantSpeciesRegistry.FERN,
                        PlantSpeciesRegistry.LARGE_FERN,
                        PlantSpeciesRegistry.DANDELION,
                        PlantSpeciesRegistry.POPPY,
                        PlantSpeciesRegistry.OXEYE_DAISY,
                        PlantSpeciesRegistry.LILY_OF_THE_VALLEY,
                        PlantSpeciesRegistry.LILAC,
                        PlantSpeciesRegistry.ROSE_BUSH,
                        PlantSpeciesRegistry.PEONY
                ),
                14,
                0.12F,
                0.30F
        ),

        profile(
                "birch_forest",
                "birch_forest",
                List.of(
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.FERN,
                        PlantSpeciesRegistry.LARGE_FERN,
                        PlantSpeciesRegistry.DANDELION,
                        PlantSpeciesRegistry.OXEYE_DAISY,
                        PlantSpeciesRegistry.LILY_OF_THE_VALLEY,
                        PlantSpeciesRegistry.WILDFLOWERS
                ),
                14,
                0.12F,
                0.28F
        ),

        profile(
                "flower_forest",
                "flower_forest",
                List.of(
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.TALL_GRASS,
                        PlantSpeciesRegistry.DANDELION,
                        PlantSpeciesRegistry.POPPY,
                        PlantSpeciesRegistry.OXEYE_DAISY,
                        PlantSpeciesRegistry.FERN,
                        PlantSpeciesRegistry.ALLIUM,
                        PlantSpeciesRegistry.LILY_OF_THE_VALLEY,
                        PlantSpeciesRegistry.LILAC,
                        PlantSpeciesRegistry.ROSE_BUSH,
                        PlantSpeciesRegistry.PEONY
                ),
                12,
                0.12F,
                0.30F,
                0.60F   // flower-rich: flowers stay common under canopy
        ),

        profile(
                "dappled_forest",
                "dappled_forest",
                List.of(
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.TALL_GRASS,
                        PlantSpeciesRegistry.FERN,
                        PlantSpeciesRegistry.DANDELION,
                        PlantSpeciesRegistry.POPPY,
                        PlantSpeciesRegistry.OXEYE_DAISY
                ),
                14,
                0.12F,
                0.30F
        ),

        profile(
                "windswept_forest",
                "windswept_forest",
                List.of(
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.TALL_GRASS,
                        PlantSpeciesRegistry.FERN,
                        PlantSpeciesRegistry.DANDELION,
                        PlantSpeciesRegistry.POPPY
                ),
                12,
                0.08F,
                0.25F
        ),

            /*
             * ============================================================
             * OPEN TEMPERATE LAND
             * ============================================================
             */

        profile(
                "plains",
                "plains",
                List.of(
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.TALL_GRASS,
                        PlantSpeciesRegistry.DANDELION,
                        PlantSpeciesRegistry.POPPY,
                        PlantSpeciesRegistry.OXEYE_DAISY
                ),
                16,
                0.15F,
                0.35F
        ),

        profile(
                "sunflower_plains",
                "sunflower_plains",
                List.of(
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.TALL_GRASS,
                        PlantSpeciesRegistry.DANDELION,
                        PlantSpeciesRegistry.POPPY,
                        PlantSpeciesRegistry.OXEYE_DAISY,
                        PlantSpeciesRegistry.SUNFLOWER
                ),
                16,
                0.15F,
                0.35F
        ),

        profile(
                "meadow",
                "meadow",
                List.of(
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.TALL_GRASS,
                        PlantSpeciesRegistry.DANDELION,
                        PlantSpeciesRegistry.POPPY,
                        PlantSpeciesRegistry.OXEYE_DAISY,
                        PlantSpeciesRegistry.CORNFLOWER
                ),
                18,
                0.18F,
                0.40F
        ),

            /*
             * ============================================================
             * JUNGLE / HUMID VEGETATION
             * ============================================================
             */

        profile(
                "jungle",
                "jungle",
                List.of(
                        PlantSpeciesRegistry.FERN,
                        PlantSpeciesRegistry.LARGE_FERN,
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.TALL_GRASS
                ),
                18,
                0.15F,
                0.35F
        ),

        profile(
                "sparse_jungle",
                "sparse_jungle",
                List.of(
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.TALL_GRASS,
                        PlantSpeciesRegistry.FERN,
                        PlantSpeciesRegistry.DANDELION
                ),
                14,
                0.10F,
                0.30F
        ),

        profile(
                "swamp",
                "swamp",
                List.of(
                        PlantSpeciesRegistry.FERN,
                        PlantSpeciesRegistry.LARGE_FERN,
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.TALL_GRASS,
                        PlantSpeciesRegistry.BLUE_ORCHID
                ),
                18,
                0.15F,
                0.35F
        ),

            /*
             * ============================================================
             * TAIGA
             * ============================================================
             */

        profile(
                "taiga",
                "taiga",
                List.of(
                        PlantSpeciesRegistry.FERN,
                        PlantSpeciesRegistry.LARGE_FERN,
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.DANDELION
                ),
                14,
                0.12F,
                0.28F
        ),

        profile(
                "old_growth_pine_taiga",
                "old_growth_pine_taiga",
                List.of(
                        PlantSpeciesRegistry.FERN,
                        PlantSpeciesRegistry.LARGE_FERN,
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.DANDELION
                ),
                12,
                0.12F,
                0.25F
        ),

        profile(
                "old_growth_spruce_taiga",
                "old_growth_spruce_taiga",
                List.of(
                        PlantSpeciesRegistry.FERN,
                        PlantSpeciesRegistry.LARGE_FERN,
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.DANDELION
                ),
                12,
                0.12F,
                0.25F
        ),

            /*
             * ============================================================
             * SAVANNA
             * ============================================================
             */

        profile(
                "savanna",
                "savanna",
                List.of(
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.TALL_GRASS,
                        PlantSpeciesRegistry.DANDELION
                ),
                16,
                0.10F,
                0.32F
        ),

        profile(
                "savanna_plateau",
                "savanna_plateau",
                List.of(
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.TALL_GRASS,
                        PlantSpeciesRegistry.DANDELION
                ),
                14,
                0.08F,
                0.30F
        ),

        profile(
                "windswept_savanna",
                "windswept_savanna",
                List.of(
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.TALL_GRASS
                ),
                12,
                0.06F,
                0.25F
        ),

        profile(
                "cherry_grove",
                "cherry_grove",
                List.of(
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.TALL_GRASS,
                        PlantSpeciesRegistry.FERN,
                        PlantSpeciesRegistry.DANDELION,
                        PlantSpeciesRegistry.POPPY,
                        PlantSpeciesRegistry.OXEYE_DAISY
                ),
                14,
                0.12F,
                0.30F
        ),

        profile(
                "grove",
                "grove",
                List.of(
                        PlantSpeciesRegistry.FERN,
                        PlantSpeciesRegistry.LARGE_FERN,
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.DANDELION,
                        PlantSpeciesRegistry.OXEYE_DAISY
                ),
                14,
                0.12F,
                0.28F
        ),

        profile(
                "wooded_badlands",
                "wooded_badlands",
                List.of(
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.TALL_GRASS,
                        PlantSpeciesRegistry.DANDELION
                ),
                12,
                0.06F,
                0.25F
        ),

        profile(
                "old_growth_birch_forest",
                "old_growth_birch_forest",
                List.of(
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.FERN,
                        PlantSpeciesRegistry.LARGE_FERN,
                        PlantSpeciesRegistry.DANDELION,
                        PlantSpeciesRegistry.OXEYE_DAISY,
                        PlantSpeciesRegistry.LILY_OF_THE_VALLEY,
                        PlantSpeciesRegistry.WILDFLOWERS
                ),
                14,
                0.12F,
                0.30F
        ),
        profile(
                "dark_forest",
                "dark_forest",
                List.of(
                        PlantSpeciesRegistry.FERN,
                        PlantSpeciesRegistry.LARGE_FERN,
                        PlantSpeciesRegistry.SHORT_GRASS,
                        PlantSpeciesRegistry.DANDELION,
                        PlantSpeciesRegistry.POPPY,
                        PlantSpeciesRegistry.LILY_OF_THE_VALLEY
                ),
                18,
                0.16F,
                0.30F,
                0.20F   // dense canopy: very few flowers on the shaded floor
        )
    );

    /**
     * Fast lookup used by the future generation system.
     *
     * ResourceKey is used rather than biome instances so this remains
     * compatible with Minecraft's registry-based biome system.
     */
    /**
     * Built-in profiles plus datapack overrides
     * (data/&lt;ns&gt;/ecohaven/vegetation_profiles/*.json, keyed by "biome";
     * see VegetationProfile.MAP_CODEC). The vegetation feature runs in every
     * overworld biome and does nothing where there is no profile, so a JSON
     * profile for any biome (modded ones too) takes effect in new chunks.
     */
    public static final ProfileTable<ResourceKey<Biome>, VegetationProfile> TABLE =
            new ProfileTable<>("vegetation_profiles", PROFILES.stream().collect(
                    Collectors.toMap(
                            VegetationProfile::biome,
                            Function.identity(),
                            (a, b) -> { throw new IllegalStateException("Duplicate vegetation profile: " + a.id()); },
                            java.util.LinkedHashMap::new
                    )));

    private static volatile int maxAttemptsPerChunk = computeMaxAttempts();

    static {
        TABLE.onReload(() -> maxAttemptsPerChunk = computeMaxAttempts());
    }

    public static void registerData() {
        TABLE.registerReloader(Ecohaven.id("vegetation_profiles"), "ecohaven/vegetation_profiles",
                "biome", ResourceKey.codec(Registries.BIOME), VegetationProfile.MAP_CODEC);
    }

    public static java.util.Collection<VegetationProfile> profiles() {
        return TABLE.values();
    }

    public static VegetationProfile profileFor(ResourceKey<Biome> biome) {
        return TABLE.getOrNull(biome);
    }

    /** The largest attemptsPerChunk of any current profile. */
    public static int maxAttemptsPerChunk() {
        return maxAttemptsPerChunk;
    }

    private static int computeMaxAttempts() {
        return TABLE.values().stream()
                .mapToInt(VegetationProfile::attemptsPerChunk)
                .max()
                .orElse(1);
    }
}