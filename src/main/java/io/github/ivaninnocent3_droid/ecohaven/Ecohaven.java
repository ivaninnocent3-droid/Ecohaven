package io.github.ivaninnocent3_droid.ecohaven;

import java.util.LinkedHashSet;
import java.util.Set;

import io.github.ivaninnocent3_droid.ecohaven.coast.CoastalScrubFeature;
import io.github.ivaninnocent3_droid.ecohaven.coast.CoastalTreeFilter;
import io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation.BiomeVegetationProfiles;
import io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation.VegetationGrowth;
import io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation.VegetationFeature;
import io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation.VegetationProfile;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.biome.v1.ModificationPhase;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.GenerationStep;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.biome.Biome;

public class Ecohaven implements ModInitializer {
    public static final String MOD_ID = "ecohaven";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    /** Optional companion mod: adds patched grass, used for forest floors when present. */
    public static final String ECOLOGY_ID = "ecology";

    /**
     * Start the game with -Decohaven.debugBiomeFeatures=true to log every
     * biome's generation features when a server starts.
     */
    private static final boolean DEBUG_BIOME_FEATURES =
            Boolean.getBoolean("ecohaven.debugBiomeFeatures");

    /**
     * Wooded biomes that keep their vanilla trees (no Ecohaven tree profile)
     * but should still receive the woodland surface treatment.
     */
    private static final Set<ResourceKey<Biome>> EXTRA_WOODLAND_BIOMES = Set.of(
            vanillaBiome("dark_forest"),
            vanillaBiome("old_growth_birch_forest")
    );

    /**
     * Biomes that get the woodland surface: every tree-profile biome plus
     * EXTRA_WOODLAND_BIOMES. WoodlandSurfaceFeature checks this per column.
     */
    private static final class Woodland {
        static final Set<ResourceKey<Biome>> BIOMES = build();

        private static Set<ResourceKey<Biome>> build() {
            Set<ResourceKey<Biome>> biomes = new LinkedHashSet<>();
            for (EcohavenTreeProfiles.BiomeProfile profile : EcohavenTreeProfiles.profiles()) {
                biomes.add(profile.biome());
            }
            biomes.addAll(EXTRA_WOODLAND_BIOMES);
            return java.util.Collections.unmodifiableSet(biomes);
        }
    }

    public static boolean isWoodland(ResourceKey<Biome> biome) {
        return Woodland.BIOMES.contains(biome);
    }

    /**
     * Tree profiles whose removed vanilla tree feature carried leaf-litter
     * decorators. Removing those trees also removes the litter, so the
     * reduced litter placement is added back in these biomes only.
     */
    private static final Set<String> REDUCED_LEAF_LITTER_PROFILES = Set.of(
            "forest",          // trees_birch_and_oak_leaf_litter
            "dappled_forest"   // trees_dappled_forest (poplar leaf litter)
    );

    @Override
    public void onInitialize() {
        LOGGER.info("Ecohaven initialised.");
        if (!FabricLoader.getInstance().isModLoaded(ECOLOGY_ID)) {
            LOGGER.info("Ecology not installed: forest floors keep their vanilla grass.");
        }

        if (DEBUG_BIOME_FEATURES) {
            ServerLifecycleEvents.SERVER_STARTED.register(Ecohaven::logBiomeFeatures);
        }

        EcohavenData.register();
        GalleryCommand.register(); // dev only: /ecohaven gallery, /ecohaven lushness

        WoodlandSurfaceFeature.register();
        VegetationFeature.register();
        VegetationGrowth.register();
        GroundFeature.register();
        GroundObjectFeature.register();
        GroundMaterialProcessor.register();
        TreeBaseProcessor.register();
        CoastalTreeFilter.register();
        CoastalScrubFeature.register();

        registerTreeReplacements();
        registerDecoration();
    }

    /** Swaps each profiled biome's vanilla trees for Ecohaven's templates. */
    private static void registerTreeReplacements() {
        for (EcohavenTreeProfiles.BiomeProfile profile :
                EcohavenTreeProfiles.profiles()) {
            BiomeModifications.create(id("tree_profile/" + profile.id()))
                    .add(ModificationPhase.REPLACEMENTS,
                            BiomeSelectors.includeByKey(profile.biome()),
                            context -> {
                        var generation = context.getGenerationSettings();

                        // Remove only the vanilla tree features assigned to this biome.
                        for (String vanillaTreeFeature : profile.vanillaTreeFeaturesToRemove()) {
                            generation.removeFeature(ResourceKey.create(
                                    Registries.PLACED_FEATURE,
                                    Identifier.fromNamespaceAndPath("minecraft", vanillaTreeFeature)
                            ));
                        }

                        // Add this biome's custom Ecohaven trees.
                        for (EcohavenTreeProfiles.TreeSpawn tree : profile.trees()) {
                            generation.addFeature(
                                    GenerationStep.Decoration.VEGETAL_DECORATION,
                                    EcohavenTreeProfiles.placedFeatureKey(tree)
                            );
                            // Small trees behind exposed coasts (CoastalTreeFilter).
                            generation.addFeature(
                                    GenerationStep.Decoration.VEGETAL_DECORATION,
                                    EcohavenTreeProfiles.coastalPlacedFeatureKey(tree)
                            );
                        }
                    });
        }
    }

