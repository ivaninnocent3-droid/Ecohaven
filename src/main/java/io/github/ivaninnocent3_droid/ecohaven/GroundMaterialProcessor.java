package io.github.ivaninnocent3_droid.ecohaven;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Recolours a generic ground-object template with the biome's materials.
 *
 * <p><b>Wood</b>: any block named {@code <wood>_<suffix>} (log, wood, planks,
 * slab, stairs, fence, fence_gate, trapdoor, button…) or
 * {@code stripped_<wood>_<suffix>} becomes the same suffix in the target
 * wood. Nether stems/hyphae and bamboo blocks are mapped to and from
 * log/wood. GroundObjectFeature passes a single wood per object, so one log
 * pile never mixes woods.
 *
 * <p><b>Stone</b>: blocks from a known stone family (cobblestone, stone,
 * granite, andesite, …) in one of the shapes full / slab / stairs / wall are
 * replaced block by block with a stone picked from the weighted material
 * map. Only materials that actually have the needed shape are considered
 * (calcite has no slab, stone has no wall…), so the silhouette of the NBT is
 * always preserved. If no material has the shape, the block is kept.
 * With a moss chance, a stone whose mossy variant exists
 * ({@code mossy_<block>}: cobblestone and its slab/stairs/wall, stone
 * bricks…) turns mossy with that chance, block by block.
 *
 * <p>Block states (axis, facing, half, waterlogged, wall sides…) are copied
 * wherever the target block has the same property.
 */
public final class GroundMaterialProcessor implements StructureProcessor {

    public static final MapCodec<GroundMaterialProcessor> MAP_CODEC =
            RecordCodecBuilder.mapCodec(instance -> instance.group(
                    Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("materials")
                            .forGetter(processor -> processor.materials),
                    Codec.BOOL.fieldOf("wood")
                            .forGetter(processor -> processor.wood),
                    Codec.FLOAT.optionalFieldOf("moss_chance", 0.0F)
                            .forGetter(processor -> processor.mossChance)
            ).apply(instance, GroundMaterialProcessor::new));

    private static final List<String> WOOD_TYPES =
            EcohavenGroundFeatureProfiles.knownWoodTypes().stream()
                    .sorted(Comparator.comparingInt(String::length).reversed())
                    .toList();

    /** Source stone families recognised in templates, longest first. */
    private static final List<String> SOURCE_STONE_BASES = List.of(
            "mossy_cobblestone", "cobbled_deepslate", "red_sandstone",
            "dripstone_block", "cobblestone", "blackstone", "netherrack",
            "sandstone", "end_stone", "andesite", "deepslate", "granite",
            "diorite", "calcite", "basalt", "stone", "tuff"
    ).stream()
            .sorted(Comparator.comparingInt(String::length).reversed())
            .toList();

    private static final List<String> STONE_SHAPES = List.of("slab", "stairs", "wall");

    /** Material names whose block family has a different base id. */
    private static final Map<String, String> STONE_FAMILY_BASE = Map.of(
            "deepslate", "cobbled_deepslate",
            "dripstone", "dripstone_block"
    );

    private static final Map<Identifier, Optional<Block>> BLOCK_CACHE =
            new ConcurrentHashMap<>();

    private final Map<String, Integer> materials;
    private final boolean wood;
    private final float mossChance;

    public GroundMaterialProcessor(Map<String, Integer> materials, boolean wood) {
        this(materials, wood, 0.0F);
    }

    public GroundMaterialProcessor(
            Map<String, Integer> materials, boolean wood, float mossChance
    ) {
        // Sorted so the weighted roll is identical between JVM runs
        // (Map.of/Map.copyOf iteration order is randomised per JVM).
        Map<String, Integer> copy = new TreeMap<>();
        if (materials != null) {
            materials.forEach((material, weight) -> {
                if (material != null && !material.isBlank()
                        && weight != null && weight > 0) {
                    copy.put(material, weight);
                }
            });
        }
        this.materials = Collections.unmodifiableMap(copy);
        this.wood = wood;
        this.mossChance = Math.clamp(mossChance, 0.0F, 1.0F);
    }

    /** True if any of these stones has a mossy variant in its full-block form. */
    public static boolean anyHasMossyVariant(Iterable<String> materials) {
        for (String material : materials) {
            Block full = stoneBlock(material, "", "minecraft");
            if (full != null && mossyVariant(full) != null) return true;
        }
        return false;
    }

    /** Convenience for a single material. */
    public static GroundMaterialProcessor single(String material, boolean wood) {
        return new GroundMaterialProcessor(Map.of(material, 1), wood);
    }

