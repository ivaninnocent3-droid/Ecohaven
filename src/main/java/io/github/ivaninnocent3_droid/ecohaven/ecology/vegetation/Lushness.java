package io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

/**
 * Large-scale lushness: a smooth 0 … 1 field over the world. Lush and sparse
 * stretches are each roughly 300–500 blocks across (a 750-block base
 * wavelength plus a 300-block detail octave; checked by sampling: values
 * average 0.5, about 14% of the land sits at each clamped end). It stands in for what a single
 * spot can't show: soil quality, old fires, grazing, groundwater.
 *
 * <p>The same everywhere (no per-biome strength yet). Seeded from the world
 * seed, so a world always looks the same. It is a plain 2D field: in
 * finite (wrapping) worlds it doesn't wrap, which can leave a soft step at
 * the seam.
 *
 * <p>Used by vegetation (density, flower patches, which species) and
 * ground details (density of living details vs bare soil patches).
 */
public final class Lushness {

    /** Base wavelength in blocks. */
    private static final double WAVELENGTH = 750.0;
    /** A finer octave so the blobs aren't perfectly round. */
    private static final double DETAIL_WAVELENGTH = 300.0;
    private static final float DETAIL_AMPLITUDE = 0.4F;
    /**
     * 2D simplex mostly stays within ±0.7; at 1.0 both ends of 0 … 1 occur,
     * with some clamping at the extremes.
     */
    private static final float CONTRAST = 1.0F;
    private static final long SALT = 0x6C75736868657373L; // arbitrary, keeps this field apart from other seed-derived noise

    /** Vegetation attempts are scaled by 0.5 (sparse) … 1.4 (lush). */
    public static final float MIN_DENSITY = 0.5F;
    public static final float MAX_DENSITY = 1.4F;

    private record Field(long seed, SimplexNoise base, SimplexNoise detail) {}

    private static volatile Field cached;

    private Lushness() {
    }

    /** Lushness at a column, 0 (sparse) … 1 (lush), 0.5 on average. */
    public static float at(long seed, int x, int z) {
        Field field = field(seed);
        float n = field.base().get(x / WAVELENGTH, z / WAVELENGTH)
                + DETAIL_AMPLITUDE * field.detail().get(x / DETAIL_WAVELENGTH, z / DETAIL_WAVELENGTH);
        n /= 1.0F + DETAIL_AMPLITUDE;
        return Mth.clamp(0.5F + CONTRAST * n, 0.0F, 1.0F);
    }

    /**
     * Plant density factor: 0.5 at lushness 0, 1 at 0.5, 1.4 at 1, so an
     * average spot keeps the biome's configured density.
     */
    public static float density(float lushness) {
        return lushness < 0.5F
                ? MIN_DENSITY + (1.0F - MIN_DENSITY) * 2.0F * lushness
                : 1.0F + (MAX_DENSITY - 1.0F) * 2.0F * (lushness - 0.5F);
    }

    /**
     * Noise objects are immutable once built, so one instance is shared
     * between worldgen threads; it is rebuilt when the seed changes.
     */
    private static Field field(long seed) {
        Field current = cached;
        if (current == null || current.seed() != seed) {
            RandomSource random = RandomSource.create(seed ^ SALT);
            current = new Field(seed, new SimplexNoise(random), new SimplexNoise(random));
            cached = current;
        }
        return current;
    }
}
