package io.github.ivaninnocent3_droid.ecohaven.coast;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import io.github.ivaninnocent3_droid.ecohaven.Ecohaven;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementFilter;

/**
 * Thins trees towards exposed coasts (see {@link CoastalExposure}).
 *
 * Each tree spawn has two placements with the same count: the normal one
 * ({@code stunted = false}) keeps a spot with probability treeFactor, so no
 * trees in the scrub band and fewer through the transition band; the stunted
 * one ({@code stunted = true}, small templates only) keeps a spot with
 * probability (1 − treeFactor) × {@link #STUNTED_SHARE} outside the scrub
 * band. Together the transition band has small trees near the sea, normal
 * ones further in, and fewer of them overall. Away from exposed coasts the
 * stunted placement never fires.
 */
public record CoastalTreeFilter(boolean stunted) implements PlacementFilter {

    /** Small trees fill this share of the gap the normal trees leave. */
    private static final float STUNTED_SHARE = 0.45F;

    public static final MapCodec<CoastalTreeFilter> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.BOOL.optionalFieldOf("stunted", false).forGetter(CoastalTreeFilter::stunted)
    ).apply(i, CoastalTreeFilter::new));

    public static final CoastalTreeFilter NORMAL = new CoastalTreeFilter(false);
    public static final CoastalTreeFilter STUNTED = new CoastalTreeFilter(true);

    /** Safe to call from both normal initialization and datagen initialization. */
    public static void register() {
        Identifier id = Ecohaven.id("coastal_tree");
        if (!BuiltInRegistries.PLACEMENT_MODIFIER_TYPE.containsKey(id)) {
            Registry.register(BuiltInRegistries.PLACEMENT_MODIFIER_TYPE, id, CODEC);
        }
    }

    @Override
    public boolean shouldPlace(PlacementContext context, RandomSource random, BlockPos origin) {
        CoastalExposure.Shore shore = CoastalExposure.at(
                context.getLevel(), context.generator(), origin.getX(), origin.getZ());
        float factor = CoastalExposure.treeFactor(shore);
        if (!stunted) {
            return factor >= 1.0F || random.nextFloat() < factor;
        }
        if (factor <= 0.0F || factor >= 1.0F) return false;
        return random.nextFloat() < (1.0F - factor) * STUNTED_SHARE;
    }

    @Override
    public MapCodec<CoastalTreeFilter> codec() {
        return CODEC;
    }
}
