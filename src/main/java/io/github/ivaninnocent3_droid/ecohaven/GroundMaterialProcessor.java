
package io.github.ivaninnocent3_droid.ecohaven;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Converts material-bearing blocks in a generic ground-object template into
 * the material selected for the biome. The replacement is name-based, so it
 * also supports compatible modded block families when the corresponding
 * target block exists in the same namespace.
 */
public final class GroundMaterialProcessor implements StructureProcessor {

    public static final MapCodec<GroundMaterialProcessor> MAP_CODEC =
            RecordCodecBuilder.mapCodec(instance -> instance.group(
                    com.mojang.serialization.Codec.STRING.fieldOf("material")
                            .forGetter(processor -> processor.material),
                    com.mojang.serialization.Codec.BOOL.fieldOf("wood")
                            .forGetter(processor -> processor.wood)
            ).apply(instance, GroundMaterialProcessor::new));

    private static final List<String> WOOD_TYPES =
            EcohavenGroundFeatureProfiles.knownWoodTypes().stream()
                    .sorted(Comparator.comparingInt(String::length).reversed())
                    .toList();

    private static final List<String> ROCK_TYPES = List.of(
            "red_sandstone", "cobblestone", "blackstone", "deepslate",
            "sandstone", "granite", "andesite", "diorite", "dripstone",
            "calcite", "basalt", "netherrack", "end_stone", "tuff", "stone"
    ).stream()
            .sorted(Comparator.comparingInt(String::length).reversed())
            .toList();

    private final String material;
    private final boolean wood;

    public GroundMaterialProcessor(String material, boolean wood) {
        this.material = material == null ? "" : material;
        this.wood = wood;
    }

    /**
     * Registers this processor's codec directly.
     * Minecraft 26.3 uses MapCodec entries in STRUCTURE_PROCESSOR.
     */
    public static void register() {
        Identifier id = Ecohaven.id("ground_material");

        if (!BuiltInRegistries.STRUCTURE_PROCESSOR.containsKey(id)) {
            Registry.register(
                    BuiltInRegistries.STRUCTURE_PROCESSOR,
                    id,
                    MAP_CODEC
            );
        }
    }

    @Override
    public MapCodec<GroundMaterialProcessor> codec() {
        return MAP_CODEC;
    }

    @Override
    public StructureTemplate.StructureBlockInfo processBlock(
            LevelReader level,
            BlockPos targetPosition,
            BlockPos referencePos,
            BlockPos templateRelativePos,
            StructureTemplate.StructureBlockInfo processedBlockInfo,
            StructurePlaceSettings settings
    ) {
        if (material.isBlank()) {
            return processedBlockInfo;
        }

        BlockState original = processedBlockInfo.state();
        Identifier sourceId =
                BuiltInRegistries.BLOCK.getKey(original.getBlock());

        String replacementPath = wood
                ? replaceWoodPath(sourceId.getPath())
                : replaceRockPath(sourceId.getPath());

        if (replacementPath == null
                || replacementPath.equals(sourceId.getPath())) {
            return processedBlockInfo;
        }

        Identifier replacementId = Identifier.fromNamespaceAndPath(
                sourceId.getNamespace(),
                replacementPath
        );

        Optional<Block> replacementBlock =
                BuiltInRegistries.BLOCK.getOptional(replacementId);

        if (replacementBlock.isEmpty()) {
            return processedBlockInfo;
        }

        BlockState replacement = copyCompatibleProperties(
                original,
                replacementBlock.get().defaultBlockState()
        );

        return new StructureTemplate.StructureBlockInfo(
                processedBlockInfo.pos(),
                replacement,
                processedBlockInfo.nbt()
        );
    }

    private String replaceWoodPath(String path) {
        // Handle stripped_<wood>_* before ordinary <wood>_* names.
        for (String source : WOOD_TYPES) {
            String prefix = "stripped_" + source + "_";

            if (path.startsWith(prefix)) {
                return "stripped_" + material + "_"
                        + path.substring(prefix.length());
            }
        }

        for (String source : WOOD_TYPES) {
            String prefix = source + "_";

            if (path.startsWith(prefix)) {
                return material + "_"
                        + path.substring(prefix.length());
            }
        }

        return null;
    }

    private String replaceRockPath(String path) {
        // Cobblestone has no vanilla granite/andesite/diorite counterpart.
        // Only convert it when a matching target block is registered.
        if (path.equals("cobblestone")
                || path.startsWith("cobblestone_")) {
            return material + "_" + path;
        }

        if (path.equals("mossy_cobblestone")
                || path.startsWith("mossy_cobblestone_")) {
            return "mossy_" + material + "_cobblestone"
                    + path.substring("mossy_cobblestone".length());
        }

        for (String source : ROCK_TYPES) {
            int index = path.indexOf(source);

            while (index >= 0) {
                int end = index + source.length();

                boolean leftBoundary =
                        index == 0 || path.charAt(index - 1) == '_';

                boolean rightBoundary =
                        end == path.length() || path.charAt(end) == '_';

                if (leftBoundary && rightBoundary) {
                    return path.substring(0, index)
                            + material
                            + path.substring(end);
                }

                index = path.indexOf(source, index + 1);
            }
        }

        return null;
    }

    private static BlockState copyCompatibleProperties(
            BlockState source,
            BlockState target
    ) {
        BlockState result = target;

        for (Property<?> property : source.getProperties()) {
            result = copyProperty(source, result, property);
        }

        return result;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static BlockState copyProperty(
            BlockState source,
            BlockState target,
            Property property
    ) {
        if (!target.hasProperty(property)) {
            return target;
        }

        Comparable value = (Comparable) source.getValue(property);

        if (!property.getPossibleValues().contains(value)) {
            return target;
        }

        return target.setValue(property, value);
    }
}
