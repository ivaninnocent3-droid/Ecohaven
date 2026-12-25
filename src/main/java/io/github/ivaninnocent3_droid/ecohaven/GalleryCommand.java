package io.github.ivaninnocent3_droid.ecohaven;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation.Lushness;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StructureBlock;
import net.minecraft.world.level.block.entity.StructureBlockEntity;
import net.minecraft.world.level.block.state.properties.StructureMode;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

/**
 * Development-only {@code /ecohaven lushness} (prints the large-scale
 * lushness at the player) and {@code /ecohaven gallery}: lays out every Ecohaven
 * structure template in a grid at the player's feet, each with a structure
 * block in SAVE mode already set to its name, position and size, so a design
 * can be edited in place and re-saved with one click.
 *
 * <ul>
 *   <li>One row per folder (trees, each ground-object category, each biome
 *       subfolder), going +X; rows go +Z.</li>
 *   <li>Templates are placed raw (no rotation, recolouring or processors),
 *       i.e. exactly as designed: oak stays oak, cobblestone stays cobblestone.</li>
 *   <li>Each ground-object category row ends with an empty "new design" slot:
 *       a structure block pre-named with the next free variant (5x5x5).</li>
 *   <li>Each structure block sits one block before the template's corner
 *       (offset 1,0,1).</li>
 * </ul>
 *
 * Structure blocks save into the world, not the project:
 * {@code run/saves/<world>/generated/ecohaven/structure/...}. Copy them back
 * with {@code gradlew syncStructures -Pworld=<world name>}.
 * Use a creative superflat world; the grid clears its own boxes.
 */
public final class GalleryCommand {

    private static final int GAP = 3;
    private static final Vec3i NEW_SLOT_SIZE = new Vec3i(5, 5, 5);
    private static final Pattern VARIANT = Pattern.compile("^(.*)_(\\d+)$");

    private GalleryCommand() {
    }

