package io.github.ivaninnocent3_droid.ecohaven;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeafLitterBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.ShelfMushroomBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Worldgen "aging" of a freshly placed fallen log or stump: moss carpets or
 * fallen leaf litter on exposed log tops, shelf mushrooms on its sides,
 * mushrooms (and a little moss) on the ground beside it.
 *
 * How much depends on the conditions at the log:
 * <ul>
 *   <li>humidity: the biome's rock-profile humidity (desert 0, plains 0.4, dark forest 0.85, swamp 1),</li>
 *   <li>shade: leaves/logs above the log (canopy), sampled at five columns,</li>
 *   <li>water: proximity of water within 6 blocks (same scan as rock moss),</li>
 *   <li>cold: in snowy biomes moss is sparse and mushrooms rare,</li>
 *   <li>age: a random factor per log, so fresh and rotten logs mix.</li>
 * </ul>
 * Mushrooms also need shade (they'd be lit in the open), except in mushroom
 * fields. Pale garden logs get pale moss. Leaf litter only falls from a
 * deciduous canopy (not spruce, cherry, mangrove, azalea). Shelf mushrooms
 * follow vanilla's rules: on the long sides of a fallen log (any side of a
 * stump), never next to water or another shelf mushroom. Snow on logs is
 * left to vanilla's freeze pass, which runs after all decoration. Runs only on the log's own bounding
 * box (+1 block around), with all blocks written once; leaf litter, plants
 * and anything non-air are never replaced.
 */
final class FallenLogDecay {

    /** Box volume above which a template is not decorated (keeps it bounded). */
    private static final int MAX_BOX_VOLUME = 4096;
    private static final int SHADE_SCAN_HEIGHT = 16;

    /** Chance per exposed log top at full decay. */
    private static final float TOP_MOSS_CHANCE = 0.70F;
    /** Chance per free ground cell beside the log at full decay and shade. */
    private static final float GROUND_MUSHROOM_CHANCE = 0.22F;
    private static final float GROUND_MOSS_CHANCE = 0.10F;
    /** Below this shade there are no mushrooms (outside mushroom fields). */
    private static final float MIN_MUSHROOM_SHADE = 0.4F;
    /** Chance per exposed top under a fully deciduous canopy (if no moss). */
    private static final float TOP_LITTER_CHANCE = 0.55F;
    /** Chance per free log side at full decay (vanilla uses 0.25 per side). */
    private static final float SHELF_MUSHROOM_CHANCE = 0.30F;

    private FallenLogDecay() {
    }

