package io.github.ivaninnocent3_droid.ecohaven;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * Moss carpets on stone objects whose stone has no mossy variant (andesite,
 * granite, tuff…), so humid rocks look mossy whatever they're made of. Each
 * column's top block of the object gets a carpet with the given chance
 * (from humidity and nearby water, see
 * {@link EcohavenRockMaterialProfiles#mossCarpetChance}). Cobblestone, which
 * turns mossy itself, and walls are skipped; only air above is replaced, so
 * snow and plants stay. Pale garden gets pale moss.
 */
public final class RockMoss {
    private RockMoss() {}

    public static void carpet(WorldGenLevel level, RandomSource random, BoundingBox box,
            ResourceKey<Biome> biome, EcohavenRockMaterialProfiles.StoneSet set, float chance) {
        if (chance <= 0.0F) return;
        // The rock's own stones (any shape), so terrain inside the box is left alone.
        Set<String> stones = new HashSet<>();
        for (String material : set.materials().keySet()) {
            Block full = GroundMaterialProcessor.fullStoneBlock(material);
            if (full != null) stones.add(BuiltInRegistries.BLOCK.getKey(full).getPath());
        }
        BlockState carpet = (Biomes.PALE_GARDEN.equals(biome) ? Blocks.PALE_MOSS_CARPET : Blocks.MOSS_CARPET)
                .defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = box.minX(); x <= box.maxX(); x++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                // Top block of the object in this column.
                for (int y = box.maxY(); y >= box.minY(); y--) {
                    pos.set(x, y, z);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir()) continue;
                    if (isMossFree(state, stones) && random.nextFloat() < chance) {
                        pos.move(0, 1, 0);
                        if (level.isEmptyBlock(pos) && carpet.canSurvive(level, pos)) {
                            level.setBlock(pos, carpet, Block.UPDATE_CLIENTS);
                        }
                    }
                    break;
                }
            }
        }
    }

    /** Humidity from which ivy starts to grow on rocks. */
    private static final float IVY_FROM = 0.60F;
    /** Ivy chance per exposed rock side at humidity 1, away from water / right beside it. */
    private static final float IVY_DRY = 0.12F;
    private static final float IVY_WATER = 0.18F;
    /** Ivy hangs at most this many blocks below the block it starts on. */
    private static final int IVY_HANG = 2;

    /**
     * Ivy (vines) on the sides of rocks in wet biomes (humidity above 0.6:
     * dark forest, jungles, swamps), more near water. Each exposed side of
     * the rock's own full stones may get a vine, which sometimes hangs a
     * block or two further down the rock face. Only air is replaced.
     */
    public static void ivy(WorldGenLevel level, RandomSource random, BoundingBox box,
            EcohavenRockMaterialProfiles.StoneSet set, float humidity, float waterProximity) {
        float wet = Math.min(1.0F, (humidity - IVY_FROM) / (1.0F - IVY_FROM));
        if (wet <= 0.0F) return;
        float chance = wet * (IVY_DRY + IVY_WATER * waterProximity);
        Set<Block> stones = new HashSet<>();
        for (String material : set.materials().keySet()) {
            Block full = GroundMaterialProcessor.fullStoneBlock(material);
            if (full != null) stones.add(full);
        }
        BlockPos.MutableBlockPos side = new BlockPos.MutableBlockPos();
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(),
                box.maxX(), box.maxY(), box.maxZ())) {
            Block block = level.getBlockState(pos).getBlock();
            if (!stones.contains(block) && !BuiltInRegistries.BLOCK.getKey(block).getPath().endsWith("_ore")) continue;
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                side.setWithOffset(pos, direction);
                if (!level.isEmptyBlock(side) || random.nextFloat() >= chance) continue;
                // The vine sits in the air block and clings to the rock behind it.
                BlockState vine = Blocks.VINE.defaultBlockState()
                        .setValue(VineBlock.getPropertyForFace(direction.getOpposite()), true);
                if (!VineBlock.isAcceptableNeighbour(level, pos, direction.getOpposite())) continue;
                level.setBlock(side, vine, Block.UPDATE_CLIENTS);
                int hang = random.nextInt(IVY_HANG + 1);
                for (int i = 0; i < hang; i++) {
                    side.move(Direction.DOWN);
                    if (!level.isEmptyBlock(side)) break;
                    level.setBlock(side, vine, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    /** A stone object block that can't show moss by itself. */
    private static boolean isMossFree(BlockState state, Set<String> stones) {
        if (state.getBlock() instanceof WallBlock) return false;
        if (!state.getFluidState().isEmpty()) return false;
        if (GroundMaterialProcessor.takesMoss(state.getBlock())) return false;
        String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if (path.endsWith("_ore")) return true; // ore traces in the rock
        for (String stone : stones) {
            if (path.equals(stone) || path.equals(stone + "_slab") || path.equals(stone + "_stairs")) return true;
        }
        return false;
    }
}