    public static void register() {
        if (!FabricLoader.getInstance().isDevelopmentEnvironment()) return;
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(Commands.literal("ecohaven")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("gallery")
                                .executes(context -> build(context.getSource())))
                        .then(Commands.literal("lushness")
                                .executes(context -> lushness(context.getSource())))));
    }

    /** Dev-only {@code /ecohaven lushness}: the large-scale lushness here. */
    private static int lushness(CommandSourceStack source) {
        BlockPos pos = BlockPos.containing(source.getPosition());
        float value = Lushness.at(source.getLevel().getSeed(), pos.getX(), pos.getZ());
        String label = value < 0.25F ? "sparse" : value < 0.45F ? "fairly sparse"
                : value <= 0.55F ? "average" : value <= 0.75F ? "fairly lush" : "lush";
        source.sendSuccess(() -> Component.literal(String.format(
                "Lushness at %d, %d: %.2f (%s); plant density x%.2f",
                pos.getX(), pos.getZ(), value, label, Lushness.density(value))), false);
        return 1;
    }

    private static int build(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        StructureTemplateManager manager = level.getServer().getStructureTemplateManager();
        BlockPos origin = BlockPos.containing(source.getPosition());

        // Folder -> template ids, both sorted.
        Map<String, List<Identifier>> rows = new TreeMap<>();
        manager.listTemplates()
                .filter(id -> id.getNamespace().equals(Ecohaven.MOD_ID))
                .sorted()
                .forEach(id -> {
                    String path = id.getPath();
                    int slash = path.lastIndexOf('/');
                    rows.computeIfAbsent(slash < 0 ? "" : path.substring(0, slash), k -> new ArrayList<>()).add(id);
                });
        // Trees get their own grid (see placeTrees), not a single row.
        List<Identifier> trees = rows.remove("trees");
        // Empty categories still get a row with a new-design slot.
        for (String category : EcohavenGroundFeatureProfiles.categoryIds()) {
            rows.computeIfAbsent("ground_features/" + category, k -> new ArrayList<>());
        }

        int[] treeCounts = placeTrees(level, manager, origin, trees == null ? List.of() : trees);
        int z = origin.getZ() + treeCounts[2] + GAP * 3;
        int placed = treeCounts[0];
        for (Map.Entry<String, List<Identifier>> row : rows.entrySet()) {
            int x = origin.getX();
            int rowDepth = 1;
            for (Identifier id : row.getValue()) {
                StructureTemplate template = manager.get(id).orElse(null);
                if (template == null) continue;
                Vec3i size = template.getSize();
                BlockPos corner = new BlockPos(x, origin.getY(), z);
                clear(level, corner, size);
                template.placeInWorld(level, corner, corner, new StructurePlaceSettings(),
                        level.getRandom(), Block.UPDATE_CLIENTS);
                placeStructureBlock(level, corner, id, size);
                placed++;
                x += size.getX() + GAP;
                rowDepth = Math.max(rowDepth, size.getZ());
            }

            Identifier slot = newDesignSlot(row.getKey(), row.getValue());
            if (slot != null) {
                BlockPos corner = new BlockPos(x, origin.getY(), z);
                clear(level, corner, NEW_SLOT_SIZE);
                placeStructureBlock(level, corner, slot, NEW_SLOT_SIZE);
                rowDepth = Math.max(rowDepth, NEW_SLOT_SIZE.getZ());
            }
            z += rowDepth + GAP;
        }

        int count = placed;
        int placeholders = treeCounts[1];
        source.sendSuccess(() -> Component.literal("Placed " + count + " Ecohaven templates: trees in a grid "
                + "(families side by side going +X, sizes small to mega going +Z, " + placeholders
                + " empty slots for missing designs), then " + rows.size() + " rows of ground objects. "
                + "Edit, then press SAVE on the structure block; copy back with "
                + "'gradlew syncStructures -Pworld=<world name>', then runDatagen for new names."), true);
        return count;
    }

    // ------------------------------------------------------------------ trees

    /** Every family that gets a column, in this order; families found in the templates are added after. */
    private static final List<String> TREE_FAMILIES = List.of(
            "oak", "birch", "spruce", "poplar", "dark_oak", "pale_oak", "cherry", "jungle", "acacia", "mangrove");
    /** At least this many designs per family in the large, giant and mega buckets. */
    private static final int BIG_TARGET = 4;
    private static final int FAMILY_GAP = 6;
    private static final Pattern TREE_NAME = Pattern.compile("^(.+?)(?:_(small|large|giant|mega))?_(\\d+)$");

    /**
     * Trees as a grid: one column per family going +X, one row per size
     * bucket (small, normal, large, giant, mega) going +Z. Each family gets as
     * many small and normal designs as oak has, and {@link #BIG_TARGET} in each
     * bigger bucket; missing ones are empty slots sized for that
     * family and bucket (see GalleryPlaceholderTrees), named with the lowest
     * free variant numbers. Returns {templates placed, placeholders, depth}.
     */
    private static int[] placeTrees(ServerLevel level, StructureTemplateManager manager, BlockPos origin,
            List<Identifier> trees) {
        // family -> size -> variant -> id
        Map<String, Map<TreeSize, TreeMap<Integer, Identifier>>> byFamily = new java.util.LinkedHashMap<>();
        for (String family : TREE_FAMILIES) byFamily.put(family, new java.util.EnumMap<>(TreeSize.class));
        for (Identifier id : trees) {
            Matcher m = TREE_NAME.matcher(id.getPath().substring("trees/".length()));
            if (!m.matches()) continue;
            TreeSize size = TreeSize.fromToken(m.group(2));
            byFamily.computeIfAbsent(m.group(1), k -> new java.util.EnumMap<>(TreeSize.class))
                    .computeIfAbsent(size, k -> new TreeMap<>())
                    .put(Integer.parseInt(m.group(3)), id);
        }
        Map<TreeSize, TreeMap<Integer, Identifier>> oak = byFamily.get("oak");
        java.util.function.ToIntFunction<TreeSize> target = size -> {
            int oakCount = oak.getOrDefault(size, new TreeMap<>()).size();
            return size == TreeSize.SMALL || size == TreeSize.NORMAL
                    ? Math.max(1, oakCount) : Math.max(BIG_TARGET, oakCount);
        };

        int x = origin.getX();
        int placed = 0, placeholders = 0, depth = 0;
        for (Map.Entry<String, Map<TreeSize, TreeMap<Integer, Identifier>>> entry : byFamily.entrySet()) {
            String family = entry.getKey();
            int z = origin.getZ();
            int columnWidth = 1;
            for (TreeSize size : TreeSize.values()) {
                TreeMap<Integer, Identifier> existing = entry.getValue().getOrDefault(size, new TreeMap<>());
                // Existing designs plus the lowest free variant numbers up to the target.
                TreeMap<Integer, Identifier> slots = new TreeMap<>(existing);
                java.util.Set<Integer> stand = new java.util.HashSet<>();
                for (int variant = 1; slots.size() < target.applyAsInt(size) && variant < 100; variant++) {
                    if (slots.containsKey(variant)) continue;
                    String token = size.filenameToken().isEmpty() ? "" : "_" + size.filenameToken();
                    slots.put(variant, Identifier.fromNamespaceAndPath(Ecohaven.MOD_ID,
                            "trees/" + family + token + "_" + String.format("%02d", variant)));
                    stand.add(variant);
                }
                int rowX = x, rowDepth = 1;
                for (Map.Entry<Integer, Identifier> slot : slots.entrySet()) {
                    BlockPos corner = new BlockPos(rowX, origin.getY(), z);
                    Vec3i dims;
                    if (stand.contains(slot.getKey())) {
                        dims = GalleryPlaceholderTrees.size(family, size);
                        clear(level, corner, dims); // left empty to build in
                        placeholders++;
                    } else {
                        StructureTemplate template = manager.get(slot.getValue()).orElse(null);
                        if (template == null) continue;
                        dims = template.getSize();
                        clear(level, corner, dims);
                        template.placeInWorld(level, corner, corner, new StructurePlaceSettings(),
                                level.getRandom(), Block.UPDATE_CLIENTS);
                        placed++;
                    }
                    placeStructureBlock(level, corner, slot.getValue(), dims);
                    rowX += dims.getX() + GAP;
                    rowDepth = Math.max(rowDepth, dims.getZ());
                }
                columnWidth = Math.max(columnWidth, rowX - x);
                z += rowDepth + GAP;
            }
            depth = Math.max(depth, z - origin.getZ());
            x += columnWidth + FAMILY_GAP;
        }
        return new int[] {placed, placeholders, depth};
    }

    /**
     * Next free name in a ground-object category folder (not biome
     * subfolders, not trees, where the size token makes names ambiguous):
     * the first template's family with the next variant, or for an empty
     * category its singular ("termite_mounds" -> "termite_mound_01").
     */
    private static Identifier newDesignSlot(String folder, List<Identifier> templates) {
        if (!folder.startsWith("ground_features/") || folder.indexOf('/', "ground_features/".length()) >= 0) {
            return null;
        }
        String category = folder.substring("ground_features/".length());
        String family = category.endsWith("s") ? category.substring(0, category.length() - 1) : category;
        int next = 1;
        for (Identifier id : templates) {
            Matcher matcher = VARIANT.matcher(id.getPath().substring(folder.length() + 1));
            if (!matcher.matches()) continue;
            if (templates.getFirst() == id) family = matcher.group(1);
            if (matcher.group(1).equals(family)) {
                int variant = Integer.parseInt(matcher.group(2));
                if (variant < 100) next = Math.max(next, variant + 1);
            }
        }
        return Identifier.fromNamespaceAndPath(Ecohaven.MOD_ID,
                folder + "/" + family + "_" + String.format("%02d", next));
    }

    /** Clears the template box plus the structure block's spot before it. */
    private static void clear(ServerLevel level, BlockPos corner, Vec3i size) {
        for (BlockPos pos : BlockPos.betweenClosed(corner.offset(-1, 0, -1),
                corner.offset(size.getX() - 1, size.getY() - 1, size.getZ() - 1))) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static void placeStructureBlock(ServerLevel level, BlockPos corner, Identifier name, Vec3i size) {
        BlockPos blockPos = corner.offset(-1, 0, -1);
        level.setBlock(blockPos, Blocks.STRUCTURE_BLOCK.defaultBlockState()
                .setValue(StructureBlock.MODE, StructureMode.SAVE), Block.UPDATE_CLIENTS);
        if (level.getBlockEntity(blockPos) instanceof StructureBlockEntity structureBlock) {
            structureBlock.setMode(StructureMode.SAVE);
            structureBlock.setStructureName(name);
            structureBlock.setStructurePos(new BlockPos(1, 0, 1));
            structureBlock.setStructureSize(size);
            structureBlock.setIgnoreEntities(true);
            structureBlock.setShowBoundingBox(true);
            structureBlock.setChanged();
            level.sendBlockUpdated(blockPos, structureBlock.getBlockState(), structureBlock.getBlockState(),
                    Block.UPDATE_CLIENTS);
        }
    }
}