    static void decorate(WorldGenLevel level, RandomSource random, Holder<Biome> biome,
            BoundingBox box, float humidity, float waterProximity, int seaLevel) {
        if (box.getXSpan() * box.getYSpan() * box.getZSpan() > MAX_BOX_VOLUME) return;

        BlockPos center = box.getCenter();
        boolean mushroomFields = biome.is(Biomes.MUSHROOM_FIELDS);
        boolean paleGarden = biome.is(Biomes.PALE_GARDEN);
        boolean cold = biome.value().coldEnoughToSnow(center, seaLevel);

        float[] canopy = canopy(level, box);
        float shade = canopy[0];
        float deciduous = canopy[1];
        float age = 0.25F + 0.75F * random.nextFloat();
        float decay = Mth.clamp(humidity * 0.55F + shade * 0.30F + waterProximity * 0.35F, 0.0F, 1.0F) * age;
        if (mushroomFields) decay = Math.max(decay, 0.6F * age);
        if (decay < 0.05F) return; // dry, open, fresh: leave it bare

        float mossChance = TOP_MOSS_CHANCE * decay * (cold ? 0.4F : 1.0F);
        float mushroomChance = GROUND_MUSHROOM_CHANCE * decay * (cold ? 0.25F : 1.0F);
        if (mushroomFields) {
            mushroomChance = Math.max(mushroomChance, 0.15F);
        } else {
            mushroomChance = shade < MIN_MUSHROOM_SHADE ? 0.0F : mushroomChance * shade;
        }
        float groundMossChance = GROUND_MOSS_CHANCE * decay * (cold ? 0.3F : 1.0F);
        float litterChance = TOP_LITTER_CHANCE * deciduous;
        float shelfChance = SHELF_MUSHROOM_CHANCE * decay * (0.4F + 0.6F * shade)
                * (cold ? 0.3F : 1.0F) * (mushroomFields ? 1.5F : 1.0F);

        BlockState moss = (paleGarden ? Blocks.PALE_MOSS_CARPET : Blocks.MOSS_CARPET).defaultBlockState();

        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos above = new BlockPos.MutableBlockPos();

        // 1. Moss, else leaf litter, on exposed log tops.
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                for (int y = box.maxY(); y >= box.minY(); y--) {
                    pos.set(x, y, z);
                    if (!level.getBlockState(pos).is(BlockTags.LOGS)) continue;
                    above.setWithOffset(pos, Direction.UP);
                    if (level.isEmptyBlock(above)) {
                        if (random.nextFloat() < mossChance) {
                            level.setBlock(above, moss, Block.UPDATE_CLIENTS);
                        } else if (random.nextFloat() < litterChance) {
                            BlockState litter = Blocks.LEAF_LITTER.defaultBlockState()
                                    .setValue(LeafLitterBlock.FACING, Direction.Plane.HORIZONTAL.getRandomDirection(random))
                                    .setValue(LeafLitterBlock.AMOUNT, 1 + random.nextInt(4));
                            if (litter.canSurvive(level, above)) {
                                level.setBlock(above, litter, Block.UPDATE_CLIENTS);
                            }
                        }
                    }
                    break; // only the topmost log in the column is exposed
                }
            }
        }

        // 1b. Shelf mushrooms on the sides of the logs.
        if (shelfChance > 0.0F) {
            for (BlockPos log : BlockPos.betweenClosed(
                    box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
                BlockState logState = level.getBlockState(log);
                if (!logState.is(BlockTags.LOGS)) continue;
                Direction.Axis axis = logState.hasProperty(RotatedPillarBlock.AXIS)
                        ? logState.getValue(RotatedPillarBlock.AXIS) : Direction.Axis.Y;
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (side.getAxis() == axis) continue; // not on the log's cut ends
                    if (random.nextFloat() >= shelfChance) continue;
                    BlockPos spot = log.relative(side);
                    if (canPlaceShelfMushroom(level, spot, log)) {
                        level.setBlock(spot, Blocks.SHELF_MUSHROOM.defaultBlockState()
                                .setValue(ShelfMushroomBlock.FACING, side)
                                .setValue(ShelfMushroomBlock.AGE, random.nextInt(2)), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }

        // 2. Mushrooms / moss on the ground right next to the log.
        if (mushroomChance <= 0.0F && groundMossChance <= 0.0F) return;
        for (int x = box.minX() - 1; x <= box.maxX() + 1; x++) {
            for (int z = box.minZ() - 1; z <= box.maxZ() + 1; z++) {
                if (!touchesLog(level, x, box.minY(), z, pos)) continue;
                BlockPos ground = groundCell(level, x, box.minY(), z, pos);
                if (ground == null) continue;

                float roll = random.nextFloat();
                if (roll < mushroomChance) {
                    Block mushroom = random.nextInt(3) == 0 ? Blocks.RED_MUSHROOM : Blocks.BROWN_MUSHROOM;
                    level.setBlock(ground, mushroom.defaultBlockState(), Block.UPDATE_CLIENTS);
                } else if (roll < mushroomChance + groundMossChance) {
                    level.setBlock(ground, moss, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    /** Vanilla's rules: free spot, no water at/around it, no shelf mushroom beside it or the log. */
    private static boolean canPlaceShelfMushroom(WorldGenLevel level, BlockPos spot, BlockPos log) {
        if (!level.isEmptyBlock(spot)) return false;
        for (Direction direction : Direction.values()) {
            if (!level.getFluidState(spot.relative(direction)).isEmpty()) return false;
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (level.getBlockState(spot.relative(direction)).is(Blocks.SHELF_MUSHROOM)
                    || level.getBlockState(log.relative(direction)).is(Blocks.SHELF_MUSHROOM)) {
                return false;
            }
        }
        return true;
    }

    /** Whether (x, y, z) or the block above it is horizontally next to a log. */
    private static boolean touchesLog(WorldGenLevel level, int x, int y, int z, BlockPos.MutableBlockPos pos) {
        for (int dy = 0; dy <= 1; dy++) {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                pos.set(x + direction.getStepX(), y + dy, z + direction.getStepZ());
                if (level.getBlockState(pos).is(BlockTags.LOGS)) return true;
            }
        }
        return false;
    }

    /**
     * A free cell at y (or one up/down, for uneven ground) with natural soil
     * below, or null. Free means air: litter, plants, snow and water are kept.
     */
    private static BlockPos groundCell(WorldGenLevel level, int x, int y, int z, BlockPos.MutableBlockPos pos) {
        for (int dy : new int[] {0, -1, 1}) {
            pos.set(x, y + dy, z);
            if (!level.isEmptyBlock(pos)) continue;
            BlockPos below = pos.below();
            BlockState ground = level.getBlockState(below);
            if (isSoil(ground) && ground.isFaceSturdy(level, below, Direction.UP)) {
                return pos.immutable();
            }
        }
        return null;
    }

    private static boolean isSoil(BlockState state) {
        // dirt, grass, podzol, mycelium, moss, mud, patched grass… (#dirt lost grass in 26.3)
        return state.is(BlockTags.SUBSTRATE_OVERWORLD);
    }

    /**
     * {shade, deciduous}: the fraction of five columns over the log (corners
     * + centre) under any cover, and under deciduous leaves (litter source).
     */
    private static float[] canopy(WorldGenLevel level, BoundingBox box) {
        int[][] columns = {
                {box.minX(), box.minZ()}, {box.maxX(), box.minZ()},
                {box.minX(), box.maxZ()}, {box.maxX(), box.maxZ()},
                {(box.minX() + box.maxX()) / 2, (box.minZ() + box.maxZ()) / 2}
        };
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int covered = 0;
        int deciduous = 0;
        for (int[] column : columns) {
            for (int dy = 1; dy <= SHADE_SCAN_HEIGHT; dy++) {
                pos.set(column[0], box.maxY() + dy, column[1]);
                BlockState state = level.getBlockState(pos);
                if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)
                        || state.canOcclude()) {
                    covered++;
                    if (isDeciduous(state)) deciduous++;
                    break;
                }
            }
        }
        return new float[] {covered / (float) columns.length, deciduous / (float) columns.length};
    }

    private static boolean isDeciduous(BlockState state) {
        return state.is(BlockTags.LEAVES)
                && !state.is(Blocks.SPRUCE_LEAVES)
                && !state.is(Blocks.CHERRY_LEAVES)
                && !state.is(Blocks.MANGROVE_LEAVES)
                && !state.is(Blocks.AZALEA_LEAVES)
                && !state.is(Blocks.FLOWERING_AZALEA_LEAVES);
    }
}
