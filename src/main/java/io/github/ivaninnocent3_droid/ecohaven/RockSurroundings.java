package io.github.ivaninnocent3_droid.ecohaven;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Ground around a freshly placed rock:
 * <ul>
 *   <li>boulders / large rocks: a ragged ring of gravel and coarse dirt
 *       (more gravel near water), thinning out with distance;</li>
 *   <li>small rocks: one to three pebbles (floor buttons) close by.</li>
 * </ul>
 * Only plain soil (grass, dirt, patched grass, podzol, coarse dirt) with
 * air above is changed, so plants, litter, snow, sand and stone are left
 * alone. Sandy stone sets get no gravel or pebbles (they sit on sand).
 */
final class RockSurroundings {

    private RockSurroundings() {
    }

    static void scatterAround(WorldGenLevel level, RandomSource random, BoundingBox box,
            int ring, EcohavenRockMaterialProfiles.StoneSet set, float waterProximity) {
        if (isSandy(set)) return;
        float gravelShare = 0.45F + 0.45F * waterProximity;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int x = box.minX() - ring; x <= box.maxX() + ring; x++) {
            for (int z = box.minZ() - ring; z <= box.maxZ() + ring; z++) {
                int distance = Math.max(
                        Math.max(box.minX() - x, x - box.maxX()),
                        Math.max(box.minZ() - z, z - box.maxZ()));
                if (distance < 1) continue; // under the rock itself
                float chance = distance == 1 ? 0.45F : 0.18F;
                if (random.nextFloat() >= chance) continue;

                BlockPos ground = soilSurface(level, x, box.minY(), z, pos);
                if (ground == null) continue;
                Block block = random.nextFloat() < gravelShare ? Blocks.GRAVEL : Blocks.COARSE_DIRT;
                level.setBlock(ground, block.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    static void pebbles(WorldGenLevel level, RandomSource random, BoundingBox box,
            EcohavenRockMaterialProfiles.StoneSet set) {
        if (isSandy(set)) return;
        Block button = set.id().equals("dark") ? Blocks.POLISHED_BLACKSTONE_BUTTON : Blocks.STONE_BUTTON;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int count = random.nextInt(4); // 0-3
        for (int i = 0; i < count; i++) {
            int x = box.minX() - 2 + random.nextInt(box.getXSpan() + 4);
            int z = box.minZ() - 2 + random.nextInt(box.getZSpan() + 4);
            if (x >= box.minX() && x <= box.maxX() && z >= box.minZ() && z <= box.maxZ()) continue;
            BlockPos ground = soilSurface(level, x, box.minY(), z, pos);
            if (ground == null) continue;
            BlockPos above = ground.above();
            BlockState pebble = button.defaultBlockState()
                    .setValue(ButtonBlock.FACE, AttachFace.FLOOR)
                    .setValue(ButtonBlock.FACING, Direction.Plane.HORIZONTAL.getRandomDirection(random));
            if (pebble.canSurvive(level, above)) {
                level.setBlock(above, pebble, Block.UPDATE_CLIENTS);
            }
        }
    }

    private static boolean isSandy(EcohavenRockMaterialProfiles.StoneSet set) {
        return set.id().contains("sandy");
    }

    /** The soil block at y-1 (or one up/down for uneven ground) with air above, or null. */
    private static BlockPos soilSurface(WorldGenLevel level, int x, int y, int z, BlockPos.MutableBlockPos pos) {
        for (int dy : new int[] {-1, -2, 0}) {
            pos.set(x, y + dy, z);
            BlockState state = level.getBlockState(pos);
            if (!isPlainSoil(state)) continue;
            if (level.isEmptyBlock(pos.above())) return pos.immutable();
        }
        return null;
    }

    private static boolean isPlainSoil(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT) || state.is(Blocks.COARSE_DIRT)
                || state.is(Blocks.PODZOL) || EcologyBlocks.isPatchedGrass(state);
    }
}
