package io.github.ivaninnocent3_droid.ecohaven;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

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
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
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
        Holder<Biome> biomeHolder = level.getBiome(origin);
        ResourceKey<Biome> biome = biomeHolder.unwrapKey().orElse(null);
        if (biome == null) return false;
        if (!categoryInfo().allowsBiome(biome.identifier().toString())) return false;

        Selection selection = chooseTemplate(random, biome);
        if (selection == null) return false;
        TemplateChoice selected = selection.template();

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

        // Never on top of / into another object or a tree trunk.
        BoundingBox box = template.getBoundingBox(settings, position);
        if (overlapsObject(level, box)) return false;
        // Logs, wood piles, walls and bones only on level ground (they would float over a dip).
        if (EcohavenGroundFeatureProfiles.flatOnly(category) && !ObjectFooting.isLevel(level, box)) return false;

        if (processors.isPresent()) {
            for (StructureProcessor processor : processors.get().value().list()) {
                settings.addProcessor(processor);
            }
        }

        // Recolour the NBT with the biome's materials (wood: one per object;
        // stone: a per-block mix within one stone set, with moss by humidity
        // and nearby water; see GroundMaterialProcessor).
        if (!selection.materials().isEmpty()) {
            float mossChance = 0.0F;
            if (selection.rockProfile() != null
                    && GroundMaterialProcessor.anyHasMossyVariant(selection.materials().keySet())) {
                mossChance = EcohavenRockMaterialProfiles.mossChance(
                        selection.rockProfile(), waterProximity(level, origin));
            }
            settings.addProcessor(new GroundMaterialProcessor(
                    selection.materials(), kind() == EcohavenGroundFeatureProfiles.MaterialKind.WOOD, mossChance
            ));
        }

        boolean placed = template.placeInWorld(level, position, position, settings, random, 3);

        if (!placed) return false;

        // Logs and stumps age with the conditions: moss, litter and shelf
        // mushrooms on them, mushrooms beside them (see FallenLogDecay).
        if (category.equals("fallen_logs") || category.equals("stumps")) {
            FallenLogDecay.decorate(level, random, biomeHolder,
                    box,
                    EcohavenRockMaterialProfiles.profileFor(biome).humidity(),
                    waterProximity(level, origin),
                    chunkGenerator.getSeaLevel());
        }
        // Objects sit in the ground on slopes instead of overhanging: each
        // column's lowest block is built down to the ground.
        ObjectFooting.seat(level, box);
        // Rocks: gravel/coarse dirt around big ones, pebbles near small ones.
        if (selection.stoneSet() != null) {
            // A trace of ore in some natural rocks (not cairns or walls), by the stone set.
            if (category.equals("small_rocks") || category.equals("large_rocks") || category.equals("boulders")) {
                RockOres.apply(level, random, box, selection.stoneSet());
            }
            // Moss carpets on the tops of stones that can't turn mossy themselves.
            RockMoss.carpet(level, random, box, biome, selection.stoneSet(),
                    EcohavenRockMaterialProfiles.mossCarpetChance(selection.rockProfile(), waterProximity(level, origin)));
            // Ivy hanging on rock sides in wet biomes.
            RockMoss.ivy(level, random, box, selection.stoneSet(),
                    selection.rockProfile().humidity(), waterProximity(level, origin));
            switch (category) {
                case "boulders" -> RockSurroundings.scatterAround(level, random,
                        box, 2,
                        selection.stoneSet(), waterProximity(level, origin));
                case "large_rocks" -> RockSurroundings.scatterAround(level, random,
                        box, 1,
                        selection.stoneSet(), waterProximity(level, origin));
                case "small_rocks" -> RockSurroundings.pebbles(level, random,
                        box, selection.stoneSet());
                default -> { }
            }
        }
        return true;
    }

    private EcohavenGroundFeatureProfiles.Category categoryInfo() {
        EcohavenGroundFeatureProfiles.Category info =
                EcohavenGroundFeatureProfiles.categoryOrNull(category);
        // Unknown id (e.g. a datapack feature JSON): treat as stone, anywhere.
        return info != null ? info : new EcohavenGroundFeatureProfiles.Category(
                category, 1, EcohavenGroundFeatureProfiles.MaterialKind.STONE, java.util.Set.of());
    }

    private EcohavenGroundFeatureProfiles.MaterialKind kind() {
        return categoryInfo().material();
    }

    /**
     * Whether the template's box (+1 block around, and the ground layer
     * below) already holds blocks of another ground object or a tree:
     * logs, slabs, stairs, walls, fences, cobblestone, buttons, shelf
     * mushrooms. Natural terrain, plants and leaves don't count, so rocks
     * may still sit against slopes and under canopies.
     */
    private static boolean overlapsObject(WorldGenLevel level, BoundingBox box) {
        for (BlockPos pos : BlockPos.betweenClosed(
                box.minX() - 1, box.minY() - 1, box.minZ() - 1,
                box.maxX() + 1, box.maxY(), box.maxZ() + 1)) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) continue;
            if (state.is(BlockTags.LOGS) || state.is(BlockTags.SLABS) || state.is(BlockTags.STAIRS)
                    || state.is(BlockTags.WALLS) || state.is(BlockTags.FENCES)
                    || state.is(BlockTags.BUTTONS) || state.is(Blocks.COBBLESTONE)
                    || state.is(Blocks.MOSSY_COBBLESTONE) || state.is(Blocks.SHELF_MUSHROOM)) {
                return true;
            }
        }
        return false;
    }

    /** How far around a rock to look for water when deciding on moss. */
    private static final int WATER_SCAN_RADIUS = 6;

    /**
     * 1 with water right beside the origin, falling linearly to 0 at
     * WATER_SCAN_RADIUS; 0 if none. Scans outward ring by ring (y -1..+1)
     * and stops at the first water, so it is cheap near water and at most
     * 13 x 13 x 3 fluid reads otherwise. Called for rocks (moss) and for
     * logs/stumps (decay).
     */
    private static float waterProximity(WorldGenLevel level, BlockPos origin) {
        BlockPos.MutableBlockPos check = new BlockPos.MutableBlockPos();
        for (int r = 1; r <= WATER_SCAN_RADIUS; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    for (int dy = -1; dy <= 1; dy++) {
                        check.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
                        if (level.getFluidState(check).is(FluidTags.WATER)) {
                            return 1.0F - (r - 1) / (float) WATER_SCAN_RADIUS;
                        }
                    }
                }
            }
        }
        return 0.0F;
    }

    /**
     * The template to place, the material weights to recolour it with and,
     * for rocks, the biome rock profile (humidity for moss).
     */
    private record Selection(
            TemplateChoice template,
            Map<String, Integer> materials,
            EcohavenRockMaterialProfiles.RockProfile rockProfile,
            EcohavenRockMaterialProfiles.StoneSet stoneSet
    ) {}

    private Selection chooseTemplate(RandomSource random, ResourceKey<Biome> biome) {
        if (templates.isEmpty()) return null;
        String biomeId = biome.identifier().toString();
        // Sorted: profile maps built with Map.of iterate in a per-JVM random
        // order, which would make the same seed generate differently.
        // Rocks: one stone set per rock (grey, red, white…) by biome weight;
        // its materials then drive template choice and the per-block mix.
        EcohavenGroundFeatureProfiles.MaterialKind kind = kind();
        EcohavenRockMaterialProfiles.RockProfile rockProfile = null;
        EcohavenRockMaterialProfiles.StoneSet stoneSet = null;
        Map<String, Integer> materialWeights;
        switch (kind) {
            case WOOD -> materialWeights = new TreeMap<>(EcohavenGroundFeatureProfiles.woodWeightsFor(biome));
            case STONE -> {
                rockProfile = EcohavenRockMaterialProfiles.profileFor(biome);
                stoneSet = EcohavenRockMaterialProfiles.chooseSet(rockProfile, random);
                if (stoneSet == null) return null; // profile names only missing sets
                materialWeights = new TreeMap<>(stoneSet.materials());
            }
            default -> materialWeights = new TreeMap<>();
        }

        // Wood objects only belong in biomes whose tree profile defines a
        // wood palette. This prevents generic oak templates leaking into
        // unrelated biomes that have no configured tree family.
        if (kind == EcohavenGroundFeatureProfiles.MaterialKind.WOOD && materialWeights.isEmpty()) return null;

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
        TemplateChoice chosen = resolved.get(resolved.size() - 1);
        for (TemplateChoice choice : resolved) {
            roll -= choice.weight();
            if (roll < 0) {
                chosen = choice;
                break;
            }
        }

        // A material-specific template keeps its own material. A generic one
        // takes the rolled wood (one per object) or, for stone, the whole
        // rolled stone set so every block can be a different stone of it.
        Map<String, Integer> materials;
        if (kind == EcohavenGroundFeatureProfiles.MaterialKind.NONE) {
            materials = Map.of();
        } else if (!chosen.material().isEmpty()) {
            materials = Map.of(chosen.material(), 1);
        } else if (kind == EcohavenGroundFeatureProfiles.MaterialKind.WOOD) {
            materials = material.isEmpty() ? Map.of() : Map.of(material, 1);
        } else {
            // Wet biomes give cobblestone (the stone that turns mossy) a bigger share.
            materials = stoneSet != null
                    ? EcohavenRockMaterialProfiles.materialsFor(stoneSet, rockProfile)
                    : materialWeights;
        }
        return new Selection(chosen, materials, rockProfile, stoneSet);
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