    /**
     * Everything that decorates the ground: woodland surface, ground objects
     * (NBT logs/stumps/rocks), ground details (moss, mushrooms, soil…),
     * vegetation and reduced leaf litter.
     *
     * All of it is added in POST_PROCESSING so it is appended after the
     * trees (vanilla trees are already in the list; Ecohaven trees are added
     * in REPLACEMENTS). The surface, details and vegetation measure the
     * canopy above the ground, and tree templates would otherwise overwrite
     * logs and rocks placed before them.
     *
     * The order inside one biome is explicit, because every step is added by
     * the same modification:
     *   1. woodland surface  - covered grass becomes patched grass/dirt
     *   2. ground objects    - NBT templates, on grass or patched grass
     *   3. coastal scrub     - shrubs, bracken, bramble on exposed coasts
     *   4. ground details    - shade/moisture-driven, on grass or patched grass
     *   5. vegetation        - plants fill the remaining free ground
     *   6. reduced leaf litter
     *
     * Ground details and vegetation are added to EVERY overworld biome:
     * they look up the profile per column and do nothing where a biome has
     * none, so a datapack profile for any biome works without code changes.
     * Overworld biomes outside the known sets get steps 1-5 from a second
     * POST_PROCESSING modification, in the same order.
     */
    private static void registerDecoration() {
        Set<ResourceKey<Biome>> woodland = Woodland.BIOMES;
        Set<ResourceKey<Biome>> litter = new LinkedHashSet<>();
        for (EcohavenTreeProfiles.BiomeProfile profile : EcohavenTreeProfiles.profiles()) {
            if (REDUCED_LEAF_LITTER_PROFILES.contains(profile.id())) {
                litter.add(profile.biome());
            }
        }

        Set<ResourceKey<Biome>> vegetation = new LinkedHashSet<>();
        for (VegetationProfile profile : BiomeVegetationProfiles.profiles()) {
            vegetation.add(profile.biome());
        }

        Set<ResourceKey<Biome>> details = new LinkedHashSet<>();
        for (GroundFeatureProfiles.Profile profile : GroundFeatureProfiles.profiles()) {
            details.add(profile.biome());
        }

        Set<ResourceKey<Biome>> all = new LinkedHashSet<>(woodland);
        all.addAll(vegetation);
        all.addAll(details);

        for (ResourceKey<Biome> biome : all) {
            boolean addLitter = litter.contains(biome);

            BiomeModifications.create(id("decoration/" + biome.identifier().getPath()))
                    .add(ModificationPhase.POST_PROCESSING,
                            BiomeSelectors.includeByKey(biome),
                            context -> {
                        var generation = context.getGenerationSettings();
                        addSurfaceObjectsDetailsAndVegetation(generation);
                        if (addLitter) {
                            generation.addFeature(
                                    GenerationStep.Decoration.VEGETAL_DECORATION,
                                    EcohavenWorldPlacedFeatures.REDUCED_LEAF_LITTER_PLACED_FEATURE_KEY
                            );
                        }
                    });
        }

        // Remaining overworld biomes, still after trees. Wood categories
        // self-disable where there is no wood palette; rock categories use
        // the rock profiles (with a default); details and vegetation only
        // act where a (possibly datapack) profile exists.
        BiomeModifications.create(id("ground_objects/overworld"))
                .add(ModificationPhase.POST_PROCESSING,
                        BiomeSelectors.foundInOverworld()
                                .and(context -> !all.contains(context.getBiomeKey())),
                        context -> addSurfaceObjectsDetailsAndVegetation(context.getGenerationSettings()));
    }

    /**
     * Steps 1-5 of the decoration order, shared by both modifications. The
     * woodland surface is in every overworld biome too: it decides per
     * column (forest-floor tag, or a woodland biome) and skips the rest, so
     * forests added to the ecology:forest_floor tag by a datapack work.
     */
    private static void addSurfaceObjectsDetailsAndVegetation(
            net.fabricmc.fabric.api.biome.v1.BiomeModificationContext.GenerationSettingsContext generation
    ) {
        generation.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, WoodlandSurfaceFeature.PLACED_FEATURE_KEY);
        for (EcohavenGroundFeatureProfiles.Category category :
                EcohavenGroundFeatureProfiles.categories()) {
            generation.addFeature(
                    GenerationStep.Decoration.VEGETAL_DECORATION,
                    EcohavenGroundFeatureProfiles.placedFeatureKey(category.id())
            );
        }
        generation.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, CoastalScrubFeature.PLACED_FEATURE_KEY);
        generation.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, GroundFeature.PLACED_FEATURE_KEY);
        generation.addFeature(GenerationStep.Decoration.VEGETAL_DECORATION, VegetationFeature.PLACED_FEATURE_KEY);
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    private static ResourceKey<Biome> vanillaBiome(String path) {
        return ResourceKey.create(
                Registries.BIOME,
                Identifier.fromNamespaceAndPath("minecraft", path)
        );
    }

    private static void logBiomeFeatures(net.minecraft.server.MinecraftServer server) {
        var biomeRegistry = server.registryAccess().lookupOrThrow(Registries.BIOME);
        LOGGER.info("========== ECOHAVEN BIOME FEATURE REPORT ==========");
        for (var biomeId : biomeRegistry.keySet()) {
            var biomeEntry = biomeRegistry.get(biomeId);
            if (biomeEntry.isEmpty()) continue;
            Biome biome = biomeEntry.get().value();
            if (biome == null) continue;
            LOGGER.info("BIOME: {}", biomeId);
            for (var featureStep : biome.getGenerationSettings().features()) {
                for (var featureHolder : featureStep) {
                    featureHolder.unwrapKey().ifPresent(key -> LOGGER.info("  FEATURE: {}", key));
                }
            }
        }
        LOGGER.info("========== END ECOHAVEN BIOME FEATURE REPORT ==========");
    }
}
