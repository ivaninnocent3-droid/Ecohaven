package io.github.ivaninnocent3_droid.ecohaven;

import java.util.ArrayList;
import java.util.HashMap;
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
        // Trees also extend wide bases down to the ground (or skip the tree).
        StructureProcessorList treeProcessors = new StructureProcessorList(
                List.of(BlockIgnoreProcessor.STRUCTURE_AND_AIR, TreeBaseProcessor.INSTANCE)
        );

        Map<String, List<EcohavenTreeTemplateCatalog.TreeTemplate>> treeCatalog =
                EcohavenTreeTemplateCatalog.discover();

        // Register tree features.
        for (EcohavenTreeProfiles.TreeSpawn tree :
                EcohavenTreeProfiles.allTreeSpawns()) {

            List<TemplateFeature.TemplateEntry> entries = new ArrayList<>();
            List<Long> weights = new ArrayList<>();

            // Family weights describe each family's share of the trees, so
            // a family's template weights are normalised by its own total.
            // Without this, a family with more templates would win more often
            // than its weight says. scale is the LCM of all family totals,
            // which keeps every final weight an exact integer.
            Map<String, Integer> familyTotals = new HashMap<>();
            long scale = 1;
            for (EcohavenTreeProfiles.FamilySpawn family : tree.families()) {
                List<EcohavenTreeTemplateCatalog.TreeTemplate> variants =
                        treeCatalog.getOrDefault(family.family(), List.of());
                int total = 0;
                for (EcohavenTreeTemplateCatalog.TreeTemplate variant : variants) {
                    total += tree.sizeWeights().weight(variant.size())
                            * family.variantWeights().getOrDefault(variant.variant(), 1);
                }
                familyTotals.put(family.family(), total);
                if (total > 0) {
                    scale = lcm(scale, total);
                }
            }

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

                    long finalWeight = Math.multiplyExact(
                            Math.multiplyExact(
                                    (long) family.weight() * sizeWeight,
                                    variantWeight
                            ),
                            scale / familyTotals.get(family.family())
                    );

                    entries.add(TemplateFeature.TemplateEntry.of(variant.template()));
                    weights.add(finalWeight);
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

            if (entries.isEmpty()) {
                throw new IllegalStateException(
                        "Tree spawn '" + tree.id()
                                + "' has no templates with positive size weights. "
                                + "Check its TreeSizeWeights configuration."
                );
            }

            // Reduce by the common divisor so the generated JSON stays readable.
            long divisor = 0;
            for (long weight : weights) {
                divisor = gcd(divisor, weight);
            }

            WeightedList.Builder<TemplateFeature.TemplateEntry> templates =
                    new WeightedList.Builder<>();
            for (int i = 0; i < entries.size(); i++) {
                templates.add(entries.get(i), Math.toIntExact(weights.get(i) / divisor));
            }

            context.register(
                    EcohavenTreeProfiles.featureKey(tree),
                    new TemplateFeature(
                            templates.build(),
                            java.util.Optional.of(Holder.direct(treeProcessors))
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

    private static long gcd(long a, long b) {
        while (b != 0) {
            long t = a % b;
            a = b;
            b = t;
        }
        return a;
    }

    private static long lcm(long a, long b) {
        return Math.multiplyExact(a / gcd(a, b), b);
    }
}
