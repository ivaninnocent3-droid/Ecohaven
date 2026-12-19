package io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Where a species likes to grow, beyond shade, moisture and exposure
 * (those stay on {@link PlantSpecies}). Matched against a
 * {@link VegetationEnvironment} by {@link PlantSuitability}.
 *
 * @param slopeTolerance    steepest ground (0 flat … 1 very steep) that
 *                          doesn't hurt it; steeper ground fades it out
 * @param altitudeTolerance highest altitude (0 lowland … 1 high mountain)
 *                          that doesn't hurt it
 * @param warmthPreference  preferred climate (0 cold … 1 hot); a soft factor
 * @param edgeAffinity      -1 … 1: how much it likes forest edges
 *                          (negative = avoids them)
 * @param shelterAffinity   -1 … 1: how much it likes growing beside rocks,
 *                          logs and trunks
 * @param groundAffinity    factor per ground type (missing = 1)
 * @param lushAffinity      -1 … 1: how much it gains in lush areas and
 *                          loses in sparse ones (negative = the reverse:
 *                          it dominates sparse ground)
 */
public record PlantNiche(
        float slopeTolerance,
        float altitudeTolerance,
        float warmthPreference,
        float edgeAffinity,
        float shelterAffinity,
        Map<GroundType, Float> groundAffinity,
        float lushAffinity
) {
    public PlantNiche {
        unit(slopeTolerance, "slopeTolerance");
        unit(altitudeTolerance, "altitudeTolerance");
        unit(warmthPreference, "warmthPreference");
        signed(edgeAffinity, "edgeAffinity");
        signed(shelterAffinity, "shelterAffinity");
        signed(lushAffinity, "lushAffinity");
        EnumMap<GroundType, Float> copy = new EnumMap<>(GroundType.class);
        groundAffinity.forEach((type, factor) -> {
            if (!Float.isFinite(factor) || factor < 0.0F || factor > 4.0F) {
                throw new IllegalArgumentException("ground affinity for " + type + " must be between 0 and 4");
            }
            copy.put(type, factor);
        });
        groundAffinity = Collections.unmodifiableMap(copy);
    }

    public float groundAffinity(GroundType type) {
        return groundAffinity.getOrDefault(type, 1.0F);
    }

    /** Grasses: hardy, fine on slopes and up high, and everywhere but mud and podzol. */
    public static PlantNiche grass(float warmth) {
        return new PlantNiche(0.85F, 0.85F, warmth, 0.0F, 0.0F, Map.of(
                GroundType.DIRT, 0.8F, GroundType.COARSE_DIRT, 0.7F, GroundType.PODZOL, 0.6F,
                GroundType.MOSS, 0.6F, GroundType.MUD, 0.7F), -0.3F);
    }

    /** Ferns: damp sheltered ground, podzol and moss, steep banks. */
    public static PlantNiche fern(float warmth) {
        return new PlantNiche(0.80F, 0.60F, warmth, -0.2F, 0.6F, Map.of(
                GroundType.COARSE_DIRT, 0.6F, GroundType.PODZOL, 1.4F, GroundType.MOSS, 1.3F), 0.2F);
    }

    /** Small flowers: open soil, gentle slopes; poor on podzol, moss and coarse dirt. */
    public static PlantNiche flower(float warmth, float altitude) {
        return new PlantNiche(0.50F, altitude, warmth, 0.2F, 0.0F, Map.of(
                GroundType.DIRT, 0.6F, GroundType.COARSE_DIRT, 0.3F, GroundType.PODZOL, 0.3F,
                GroundType.MOSS, 0.4F, GroundType.MUD, 0.3F), 0.5F);
    }

    /** Tall (double) flowers: flat, low, sheltered ground; like forest edges. */
    public static PlantNiche tallFlower(float warmth, float edge) {
        return new PlantNiche(0.30F, 0.35F, warmth, edge, 0.2F, Map.of(
                GroundType.DIRT, 0.6F, GroundType.COARSE_DIRT, 0.3F, GroundType.PODZOL, 0.3F,
                GroundType.MOSS, 0.3F, GroundType.MUD, 0.3F), 0.8F);
    }

    public PlantNiche withSlope(float tolerance) {
        return new PlantNiche(tolerance, altitudeTolerance, warmthPreference, edgeAffinity, shelterAffinity, groundAffinity, lushAffinity);
    }

    public PlantNiche withEdge(float affinity) {
        return new PlantNiche(slopeTolerance, altitudeTolerance, warmthPreference, affinity, shelterAffinity, groundAffinity, lushAffinity);
    }

    public PlantNiche withShelter(float affinity) {
        return new PlantNiche(slopeTolerance, altitudeTolerance, warmthPreference, edgeAffinity, affinity, groundAffinity, lushAffinity);
    }

    public PlantNiche withLush(float affinity) {
        return new PlantNiche(slopeTolerance, altitudeTolerance, warmthPreference, edgeAffinity, shelterAffinity, groundAffinity, affinity);
    }

    public PlantNiche withGround(GroundType type, float factor) {
        EnumMap<GroundType, Float> copy = new EnumMap<>(GroundType.class);
        copy.putAll(groundAffinity);
        copy.put(type, factor);
        return new PlantNiche(slopeTolerance, altitudeTolerance, warmthPreference, edgeAffinity, shelterAffinity, copy, lushAffinity);
    }

    private static void unit(float value, String name) {
        if (!Float.isFinite(value) || value < 0.0F || value > 1.0F) {
            throw new IllegalArgumentException(name + " must be between 0 and 1");
        }
    }

    private static void signed(float value, String name) {
        if (!Float.isFinite(value) || value < -1.0F || value > 1.0F) {
            throw new IllegalArgumentException(name + " must be between -1 and 1");
        }
    }
}
