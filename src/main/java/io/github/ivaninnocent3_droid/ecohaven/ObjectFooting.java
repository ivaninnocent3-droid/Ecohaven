package io.github.ivaninnocent3_droid.ecohaven;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Ground objects on uneven ground. A template's bottom layer sits at the
 * origin's height, so on a slope its downhill side would hang over air.
 * <ul>
 *   <li>{@link #seat}: under each column's lowest block, fills down to solid
 *   ground, at most {@link #MAX_FILL} blocks, with a block that suits it:
 *   a stone shape's full block (granite slab → granite), a log continued
 *   down, a wooden slab/stairs/fence's planks, any other full block itself,
 *   else the ground's own soil. The object then sits in the ground.</li>
 *   <li>{@link #isLevel}: whether the whole footprint is on solid ground at
 *   the origin's height, for categories placed only on level ground
 *   ({@link EcohavenGroundFeatureProfiles#flatOnly}).</li>
 * </ul>
 */
final class ObjectFooting {

    static final int MAX_FILL = 4;

    private static final String[] SHAPE_SUFFIXES = {
            "_slab", "_stairs", "_wall", "_button", "_pressure_plate", "_fence_gate", "_fence"};
    private static final Map<Block, Block> FULL = new ConcurrentHashMap<>();

    private ObjectFooting() {}

    static void seat(WorldGenLevel level, BoundingBox box) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                // The column's lowest real block in the box (plants don't count).
                int bottom = Integer.MIN_VALUE;
                BlockState block = null;
                for (int y = box.minY(); y <= box.maxY(); y++) {
                    BlockState state = level.getBlockState(pos.set(x, y, z));
                    if (!isFillable(state)) {
                        bottom = y;
                        block = state;
                        break;
                    }
                }
                if (block == null || block.is(BlockTags.LEAVES) || !block.getFluidState().isEmpty()) continue;
                // How deep the gap goes, and the ground at its bottom.
                int depth = 0;
                BlockState ground = null;
                for (int y = bottom - 1; y >= bottom - MAX_FILL - 1; y--) {
                    BlockState below = level.getBlockState(pos.set(x, y, z));
                    if (!isFillable(below)) {
                        ground = below;
                        break;
                    }
                    depth++;
                }
                if (depth == 0) continue;
                depth = Math.min(depth, MAX_FILL);
                pos.set(x, bottom, z);
                BlockState fill = fillFor(level, pos, block, ground);
                for (int y = bottom - 1; y >= bottom - depth; y--) {
                    level.setBlock(pos.set(x, y, z), fill, 2);
                }
            }
        }
    }

    /**
     * Whether every column of the box has solid ground right under its
     * bottom layer and room in that layer (no dip to float over, no rise to
     * be buried in).
     */
    static boolean isLevel(WorldGenLevel level, BoundingBox box) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                BlockState below = level.getBlockState(pos.set(x, box.minY() - 1, z));
                if (isFillable(below) || below.is(BlockTags.LEAVES) || below.is(BlockTags.LOGS)
                        || !below.isFaceSturdy(level, pos, net.minecraft.core.Direction.UP)) {
                    return false;
                }
                if (!isFillable(level.getBlockState(pos.set(x, box.minY(), z)))) return false;
            }
        }
        return true;
    }

    /** Air, plants, snow layers and water: what a footing may replace. */
    private static boolean isFillable(BlockState state) {
        if (state.isAir()) return true;
        if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)) return false;
        return state.canBeReplaced() || state.is(Blocks.WATER);
    }

    /** What goes under {@code block} (at {@code pos}) down to {@code ground} (null: none found). */
    private static BlockState fillFor(WorldGenLevel level, BlockPos pos, BlockState block, BlockState ground) {
        if (block.is(BlockTags.LOGS)) {
            return block.hasProperty(BlockStateProperties.AXIS)
                    ? block.getBlock().defaultBlockState() : block;
        }
        Block full = full(block);
        if (full != block.getBlock()) return full.defaultBlockState();
        if (!block.hasBlockEntity() && block.isCollisionShapeFullBlock(level, pos)) return block;
        return soil(ground);
    }

    /** The ground's soil, for under objects with no full block of their own (grass → dirt). */
    private static BlockState soil(BlockState ground) {
        if (ground == null) return Blocks.DIRT.defaultBlockState();
        if (ground.is(BlockTags.SUBSTRATE_OVERWORLD) && !ground.is(Blocks.MUD)
                && !ground.is(Blocks.MOSS_BLOCK) && !ground.is(Blocks.PALE_MOSS_BLOCK)) {
            return ground.is(Blocks.COARSE_DIRT) || ground.is(Blocks.ROOTED_DIRT)
                    ? ground.getBlock().defaultBlockState() : Blocks.DIRT.defaultBlockState();
        }
        return ground.getBlock().defaultBlockState();
    }

    /**
     * The full block of a shape: granite_slab → granite, stone_brick_wall →
     * stone_bricks, oak_fence → oak_planks. Unshaped blocks map to themselves.
     */
    private static Block full(BlockState state) {
        return FULL.computeIfAbsent(state.getBlock(), block -> {
            Identifier id = BuiltInRegistries.BLOCK.getKey(block);
            String path = id.getPath();
            for (String suffix : SHAPE_SUFFIXES) {
                if (!path.endsWith(suffix)) continue;
                String base = path.substring(0, path.length() - suffix.length());
                for (String candidate : new String[] {base, base + "s", base + "_block", base + "_planks"}) {
                    var found = BuiltInRegistries.BLOCK.getOptional(
                            Identifier.fromNamespaceAndPath(id.getNamespace(), candidate));
                    if (found.isPresent() && found.get() != Blocks.AIR) return found.get();
                }
                return Blocks.COBBLESTONE;
            }
            return block;
        });
    }
}
