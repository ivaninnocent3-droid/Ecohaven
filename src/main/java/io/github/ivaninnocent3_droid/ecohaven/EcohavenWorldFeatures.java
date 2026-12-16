
package io.github.ivaninnocent3_droid.ecohaven;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation.VegetationFeature;
import net.minecraft.core.Holder;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.TemplateFeature;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorList;

public class EcohavenWorldFeatures {

    public static void configure(BootstrapContext<Feature> context) {
        StructureProcessorList processors = new StructureProcessorList(
                List.of(BlockIgnoreProcessor.STRUCTURE_AND_AIR)
        );

        Map<String, List<EcohavenTreeTemplateCatalog.TreeTemplate>> catalog =
                EcohavenTreeTemplateCatalog.discover();

        // Register tree features.
        for (EcohavenTreeProfiles.TreeSpawn tree :
                EcohavenTreeProfiles.allTreeSpawns()) {

            WeightedList.Builder<TemplateFeature.TemplateEntry> templates =
                    new WeightedList.Builder<>();

            int addedTemplates = 0;

            for (EcohavenTreeProfiles.FamilySpawn family :
                    tree.families()) {

                List<EcohavenTreeTemplateCatalog.TreeTemplate> variants =
                        catalog.get(family.family());

                if (variants == null || variants.isEmpty()) {
                    throw new IllegalStateException(
                            "Tree family '" + family.family()
                                    + "' is configured for spawn '"
                                    + tree.id()
                                    + "' but no matching NBT templates were discovered."
                    );
                }

                Set<String> discoveredVariants = new HashSet<>();

                for (EcohavenTreeTemplateCatalog.TreeTemplate variant :
                        variants) {

                    discoveredVariants.add(variant.variant());

                    int variantWeight = family.variantWeights()
                            .getOrDefault(variant.variant(), 1);

                    int sizeWeight = tree.sizeWeights().weight(variant.size());

                    // A size with weight zero is disabled for this biome.
                    if (sizeWeight == 0) {
                        continue;
                    }

                    int finalWeight = Math.multiplyExact(
                            Math.multiplyExact(family.weight(), sizeWeight),
                            variantWeight
                    );

                    templates.add(
                            TemplateFeature.TemplateEntry.of(
                                    variant.template()
                            ),
                            finalWeight
                    );

                    addedTemplates++;
                }

                // Ensure explicitly configured variants actually exist.
                for (String configuredVariant :
                        family.variantWeights().keySet()) {

                    if (!discoveredVariants.contains(configuredVariant)) {
                        throw new IllegalStateException(
                                "Tree variant '" + family.family()
                                        + "_" + configuredVariant
                                        + "' is configured for spawn '"
                                        + tree.id()
                                        + "' but no matching NBT template exists."
                        );
                    }
                }
            }

            if (addedTemplates == 0) {
                throw new IllegalStateException(
                        "Tree spawn '" + tree.id()
                                + "' has no templates with positive size weights. "
                                + "Check its TreeSizeWeights configuration."
                );
            }

            context.register(
                    EcohavenTreeProfiles.featureKey(tree),
                    new TemplateFeature(
                            templates.build(),
                            java.util.Optional.of(Holder.direct(processors))
                    )
            );
        }

        // Fallen logs use the same vanilla NBT TemplateFeature mechanism as trees.
        // Their templates are discovered during datagen, not at runtime.
        Map<String, List<EcohavenGroundFeatureCatalog.LogTemplate>> logCatalog =
                EcohavenGroundFeatureCatalog.discover();

        for (EcohavenGroundFeatureProfiles.LogSpawn logSpawn :
                EcohavenGroundFeatureProfiles.allLogSpawns()) {

            WeightedList.Builder<TemplateFeature.TemplateEntry> templates =
                    new WeightedList.Builder<>();

            int addedTemplates = 0;

            for (EcohavenGroundFeatureProfiles.FamilySpawn family :
                    logSpawn.families()) {

                List<EcohavenGroundFeatureCatalog.LogTemplate> variants =
                        logCatalog.get(family.family());

                if (variants == null || variants.isEmpty()) {
                    throw new IllegalStateException(
                            "Fallen-log family '" + family.family()
                                    + "' is configured for spawn '"
                                    + logSpawn.id()
                                    + "' but no matching NBT templates were discovered."
                    );
                }

                Set<String> discoveredVariants = new HashSet<>();

                for (EcohavenGroundFeatureCatalog.LogTemplate variant :
                        variants) {

                    discoveredVariants.add(variant.variant());

                    int variantWeight = family.variantWeights()
                            .getOrDefault(variant.variant(), 1);

                    int finalWeight = Math.multiplyExact(
                            family.weight(),
                            variantWeight
                    );

                    templates.add(
                            TemplateFeature.TemplateEntry.of(variant.template()),
                            finalWeight
                    );

                    addedTemplates++;
                }

                for (String configuredVariant :
                        family.variantWeights().keySet()) {

                    if (!discoveredVariants.contains(configuredVariant)) {
                        throw new IllegalStateException(
                                "Fallen-log variant '" + family.family()
                                        + "_" + configuredVariant
                                        + "' is configured for spawn '"
                                        + logSpawn.id()
                                        + "' but no matching NBT template exists."
                        );
                    }
                }
            }

            if (addedTemplates == 0) {
                throw new IllegalStateException(
                        "Fallen-log spawn '" + logSpawn.id()
                                + "' has no valid templates."
                );
            }

            context.register(
                    logSpawn.featureKey(),
                    new TemplateFeature(
                            templates.build(),
                            java.util.Optional.of(Holder.direct(processors))
                    )
            );
        }

        context.register(
                WoodlandSurfaceFeature.FEATURE_KEY,
                new WoodlandSurfaceFeature()
        );

        context.register(
                VegetationFeature.FEATURE_KEY,
                new VegetationFeature()
        );

        context.register(
                GroundFeature.FEATURE_KEY,
                new GroundFeature()
        );
    }
}
