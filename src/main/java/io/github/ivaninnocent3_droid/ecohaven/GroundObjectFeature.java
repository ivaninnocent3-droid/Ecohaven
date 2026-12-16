package io.github.ivaninnocent3_droid.ecohaven;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorList;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.core.Vec3i;

/**
 * Places a weighted, biome-aware pool of ground-object NBT templates.
 *
 * Template discovery happens during datagen. Runtime only reads the
 * serialized template choices and the static biome wood profile.
 */
public record GroundObjectFeature(
        String category,
        List<TemplateChoice> templates,
        Optional<Holder<StructureProcessorList>> processors
) implements Feature {

    public static final MapCodec<GroundObjectFeature> CODEC =
            RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.STRING.fieldOf("category")
                            .forGetter(GroundObjectFeature::category),
                    TemplateChoice.CODEC.listOf().fieldOf("templates")
                            .forGetter(GroundObjectFeature::templates),
                    StructureProcessorType.LIST_CODEC.optionalFieldOf("processors")
                            .forGetter(GroundObjectFeature::processors)
            ).apply(instance, GroundObjectFeature::new));

    public GroundObjectFeature {
        templates = List.copyOf(templates);
        processors = processors == null ? Optional.empty() : processors;
    }

    public static void register() {
        Registry.register(
                BuiltInRegistries.FEATURE_TYPE,
                Ecohaven.id("ground_object"),
                CODEC
        );
    }

    @Override
    public MapCodec<GroundObjectFeature> codec() {
        return CODEC;
    }

    @Override
    public boolean place(
            WorldGenLevel level,
            ChunkGenerator chunkGenerator,
            RandomSource random,
            BlockPos origin
    ) {
        ResourceKey<Biome> biome = level.getBiome(origin).unwrapKey().orElse(null);
        if (biome == null) {
            return false;
        }

        TemplateChoice selected = chooseTemplate(
                random,
                EcohavenGroundFeatureProfiles.woodWeightsFor(biome)
        );
        if (selected == null) {
            return false;
        }

        Rotation rotation = Rotation.values()[random.nextInt(Rotation.values().length)];
        StructureTemplateManager manager =
                level.getLevel().getServer().getStructureTemplateManager();
        StructureTemplate template = manager.getOrCreate(selected.template());

        Vec3i offsetX = rotation.rotate(Direction.Axis.X.getNegative())
                .getUnitVec3i()
                .multiply(template.getSize().get(Direction.Axis.X) / 2);
        Vec3i offsetZ = rotation.rotate(Direction.Axis.Z.getNegative())
                .getUnitVec3i()
                .multiply(template.getSize().get(Direction.Axis.Z) / 2);
        BlockPos position = origin.offset(offsetX).offset(offsetZ);

        StructurePlaceSettings settings =
                new StructurePlaceSettings().setRotation(rotation).setRandom(random);

        if (processors.isPresent()) {
            for (StructureProcessor processor : processors.get().value().list()) {
                settings.addProcessor(processor);
            }
        }

        return template.placeInWorld(
                level, position, position, settings, random, 3
        );
    }

    private TemplateChoice chooseTemplate(
            RandomSource random,
            Map<String, Integer> biomeWoodWeights
    ) {
        if (templates.isEmpty()) {
            return null;
        }

        boolean hasGeneralTemplates = templates.stream()
                .anyMatch(choice -> choice.material().isEmpty());

        List<Map.Entry<String, Integer>> eligibleMaterials = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : biomeWoodWeights.entrySet()) {
            boolean hasSpecificTemplates = templates.stream()
                    .anyMatch(choice -> choice.material().equals(entry.getKey()));
            if (hasGeneralTemplates || hasSpecificTemplates) {
                eligibleMaterials.add(entry);
            }
        }

        String selectedMaterial;
        if (eligibleMaterials.isEmpty()) {
            if (!hasGeneralTemplates) {
                return null;
            }
            selectedMaterial = "";
        } else {
            int total = 0;
            for (Map.Entry<String, Integer> entry : eligibleMaterials) {
                total = Math.addExact(total, entry.getValue());
            }

            int roll = random.nextInt(total);
            selectedMaterial = eligibleMaterials.get(0).getKey();
            for (Map.Entry<String, Integer> entry : eligibleMaterials) {
                roll -= entry.getValue();
                if (roll < 0) {
                    selectedMaterial = entry.getKey();
                    break;
                }
            }
        }

        List<TemplateChoice> resolved = resolveForMaterial(selectedMaterial);
        if (resolved.isEmpty()) {
            return null;
        }

        int totalWeight = 0;
        for (TemplateChoice choice : resolved) {
            totalWeight = Math.addExact(totalWeight, choice.weight());
        }

        int roll = random.nextInt(totalWeight);
        for (TemplateChoice choice : resolved) {
            roll -= choice.weight();
            if (roll < 0) {
                return choice;
            }
        }

        return resolved.get(resolved.size() - 1);
    }

    /**
     * Merges general designs with the selected material's designs:
     * - 01-99: material-specific entries replace the same general slot.
     * - 101+: general and material-specific entries are both additional.
     */
    private List<TemplateChoice> resolveForMaterial(String material) {
        Map<String, Map<Integer, TemplateChoice>> generalSlots = new LinkedHashMap<>();
        Map<String, Map<Integer, TemplateChoice>> materialSlots = new LinkedHashMap<>();
        List<TemplateChoice> additions = new ArrayList<>();

        for (TemplateChoice choice : templates) {
            boolean general = choice.material().isEmpty();
            boolean specific = !material.isEmpty()
                    && choice.material().equals(material);
            if (!general && !specific) {
                continue;
            }

            if (choice.variant() >= 101) {
                additions.add(choice);
                continue;
            }

            Map<String, Map<Integer, TemplateChoice>> target =
                    general ? generalSlots : materialSlots;
            target.computeIfAbsent(choice.family(), ignored -> new LinkedHashMap<>())
                    .put(choice.variant(), choice);
        }

        List<TemplateChoice> resolved = new ArrayList<>();
        for (Map.Entry<String, Map<Integer, TemplateChoice>> family :
                generalSlots.entrySet()) {
            Map<Integer, TemplateChoice> slots =
                    new LinkedHashMap<>(family.getValue());
            Map<Integer, TemplateChoice> overrides =
                    materialSlots.get(family.getKey());
            if (overrides != null) {
                slots.putAll(overrides);
            }
            resolved.addAll(slots.values());
        }

        // A material-specific family can introduce a slot that has no
        // corresponding general design.
        for (Map.Entry<String, Map<Integer, TemplateChoice>> family :
                materialSlots.entrySet()) {
            if (!generalSlots.containsKey(family.getKey())) {
                resolved.addAll(family.getValue().values());
            }
        }

        resolved.addAll(additions);
        resolved.sort(Comparator
                .comparing(TemplateChoice::family)
                .thenComparingInt(TemplateChoice::variant)
                .thenComparing(TemplateChoice::material));
        return resolved;
    }

    public record TemplateChoice(
            String family,
            String material,
            int variant,
            Identifier template,
            int weight
    ) {
        public static final Codec<TemplateChoice> CODEC =
                RecordCodecBuilder.create(instance -> instance.group(
                        Codec.STRING.fieldOf("family")
                                .forGetter(TemplateChoice::family),
                        Codec.STRING.fieldOf("material")
                                .forGetter(TemplateChoice::material),
                        Codec.INT.fieldOf("variant")
                                .forGetter(TemplateChoice::variant),
                        Identifier.CODEC.fieldOf("template")
                                .forGetter(TemplateChoice::template),
                        Codec.INT.fieldOf("weight")
                                .forGetter(TemplateChoice::weight)
                ).apply(instance, TemplateChoice::new));

        public TemplateChoice {
            if (family == null || family.isBlank()) {
                throw new IllegalArgumentException("Ground-object family cannot be blank");
            }
            if (material == null) {
                material = "";
            }
            if (variant < 1 || variant == 100) {
                throw new IllegalArgumentException(
                        "Ground-object variant must be 01-99 or 101+: " + variant
                );
            }
            if (template == null || weight < 1) {
                throw new IllegalArgumentException("Invalid ground-object template entry");
            }
        }
    }
}
