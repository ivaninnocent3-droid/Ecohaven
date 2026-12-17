package io.github.ivaninnocent3_droid.ecohaven;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Blocks registered by the Ecology mod, looked up by id so Ecohaven does not
 * need compile-time access to Ecology's classes.
 */
public final class EcologyBlocks {

    public static final Identifier PATCHED_GRASS_ID =
            Identifier.fromNamespaceAndPath("ecology", "patched_grass");

    private static volatile Block patchedGrass;

    private EcologyBlocks() {}

    /**
     * Ecology's patched grass block, or {@code null} if Ecology has not
     * registered it. The lookup is cached after the first success.
     */
    public static Block patchedGrass() {
        Block block = patchedGrass;
        if (block == null) {
            Block found = BuiltInRegistries.BLOCK.getValue(PATCHED_GRASS_ID);
            if (found != Blocks.AIR) {
                patchedGrass = found;
                block = found;
            }
        }
        return block;
    }

    public static boolean isPatchedGrass(BlockState state) {
        Block block = patchedGrass();
        return block != null && state.is(block);
    }
}
