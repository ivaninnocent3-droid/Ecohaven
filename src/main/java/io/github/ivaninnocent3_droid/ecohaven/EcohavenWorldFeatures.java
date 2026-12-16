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

        Map<String, List<EcohavenTreeTemplateCatalog.TreeTemplate>> treeCatalog =
                EcohavenTreeTemplateCatalog.discover();

        // Register tree features.
        for (EcohavenTreeProfiles.TreeSpawn tree :
                EcohavenTreeProfiles.allTreeSpawns()) {

            WeightedList.Builder<TemplateFeature.TemplateEntry> templates =
                    new WeightedList.Builder<>();

            int addedTemplates = 0;

            for (EcohavenTreeProfiles.FamilySpawn family : tree.families()) {
                List<EcohavenTreeTemplateCatalog.TreeTemplate> variants =
                        treeCatalog.get(family.family());

                if (variants == null || variants.isEmpty()) {
                    throw new IllegalStateException(
                            "Tree family '" + family.family()
                                    + "' is configured for spawn '" + tree.id()
                                    + "' but no matching NBT templates were discovered."
                    );
                }

                Set<String> discoveredVariants = new HashSet<>();

                for (EcohavenTreeTemplateCatalog.TreeTemplate variant : variants) {
                    discoveredVariants.add(variant.variant());

                    int variantWeight = family.variantWeights()
                            .getOrDefault(variant.variant(), 1);
                    int sizeWeight = tree.sizeWeights().weight(variant.size());
                    if (sizeWeight == 0) {
                        continue;
                    }

                    int finalWeight = Math.multiplyExact(
                            Math.multiplyExact(family.weight(), sizeWeight),
                            variantWeight
                    );

                    templates.add(
                            TemplateFeature.TemplateEntry.of(variant.template()),
                            finalWeight
                    );
                    addedTemplates++;
                }

                for (String configuredVariant : family.variantWeights().keySet()) {
                    if (!discoveredVariants.contains(configuredVariant)) {
                        throw new IllegalStateException(
                                "Tree variant '" + family.family() + "_" + configuredVariant
                                        + "' is configured for spawn '" + tree.id()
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

        // Ground-object templates are discovered only during datagen.
        // Empty categories are registered as safe no-op features, allowing
        // new NBT families to be added without changing runtime code.
        Map<String, List<GroundObjectFeature.TemplateChoice>> groundCatalog =
                EcohavenGroundFeatureCatalog.discover();

        for (EcohavenGroundFeatureProfiles.Category category :
                EcohavenGroundFeatureProfiles.categories()) {
            context.register(
                    EcohavenGroundFeatureProfiles.featureKey(category.id()),
                    new GroundObjectFeature(
                            category.id(),
                            groundCatalog.getOrDefault(category.id(), List.of()),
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
