package io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.MapCodec;

import io.github.ivaninnocent3_droid.ecohaven.Ecohaven;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

/**
 * Generates natural ground vegetation according to the vegetation
 * profile of the biome being generated.
 *
 * <p>Each spot is measured once ({@link VegetationEnvironment}: shade,
 * moisture, exposure, slope, altitude, warmth, forest edge, shelter,
 * ground, lushness) and species are drawn by {@link PlantSuitability}. Steep
 * and high ground also skips some attempts outright, so it carries fewer
 * plants. Large-scale {@link Lushness} scales the number of plants
 * (0.5 … 1.4×) and the chance of a flower patch (0.3 … 1.7×).
 */
public final class VegetationFeature implements Feature {

    public static final MapCodec<VegetationFeature> CODEC =
            MapCodec.unit(new VegetationFeature());

    public static final ResourceKey<Feature> FEATURE_KEY =
            ResourceKey.create(Registries.FEATURE, Ecohaven.id("vegetation"));

    public static final ResourceKey<PlacedFeature> PLACED_FEATURE_KEY =
            ResourceKey.create(Registries.PLACED_FEATURE, Ecohaven.id("vegetation"));

    private static final int MIN_PATCH_RADIUS = 6;
    private static final int MAX_PATCH_RADIUS = 10;

    private static final int MIN_PATCH_ATTEMPTS = 18;
    private static final int MAX_PATCH_ATTEMPTS = 32;

    private static final int MAX_PATCH_SPECIES = 3;
    private static final int MAX_PALETTE_ROLLS = 12;

    private static final float PATCH_DOMINANCE = 0.68F;

    /*
     * Flowers within one cluster should not sit directly next to one
     * another. This is deliberately a soft spacing rule rather than a
     * fixed grid.
     */
    private static final int MIN_FLOWER_SPACING_SQUARED = 6;

    private static final int SPREAD_ATTEMPTS = 6;
    private static final int SPREAD_SEARCH_RADIUS = 8;

    public VegetationFeature() {
    }

    public static void register() {
        Registry.register(BuiltInRegistries.FEATURE_TYPE, Ecohaven.id("vegetation"), CODEC);
    }

    @Override
    public MapCodec<VegetationFeature> codec() {
        return CODEC;
    }

    @Override
    public boolean place(
            WorldGenLevel level,
            ChunkGenerator chunkGenerator,
            RandomSource random,
            BlockPos origin
    ) {
        VegetationEnvironment.Probe probe = VegetationEnvironment.Probe.worldgen(level, level.getLevel());

        // Every attempt uses the profile of the biome it lands in, rather
        // than the profile at the chunk origin. Using the origin made whole
        // chunks follow one biome's rules, leaving straight chunk-aligned
        // lines along biome borders.
        int startX = origin.getX() & ~15;
        int startZ = origin.getZ() & ~15;

        boolean changed = false;

        // Normal vegetation: maxAttempts candidate columns, each kept with
        // probability attemptsPerChunk / maxAttempts for its own biome, so
        // every biome keeps its configured density.
        // Max across profiles (datapacks can change it on reload), with room
        // for the lushest areas' extra attempts.
        int maxAttempts = (int) Math.ceil(BiomeVegetationProfiles.maxAttemptsPerChunk() * Lushness.MAX_DENSITY);
        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            int x = startX + random.nextInt(16);
            int z = startZ + random.nextInt(16);

            VegetationProfile profile = profileAt(level, probe, x, z);

            if (profile == null
                    || random.nextFloat() * maxAttempts
                            >= profile.attemptsPerChunk() * Lushness.density(probe.lushness(x, z))) {
                continue;
            }

            changed |= placeVegetation(level, probe, profile, random, x, z, null, null, false);
        }

        // Occasional dominant plant community, using the profile at its own
        // centre (and built from the environment at that same centre).
        int patchCenterX = startX + random.nextInt(16);
        int patchCenterZ = startZ + random.nextInt(16);
        VegetationProfile patchProfile = profileAt(level, probe, patchCenterX, patchCenterZ);

