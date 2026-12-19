package io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation;

import java.util.List;

import net.minecraft.util.RandomSource;

/**
 * How well a species fits a spot. Every factor multiplies:
 * <ul>
 *   <li>shade, moisture, exposure: 1 - |spot - preference| (hard: a
 *       complete mismatch is 0);</li>
 *   <li>role: ground cover prefers light, understory shade;</li>
 *   <li>slope and altitude: 1 up to the species' tolerance, then fading
 *       to 0 halfway from the tolerance to 1;</li>
 *   <li>warmth: soft (0.4 … 1), since biome profiles already choose the
 *       species list;</li>
 *   <li>forest edge and shelter: 1 + affinity × value (boost or penalty,
 *       never below 0.1);</li>
 *   <li>ground type: the species' factor for it;</li>
 *   <li>lushness: 1 + affinity × (2 × lushness - 1), never below 0.1, so
 *       flowers and tall plants gain in lush areas and short grass gains in
 *       sparse ones (1 at average lushness).</li>
 * </ul>
 * The result is usually 0 … 1 but boosts can lift it above 1.
 */
public final class PlantSuitability {

    private PlantSuitability() {
    }

    public static float of(PlantSpecies plant, VegetationEnvironment spot) {
        PlantNiche niche = plant.niche();
        float suitability = match(spot.shade(), plant.shadeTolerance())
                * match(spot.moisture(), plant.moisturePreference())
                * match(spot.exposure(), plant.exposurePreference())
                * role(plant.role(), spot.shade());
        if (suitability <= 0.0F) {
            return 0.0F;
        }
        suitability *= tolerance(spot.slope(), niche.slopeTolerance())
                * tolerance(spot.altitude(), niche.altitudeTolerance())
                * (0.4F + 0.6F * Math.max(0.0F, 1.0F - 1.5F * Math.abs(spot.warmth() - niche.warmthPreference())))
                * Math.max(0.1F, 1.0F + niche.edgeAffinity() * spot.edge())
                * Math.max(0.1F, 1.0F + niche.shelterAffinity() * spot.shelter())
                * niche.groundAffinity(spot.ground())
                * Math.max(0.1F, 1.0F + niche.lushAffinity() * (2.0F * spot.lushness() - 1.0F));
        return Math.max(0.0F, suitability);
    }

    /** Base weight × suitability. */
    public static float weight(PlantSpecies plant, VegetationEnvironment spot) {
        return plant.weight() * of(plant, spot);
    }

    /** A species drawn by {@link #weight}, or {@code null} if none fits. */
    public static PlantSpecies select(List<PlantSpecies> species, VegetationEnvironment spot, RandomSource random) {
        float[] weights = new float[species.size()];
        float total = 0.0F;
        for (int i = 0; i < weights.length; i++) {
            weights[i] = weight(species.get(i), spot);
            total += weights[i];
        }
        if (total <= 0.0F) {
            return null;
        }
        float roll = random.nextFloat() * total;
        for (int i = 0; i < weights.length; i++) {
            if (weights[i] <= 0.0F) continue;
            roll -= weights[i];
            if (roll < 0.0F) {
                return species.get(i);
            }
        }
        // Rounding: the last species with any weight.
        for (int i = weights.length - 1; i >= 0; i--) {
            if (weights[i] > 0.0F) return species.get(i);
        }
        return null;
    }

    /**
     * Share of attempts skipped outright: steep and high ground carries
     * fewer plants whatever the species.
     */
    public static float sparseness(VegetationEnvironment spot) {
        return Math.min(0.8F, 0.5F * spot.slope() + 0.4F * spot.altitude());
    }

    private static float match(float value, float preference) {
        return Math.max(0.0F, 1.0F - Math.abs(value - preference));
    }

    private static float tolerance(float value, float tolerance) {
        if (value <= tolerance) {
            return 1.0F;
        }
        return Math.max(0.0F, 1.0F - 2.0F * (value - tolerance) / Math.max(0.05F, 1.0F - tolerance));
    }

    /**
     * Ground cover thins a little under shade; understory plants need it.
     * Species-specific shade tolerance gives the detail.
     */
    private static float role(PlantRole role, float shade) {
        return switch (role) {
            case GROUND_COVER -> 1.0F - shade * 0.25F;
            case UNDERSTORY -> 0.35F + shade * 0.65F;
            case SPECIAL -> 1.0F;
        };
    }
}
