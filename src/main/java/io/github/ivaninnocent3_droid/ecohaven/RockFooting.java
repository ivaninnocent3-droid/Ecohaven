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
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Seats placed stone objects (rocks, boulders, cairns, ruined walls) on uneven
 * ground. A template's bottom layer sits at the origin's height, so on a slope
 * its downhill side hangs over air. Under each column's lowest block, this
 * fills down to solid ground with that stone's full block (a slab, stair or
 * wall becomes its base block, so a granite slab gets granite under it), at
 * most {@link #MAX_FILL} blocks: the rock reads as one that sits in the ground.
 */
final class RockFooting {

    static final int MAX_FILL = 4;

    private static final String[] SHAPE_SUFFIXES = {"_slab", "_stairs", "_wall", "_button", "_pressure_plate"};
    private static final Map<Block, Block> FULL = new ConcurrentHashMap<>();

    private RockFooting() {}

    static void seat(WorldGenLevel level, BoundingBox box) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                // The column's lowest real block in the box (plants don't count).
                int bottom = Integer.MIN_VALUE;
                BlockState rock = null;
                for (int y = box.minY(); y <= box.maxY(); y++) {
                    BlockState state = level.getBlockState(pos.set(x, y, z));
                    if (!isFillable(state)) {
                        bottom = y;
                        rock = state;
                        break;
                    }
                }
                if (rock == null || !isStone(rock)) continue;
                BlockState fill = full(rock).defaultBlockState();
                for (int y = bottom - 1; y >= bottom - MAX_FILL; y--) {
                    BlockState below = level.getBlockState(pos.set(x, y, z));
                    if (!isFillable(below)) break;
                    level.setBlock(pos, fill, 2);
                }
            }
        }
    }

    /** Air, plants, snow layers and water: what a footing may replace. */
    private static boolean isFillable(BlockState state) {
        if (state.isAir()) return true;
        if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)) return false;
        return state.canBeReplaced() || (state.is(Blocks.WATER));
    }

    /** Blocks a footing extends: stone, not ground, wood or plants. */
    private static boolean isStone(BlockState state) {
        return !state.is(BlockTags.SUBSTRATE_OVERWORLD) && !state.is(BlockTags.SAND)
                && !state.is(BlockTags.LOGS) && !state.is(BlockTags.LEAVES) && !state.is(BlockTags.PLANKS)
                && !state.is(BlockTags.WOODEN_SLABS) && !state.is(BlockTags.WOODEN_STAIRS)
                && !state.is(BlockTags.WOODEN_FENCES) && state.getFluidState().isEmpty();
    }

    /** The full block of a stone shape: granite_slab → granite, stone_brick_wall → stone_bricks. */
    private static Block full(BlockState state) {
        return FULL.computeIfAbsent(state.getBlock(), block -> {
            Identifier id = BuiltInRegistries.BLOCK.getKey(block);
            String path = id.getPath();
            for (String suffix : SHAPE_SUFFIXES) {
                if (!path.endsWith(suffix)) continue;
                String base = path.substring(0, path.length() - suffix.length());
                for (String candidate : new String[] {base, base + "s", base + "_block"}) {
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