        // Lush areas get flower patches far more often than sparse ones.
        float patchLushness = probe.lushness(patchCenterX, patchCenterZ);
        if (patchProfile != null
                && random.nextFloat() < patchProfile.dominantPatchChance() * 0.5F * (0.3F + 1.4F * patchLushness)) {

            VegetationPatch patch = createPatch(level, probe, patchProfile, random, patchCenterX, patchCenterZ);

            changed |= placePatch(level, probe, patchProfile, patch, random, patchCenterX, patchCenterZ);
        }

        changed |= placeSpreadingVegetation(level, probe, random, startX, startZ);

        return changed;
    }

    /** The vegetation profile of the biome at the surface of this column. */
    private static VegetationProfile profileAt(
            WorldGenLevel level, VegetationEnvironment.Probe probe, int x, int z) {
        return profileAt(level, new BlockPos(x, probe.groundY(x, z), z));
    }

    private static VegetationProfile profileAt(WorldGenLevel level, BlockPos pos) {
        var biomeKey = level.getBiome(pos).unwrapKey();
        return biomeKey.isEmpty()
                ? null
                : BiomeVegetationProfiles.profileFor(biomeKey.get());
    }

    private static boolean placePatch(
            WorldGenLevel level,
            VegetationEnvironment.Probe probe,
            VegetationProfile profile,
            VegetationPatch patch,
            RandomSource random,
            int centerX,
            int centerZ
    ) {
        if (patch == null) {
            return false;
        }

        int attempts = MIN_PATCH_ATTEMPTS
                + random.nextInt(MAX_PATCH_ATTEMPTS - MIN_PATCH_ATTEMPTS + 1);

        // Successful flower positions, so the patch develops visible
        // breathing room.
        List<BlockPos> placedFlowers = new ArrayList<>();

        boolean changed = false;

        for (int attempt = 0; attempt < attempts; attempt++) {
            int dx = random.nextInt(patch.radius() * 2 + 1) - patch.radius();
            int dz = random.nextInt(patch.radius() * 2 + 1) - patch.radius();

            if (dx * dx + dz * dz > patch.radius() * patch.radius()) {
                continue;
            }

            int x = centerX + dx;
            int z = centerZ + dz;

            BlockPos groundPos = new BlockPos(x, probe.groundY(x, z), z);

            // A patch stays inside its own biome profile, like spreading:
            // no flower patch spilling across a biome border.
            if (profileAt(level, groundPos) != profile) {
                continue;
            }

            // Spacing before the more expensive environment scan.
            boolean tooClose = false;
            for (BlockPos existing : placedFlowers) {
                int distanceX = existing.getX() - x;
                int distanceZ = existing.getZ() - z;
                if (distanceX * distanceX + distanceZ * distanceZ < MIN_FLOWER_SPACING_SQUARED) {
                    tooClose = true;
                    break;
                }
            }
            if (tooClose) {
                continue;
            }

            GroundType ground = GroundType.of(level.getBlockState(groundPos));
            if (ground == null) {
                continue;
            }

            // Measured at the actual position, so a flower chosen for the
            // cluster centre isn't forced into an unsuitable part of it.
            VegetationEnvironment spot = probe.measure(groundPos, ground);

            PlantSpecies species;
            PlantSpecies dominant = patch.dominantSpecies();
            if (random.nextFloat() < patch.dominance()
                    && PlantSuitability.of(dominant, spot) > 0.0F) {
                species = dominant;
            } else {
                // Secondary flowers (or a dominant one that doesn't fit
                // here) come ONLY from the small cluster palette.
                species = PlantSuitability.select(patch.palette(), spot, random);
            }

            if (species == null) {
                continue;
            }

            if (placeVegetation(level, probe, profile, random, x, z, species, spot, false)) {
                placedFlowers.add(groundPos.above());
                changed = true;
            }
        }

        return changed;
    }

    private static VegetationPatch createPatch(
            WorldGenLevel level,
            VegetationEnvironment.Probe probe,
            VegetationProfile profile,
            RandomSource random,
            int centerX,
            int centerZ
    ) {
        BlockPos centerGround = new BlockPos(centerX, probe.groundY(centerX, centerZ), centerZ);

        GroundType ground = GroundType.of(level.getBlockState(centerGround));
        if (ground == null) {
            return null;
        }

        // The environment is measured BEFORE choosing any flower species.
        VegetationEnvironment spot = probe.measure(centerGround, ground);

        List<PlantSpecies> viableFlowers = profile.species()
                .stream()
                .filter(PlantSpecies::isFlower)
                .filter(species -> PlantSuitability.of(species, spot) > 0.0F)
                .toList();

        if (viableFlowers.isEmpty()) {
            return null;
        }

        PlantSpecies dominant = PlantSuitability.select(viableFlowers, spot, random);
        if (dominant == null) {
            return null;
        }

        // A deliberately small palette: the dominant species first, then
        // others from the same environmentally viable pool, never from the
        // entire biome flower list.
        List<PlantSpecies> palette = new ArrayList<>();
        palette.add(dominant);

        int paletteSize = 1 + random.nextInt(Math.min(MAX_PATCH_SPECIES, viableFlowers.size()));

        // Bounded: a heavily weighted dominant species could otherwise keep
        // being re-rolled for a long time before a second species comes up.
        for (int tries = 0; palette.size() < paletteSize && tries < MAX_PALETTE_ROLLS; tries++) {
            PlantSpecies candidate = PlantSuitability.select(viableFlowers, spot, random);
            if (candidate == null) {
                break;
            }
            if (!palette.contains(candidate)) {
                palette.add(candidate);
            }
        }

        int radius = MIN_PATCH_RADIUS + random.nextInt(MAX_PATCH_RADIUS - MIN_PATCH_RADIUS + 1);

        return new VegetationPatch(palette, dominant, radius, PATCH_DOMINANCE);
    }

    /**
     * Places one plant in this column.
     *
     * @param forcedSpecies   species to place (patches, spreading), or
     *                        {@code null} to choose one for the spot
     * @param measured        the spot's environment if already measured
     * @param rollSuitability for a forced species: keep it only with
     *                        probability = its suitability here (spreading)
     */
    private static boolean placeVegetation(
            WorldGenLevel level,
            VegetationEnvironment.Probe probe,
            VegetationProfile profile,
            RandomSource random,
            int x,
            int z,
            PlantSpecies forcedSpecies,
            VegetationEnvironment measured,
            boolean rollSuitability
    ) {
        BlockPos groundPos = new BlockPos(x, probe.groundY(x, z), z);
        BlockState groundState = level.getBlockState(groundPos);

        GroundType ground = GroundType.of(groundState);
        if (ground == null) {
            return false;
        }

        BlockPos plantPos = groundPos.above();

        if (!level.getBlockState(plantPos).isAir()) {
            return false;
        }

        if (forcedSpecies == null && random.nextFloat() > profile.smallPlantChance()) {
            return false;
        }

        VegetationEnvironment spot = measured != null ? measured : probe.measure(groundPos, ground);

        PlantSpecies species = forcedSpecies;
        if (species == null) {
            // Steep and high ground carries fewer plants of any kind.
            if (random.nextFloat() < PlantSuitability.sparseness(spot)) {
                return false;
            }
            species = PlantSuitability.select(profile.species(), spot, random);
        } else if (rollSuitability && random.nextFloat() >= PlantSuitability.of(species, spot)) {
            return false;
        }

        if (species == null) {
            return false;
        }

        // Flowers on patched grass are thinned. Patches pass their species in
        // as forcedSpecies, so a patch that runs onto patched grass keeps its
        // species there, just more sparsely.
        if (!profile.rollPatchedGrassFlower(species, groundState, random)) {
            return false;
        }

        BlockState plantState = species.block().defaultBlockState();

        if (species.growthForm() == PlantGrowthForm.SINGLE_BLOCK) {
            if (!plantState.canSurvive(level, plantPos)) {
                return false;
            }
            return level.setBlock(plantPos, plantState, 2);
        }

        // Double-block plants must use Minecraft's double-plant block.
        if (!(species.block() instanceof DoublePlantBlock)) {
            return false;
        }

        BlockPos upperPos = plantPos.above();

        // Both positions must be clear before placement.
        if (!level.getBlockState(upperPos).isAir()) {
            return false;
        }

        BlockState lowerState = plantState.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER);
        BlockState upperState = plantState.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER);

        // Check the lower half against the ground first.
        if (!lowerState.canSurvive(level, plantPos)) {
            return false;
        }

        // Place the lower half before checking the upper half.
        if (!level.setBlock(plantPos, lowerState, 2)) {
            return false;
        }

        if (!upperState.canSurvive(level, upperPos) || !level.setBlock(upperPos, upperState, 2)) {
            level.setBlock(plantPos, Blocks.AIR.defaultBlockState(), 2);
            return false;
        }

        return true;
    }

    private static boolean placeSpreadingVegetation(
            WorldGenLevel level,
            VegetationEnvironment.Probe probe,
            RandomSource random,
            int startX,
            int startZ
    ) {
        boolean changed = false;

        for (int attempt = 0; attempt < SPREAD_ATTEMPTS; attempt++) {
            int targetX = startX + random.nextInt(16);
            int targetZ = startZ + random.nextInt(16);

            // The target's own profile; findNearbySpecies only accepts sources
            // in the same profile.
            VegetationProfile profile = profileAt(level, probe, targetX, targetZ);

            if (profile == null) {
                continue;
            }

            PlantSpecies sourceSpecies = findNearbySpecies(level, probe, profile, random, targetX, targetZ);

            if (sourceSpecies == null) {
                continue;
            }

            // Each species controls how readily it spreads. Common grasses
            // spread more readily than flowers.
            if (random.nextFloat() > sourceSpecies.spreadChance()) {
                continue;
            }

            // And it only takes where the target spot suits it.
            changed |= placeVegetation(level, probe, profile, random, targetX, targetZ, sourceSpecies, null, true);
        }

        return changed;
    }

    private static PlantSpecies findNearbySpecies(
            WorldGenLevel level,
            VegetationEnvironment.Probe probe,
            VegetationProfile profile,
            RandomSource random,
            int targetX,
            int targetZ
    ) {
        for (int sample = 0; sample < 8; sample++) {
            int dx = random.nextInt(SPREAD_SEARCH_RADIUS * 2 + 1) - SPREAD_SEARCH_RADIUS;
            int dz = random.nextInt(SPREAD_SEARCH_RADIUS * 2 + 1) - SPREAD_SEARCH_RADIUS;

            if (dx == 0 && dz == 0) {
                continue;
            }

            int sourceX = targetX + dx;
            int sourceZ = targetZ + dz;

            // The block above the ground: where a plant would be.
            BlockPos sourcePos = new BlockPos(sourceX, probe.groundY(sourceX, sourceZ) + 1, sourceZ);

            PlantSpecies species = findSpeciesForBlock(profile, level.getBlockState(sourcePos));

            if (species == null) {
                continue;
            }

            // Do not allow a plant to spread into a different biome
            // vegetation profile.
            if (profileAt(level, sourcePos) != profile) {
                continue;
            }

            return species;
        }

        return null;
    }

    private static PlantSpecies findSpeciesForBlock(VegetationProfile profile, BlockState state) {
        for (PlantSpecies species : profile.species()) {
            if (state.is(species.block())) {
                return species;
            }
        }
        return null;
    }
}
