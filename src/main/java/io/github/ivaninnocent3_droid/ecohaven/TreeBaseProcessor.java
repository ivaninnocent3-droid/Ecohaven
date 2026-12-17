package io.github.ivaninnocent3_droid.ecohaven;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Makes wide-based tree templates sit flush on uneven ground.
 *
 * Every log in the template's bottom layer must stand on solid ground. A
 * log over a dip is extended straight down (as an upright log of the same
 * wood) by at most MAX_EXTENSION blocks, through air or replaceable plants.
 * If any base log would need more than that, or would hang over water,
 * leaves or another obstacle, the whole tree is not placed: placement then
 * effectively only succeeds where the ground suits the base.
 *
 * Runs in finalizeProcessing, after air/structure blocks were dropped, so
 * it sees the tree's real blocks at their world positions.
 */
public final class TreeBaseProcessor implements StructureProcessor {

    public static final TreeBaseProcessor INSTANCE = new TreeBaseProcessor();
    public static final MapCodec<TreeBaseProcessor> CODEC = MapCodec.unit(INSTANCE);

    /** Most blocks a base log may be extended down by. */
    public static final int MAX_EXTENSION = 2;

    private TreeBaseProcessor() {
    }

    /** Safe to call from both normal initialization and datagen initialization. */
    public static void register() {
        Identifier id = Ecohaven.id("tree_base");
        if (!BuiltInRegistries.STRUCTURE_PROCESSOR.containsKey(id)) {
            Registry.register(BuiltInRegistries.STRUCTURE_PROCESSOR, id, CODEC);
        }
    }

    @Override
    public MapCodec<TreeBaseProcessor> codec() {
        return CODEC;
    }

    @Override
    public List<StructureTemplate.StructureBlockInfo> finalizeProcessing(
            ServerLevelAccessor level,
            BlockPos position,
            BlockPos referencePos,
            List<StructureTemplate.StructureBlockInfo> originalBlockInfoList,
            List<StructureTemplate.StructureBlockInfo> processedBlockInfoList,
            StructurePlaceSettings settings
    ) {
        if (processedBlockInfoList.isEmpty()) return processedBlockInfoList;

        int baseY = Integer.MAX_VALUE;
        for (StructureTemplate.StructureBlockInfo info : processedBlockInfoList) {
            baseY = Math.min(baseY, info.pos().getY());
        }

        List<StructureTemplate.StructureBlockInfo> extensions = new ArrayList<>();
        for (StructureTemplate.StructureBlockInfo info : processedBlockInfoList) {
            if (info.pos().getY() != baseY || !info.state().is(BlockTags.LOGS)) continue;

            // Upright log of the same wood (states are rotated after this).
            BlockState extension = info.state().hasProperty(RotatedPillarBlock.AXIS)
                    ? info.state().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y)
                    : info.state();

            boolean grounded = false;
            for (int depth = 1; depth <= MAX_EXTENSION + 1; depth++) {
                BlockPos below = info.pos().below(depth);
                BlockState state = level.getBlockState(below);
                if (isGround(level, below, state)) {
                    grounded = true;
                    break;
                }
                if (depth > MAX_EXTENSION || !isPassable(state)) break;
                extensions.add(new StructureTemplate.StructureBlockInfo(below, extension, null));
            }
            if (!grounded) {
                return List.of(); // the ground doesn't suit this base: skip the tree
            }
        }

        if (extensions.isEmpty()) return processedBlockInfoList;
        List<StructureTemplate.StructureBlockInfo> result =
                new ArrayList<>(processedBlockInfoList.size() + extensions.size());
        result.addAll(processedBlockInfoList);
        result.addAll(extensions);
        return result;
    }

    private static boolean isGround(ServerLevelAccessor level, BlockPos pos, BlockState state) {
        return !state.is(BlockTags.LEAVES) && state.isFaceSturdy(level, pos, Direction.UP);
    }

    /** Air or a replaceable plant/snow layer; never water or lava. */
    private static boolean isPassable(BlockState state) {
        return (state.isAir() || state.canBeReplaced()) && state.getFluidState().isEmpty();
    }
}