    /** Safe to call from both normal initialisation and datagen. */
    public static void register() {
        Identifier id = Ecohaven.id("ground_material");

        if (!BuiltInRegistries.STRUCTURE_PROCESSOR.containsKey(id)) {
            Registry.register(BuiltInRegistries.STRUCTURE_PROCESSOR, id, MAP_CODEC);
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
        if (materials.isEmpty()) {
            return processedBlockInfo;
        }

        BlockState original = processedBlockInfo.state();
        Identifier sourceId = BuiltInRegistries.BLOCK.getKey(original.getBlock());
        RandomSource random = settings.getRandom(targetPosition);

        Block replacement = wood
                ? replaceWood(sourceId, random)
                : replaceStone(sourceId, random);

        if (replacement == null || replacement == original.getBlock()) {
            return processedBlockInfo;
        }

        return new StructureTemplate.StructureBlockInfo(
                processedBlockInfo.pos(),
                copyCompatibleProperties(original, replacement.defaultBlockState()),
                processedBlockInfo.nbt()
        );
    }

    // ------------------------------------------------------------------ wood

    private Block replaceWood(Identifier sourceId, RandomSource random) {
        String path = sourceId.getPath();
        boolean stripped = path.startsWith("stripped_");
        if (stripped) path = path.substring("stripped_".length());

        String suffix = null;
        for (String source : WOOD_TYPES) {
            if (path.startsWith(source + "_")) {
                suffix = normaliseWoodSuffix(path.substring(source.length() + 1));
                break;
            }
        }
        if (suffix == null) return null;

        String material = pickWeighted(materials, random);
        if (material == null) return null;

        String namespace = namespaceOf(material, sourceId.getNamespace());
        String name = nameOf(material);
        String prefix = stripped ? "stripped_" : "";

        for (String candidate : woodSuffixCandidates(name, suffix)) {
            Block block = block(namespace, prefix + name + "_" + candidate);
            if (block != null) return block;
        }
        return null;
    }

    /** Stem/hyphae (nether) and block (bamboo) are treated as log/wood. */
    private static String normaliseWoodSuffix(String suffix) {
        return switch (suffix) {
            case "stem", "block" -> "log";
            case "hyphae" -> "wood";
            default -> suffix;
        };
    }

    private static List<String> woodSuffixCandidates(String wood, String suffix) {
        List<String> candidates = new ArrayList<>(2);
        if (suffix.equals("log")) {
            candidates.add("log");
            candidates.add("stem");
            candidates.add("block");
        } else if (suffix.equals("wood")) {
            candidates.add("wood");
            candidates.add("hyphae");
            candidates.add("block");
        } else {
            candidates.add(suffix);
        }
        return candidates;
    }

    // ----------------------------------------------------------------- stone

    private Block replaceStone(Identifier sourceId, RandomSource random) {
        String shape = stoneShapeOf(sourceId.getPath());
        if (shape == null) return null;

        // Only materials that have this shape take part in the roll.
        Map<String, Integer> eligible = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : materials.entrySet()) {
            if (stoneBlock(entry.getKey(), shape, sourceId.getNamespace()) != null) {
                eligible.put(entry.getKey(), entry.getValue());
            }
        }

        String material = pickWeighted(eligible, random);
        if (material == null) return null;

        Block block = stoneBlock(material, shape, sourceId.getNamespace());
        if (block != null && mossChance > 0.0F) {
            Block mossy = mossyVariant(block);
            if (mossy != null && random.nextFloat() < mossChance) {
                return mossy;
            }
        }
        return block;
    }

    /** True if the block is mossy already or has a mossy_ variant (it gets moss by recolouring). */
    public static boolean takesMoss(Block block) {
        Identifier id = BuiltInRegistries.BLOCK.getKey(block);
        return id.getPath().startsWith("mossy_") || mossyVariant(block) != null;
    }

    /** mossy_<id> in the same namespace, if it exists. */
    private static Block mossyVariant(Block block) {
        Identifier id = BuiltInRegistries.BLOCK.getKey(block);
        if (id.getPath().startsWith("mossy_")) return null;
        return block(id.getNamespace(), "mossy_" + id.getPath());
    }

    /**
     * Returns "" for a full block, "slab"/"stairs"/"wall" for a shaped block,
     * or null if the path is not part of a known stone family.
     */
    private static String stoneShapeOf(String path) {
        for (String base : SOURCE_STONE_BASES) {
            if (path.equals(base)) return "";
            for (String shape : STONE_SHAPES) {
                if (path.equals(base + "_" + shape)) return shape;
            }
        }
        return null;
    }

    /** The full block a stone material names (granite → granite, deepslate → cobbled deepslate), or null. */
    public static Block fullStoneBlock(String material) {
        return stoneBlock(material, "", "minecraft");
    }

    private static Block stoneBlock(String material, String shape, String fallbackNamespace) {
        String namespace = namespaceOf(material, fallbackNamespace);
        String name = nameOf(material);
        String base = STONE_FAMILY_BASE.getOrDefault(name, name);
        return block(namespace, shape.isEmpty() ? base : base + "_" + shape);
    }

    // ---------------------------------------------------------------- shared

    private static String namespaceOf(String material, String fallback) {
        int colon = material.indexOf(':');
        return colon < 0 ? fallback : material.substring(0, colon);
    }

    private static String nameOf(String material) {
        int colon = material.indexOf(':');
        return colon < 0 ? material : material.substring(colon + 1);
    }

    private static Block block(String namespace, String path) {
        Identifier id = Identifier.tryBuild(namespace, path);
        if (id == null) return null;
        return BLOCK_CACHE
                .computeIfAbsent(id, key -> BuiltInRegistries.BLOCK.getOptional(key))
                .orElse(null);
    }

    private static String pickWeighted(Map<String, Integer> weights, RandomSource random) {
        if (weights.isEmpty()) return null;
        if (weights.size() == 1) return weights.keySet().iterator().next();

        int total = 0;
        for (int weight : weights.values()) total += weight;

        int roll = random.nextInt(total);
        for (Map.Entry<String, Integer> entry : weights.entrySet()) {
            roll -= entry.getValue();
            if (roll < 0) return entry.getKey();
        }
        return null;
    }

    private static BlockState copyCompatibleProperties(BlockState source, BlockState target) {
        BlockState result = target;
        for (Property<?> property : source.getProperties()) {
            result = copyProperty(source, result, property);
        }
        return result;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static BlockState copyProperty(BlockState source, BlockState target, Property property) {
        if (!target.hasProperty(property)) return target;

        Comparable value = (Comparable) source.getValue(property);
        if (!property.getPossibleValues().contains(value)) return target;

        return target.setValue(property, value);
    }
}
