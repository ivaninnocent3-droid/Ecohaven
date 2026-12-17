package io.github.ivaninnocent3_droid.ecohaven;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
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

/** Places biome- and material-aware ground-object NBT templates. */
public record GroundObjectFeature(
        String category,
        List<TemplateChoice> templates,
        Optional<Holder<StructureProcessorList>> processors
) implements Feature {

    public static final MapCodec<GroundObjectFeature> CODEC =
            RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.STRING.fieldOf("category").forGetter(GroundObjectFeature::category),
                    TemplateChoice.CODEC.listOf().fieldOf("templates")
                            .forGetter(GroundObjectFeature::templates),
                    StructureProcessorType.LIST_CODEC.optionalFieldOf("processors")
                            .forGetter(GroundObjectFeature::processors)
            ).apply(instance, GroundObjectFeature::new));

    public GroundObjectFeature {
        templates = List.copyOf(templates);
        processors = processors == null ? Optional.empty() : processors;
    }

    /** Safe to call from both normal initialization and datagen initialization. */
    public static void register() {
        Identifier id = Ecohaven.id("ground_object");
        if (!BuiltInRegistries.FEATURE_TYPE.containsKey(id)) {
            Registry.register(BuiltInRegistries.FEATURE_TYPE, id, CODEC);
        }
    }

    @Override
    public MapCodec<GroundObjectFeature> codec() {
        return CODEC;
    }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator chunkGenerator,
            RandomSource random, BlockPos origin) {
        ResourceKey<Biome> biome = level.getBiome(origin).unwrapKey().orElse(null);
        if (biome == null) return false;

        TemplateChoice selected = chooseTemplate(random, biome);
        if (selected == null) return false;

        Rotation rotation = Rotation.values()[random.nextInt(Rotation.values().length)];
        StructureTemplateManager manager = level.getLevel().getServer().getStructureTemplateManager();
        StructureTemplate template = manager.getOrCreate(selected.template());
        Vec3i offsetX = rotation.rotate(Direction.Axis.X.getNegative()).getUnitVec3i()
                .multiply(template.getSize().get(Direction.Axis.X) / 2);
        Vec3i offsetZ = rotation.rotate(Direction.Axis.Z.getNegative()).getUnitVec3i()
                .multiply(template.getSize().get(Direction.Axis.Z) / 2);
        BlockPos position = origin.offset(offsetX).offset(offsetZ);
        StructurePlaceSettings settings = new StructurePlaceSettings()
                .setRotation(rotation).setRandom(random);

        if (processors.isPresent()) {
            for (StructureProcessor processor : processors.get().value().list()) {
                settings.addProcessor(processor);
            }
        }

        // The selected biome material is now applied to every compatible block
        // in the NBT, not merely used to choose a material-specific template.
        if (!selected.material().isEmpty()) {
            settings.addProcessor(new GroundMaterialProcessor(
                    selected.material(), isWoodCategory()
            ));
        }

        return template.placeInWorld(level, position, position, settings, random, 3);
    }

    private TemplateChoice chooseTemplate(RandomSource random, ResourceKey<Biome> biome) {
        if (templates.isEmpty()) return null;
        String biomeId = biome.identifier().toString();
        Map<String, Integer> materialWeights = isWoodCategory()
                ? EcohavenGroundFeatureProfiles.woodWeightsFor(biome)
                : EcohavenRockMaterialProfiles.weightsFor(biome);

        // Wood objects only belong in biomes whose tree profile defines a
        // wood palette. This prevents generic oak templates leaking into
        // unrelated biomes that have no configured tree family.
        if (isWoodCategory() && materialWeights.isEmpty()) return null;

        boolean hasApplicableGeneral = templates.stream().anyMatch(choice ->
                choice.material().isEmpty() && appliesToBiome(choice, biomeId));
        List<Map.Entry<String, Integer>> eligible = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : materialWeights.entrySet()) {
            boolean hasApplicableSpecific = templates.stream().anyMatch(choice ->
                    choice.material().equals(entry.getKey()) && appliesToBiome(choice, biomeId));
            if (hasApplicableGeneral || hasApplicableSpecific) eligible.add(entry);
        }

        String material = "";
        if (!eligible.isEmpty()) {
            int total = 0;
            for (Map.Entry<String, Integer> entry : eligible) {
                total = Math.addExact(total, entry.getValue());
            }
            int roll = random.nextInt(total);
            for (Map.Entry<String, Integer> entry : eligible) {
                roll -= entry.getValue();
                if (roll < 0) {
                    material = entry.getKey();
                    break;
                }
            }
        } else if (!hasApplicableGeneral) {
            return null;
        }

        List<TemplateChoice> resolved = resolveForBiomeAndMaterial(biomeId, material);
        if (resolved.isEmpty()) return null;
        int totalWeight = 0;
        for (TemplateChoice choice : resolved) {
            totalWeight = Math.addExact(totalWeight, choice.weight());
        }
        int roll = random.nextInt(totalWeight);
        for (TemplateChoice choice : resolved) {
            roll -= choice.weight();
            if (roll < 0) return choice;
        }
        return resolved.get(resolved.size() - 1);
    }

    private boolean isWoodCategory() {
        return category.equals("fallen_logs") || category.equals("stumps")
                || category.equals("wood_piles");
    }

    private static boolean appliesToBiome(TemplateChoice choice, String biomeId) {
        return choice.biome().isEmpty() || choice.biome().equals(biomeId);
    }

    /**
     * For each family/variant slot, specificity is ordered as:
     * global general < global material < biome general < biome + material.
     * This applies equally to normal slots (01-99) and additive slots (101+).
     */
    private List<TemplateChoice> resolveForBiomeAndMaterial(String biome, String material) {
        Map<String, TemplateChoice> bestBySlot = new LinkedHashMap<>();
        Map<String, Integer> specificityBySlot = new LinkedHashMap<>();
        for (TemplateChoice choice : templates) {
            if (!choice.material().isEmpty() && !choice.material().equals(material)) continue;
            if (!appliesToBiome(choice, biome)) continue;
            int specificity = (choice.biome().isEmpty() ? 0 : 2)
                    + (choice.material().isEmpty() ? 0 : 1);
            String slot = choice.family() + "|" + choice.variant();
            int previous = specificityBySlot.getOrDefault(slot, -1);
            if (specificity > previous) {
                bestBySlot.put(slot, choice);
                specificityBySlot.put(slot, specificity);
            }
        }
        List<TemplateChoice> resolved = new ArrayList<>(bestBySlot.values());
        resolved.sort(Comparator.comparing(TemplateChoice::family)
                .thenComparingInt(TemplateChoice::variant));
        return resolved;
    }

    public record TemplateChoice(
            String family,
            String material,
            String biome,
            int variant,
            Identifier template,
            int weight
    ) {
        public static final Codec<TemplateChoice> CODEC = RecordCodecBuilder.create(instance ->
                instance.group(
                        Codec.STRING.fieldOf("family").forGetter(TemplateChoice::family),
                        Codec.STRING.fieldOf("material").forGetter(TemplateChoice::material),
                        Codec.STRING.fieldOf("biome").forGetter(TemplateChoice::biome),
                        Codec.INT.fieldOf("variant").forGetter(TemplateChoice::variant),
                        Identifier.CODEC.fieldOf("template").forGetter(TemplateChoice::template),
                        Codec.INT.fieldOf("weight").forGetter(TemplateChoice::weight)
                ).apply(instance, TemplateChoice::new));

        public TemplateChoice {
            if (family == null || family.isBlank()) {
                throw new IllegalArgumentException("Ground-object family cannot be blank");
            }
            if (material == null) material = "";
            if (biome == null) biome = "";
            if (variant < 1 || variant == 100) {
                throw new IllegalArgumentException(
                        "Ground-object variant must be 01-99 or 101+: " + variant);
            }
            if (template == null || weight < 1) {
                throw new IllegalArgumentException("Invalid ground-object template entry");
            }
        }
    }
}
