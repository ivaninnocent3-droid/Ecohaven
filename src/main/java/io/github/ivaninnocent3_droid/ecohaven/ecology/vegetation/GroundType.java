package io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation;

import io.github.ivaninnocent3_droid.ecohaven.EcologyBlocks;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The ground a plant grows on. Species weigh each type with
 * {@link PlantNiche#groundAffinity(GroundType)}; some types also change the
 * measured moisture ({@link #moisture()}).
 */
public enum GroundType {
    GRASS(0.0F),
    /** Ecology's woodland floor (optional mod). */
    PATCHED_GRASS(0.0F),
    DIRT(0.0F),
    COARSE_DIRT(-0.10F),
    PODZOL(0.05F),
    MOSS(0.15F),
    MUD(0.30F);

    private final float moisture;

    GroundType(float moisture) {
        this.moisture = moisture;
    }

    /** Added to the spot's moisture: mud is wet, coarse dirt drains. */
    public float moisture() {
        return moisture;
    }

    /** The ground type of this block, or {@code null} if plants don't grow on it. */
    public static GroundType of(BlockState state) {
        if (state.is(Blocks.GRASS_BLOCK)) return GRASS;
        if (EcologyBlocks.isPatchedGrass(state)) return PATCHED_GRASS;
        if (state.is(Blocks.DIRT)) return DIRT;
        if (state.is(Blocks.COARSE_DIRT)) return COARSE_DIRT;
        if (state.is(Blocks.PODZOL)) return PODZOL;
        if (state.is(Blocks.MOSS_BLOCK)) return MOSS;
        if (state.is(Blocks.MUD)) return MUD;
        return null;
    }
}
