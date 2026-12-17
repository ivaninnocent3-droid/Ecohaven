package io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation;

import io.github.ivaninnocent3_droid.ecohaven.EcologyBlocks;

import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.biome.Biome;

import java.util.List;
import java.util.Objects;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.Registries;

/**
 * Defines the vegetation community associated with a biome.
 *
 * A profile describes which plants are allowed to occur and
 * controls the general density and patch behaviour of vegetation.
 */
public final class VegetationProfile {

    private final String id;
    private final ResourceKey<Biome> biome;
    private final List<PlantSpecies> species;

    /**
     * Base number of vegetation generation attempts per chunk.
     */
    private final int attemptsPerChunk;

    /**
     * Chance that a generation attempt creates a dominant patch
     * instead of an individual plant.
     */
    private final float dominantPatchChance;

    /**
     * Chance for small grass/ground plants to appear naturally
     * on otherwise suitable grass blocks.
     */
    private final float smallPlantChance;

    /**
     * Default for {@link #patchedGrassFlowerChance}.
     */
    public static final float DEFAULT_PATCHED_GRASS_FLOWER_CHANCE = 0.35F;

    /**
     * Flower spawn rate on Ecology's patched grass, relative to ordinary
     * grass. 1.0 means flowers are as common as on grass, 0.0 means none.
     *
     * Applies to every flower placement on patched grass: single plants,
     * flower patches and spreading, at worldgen and during play. A patch
     * that runs onto patched grass keeps its species and just becomes
     * sparser. Grasses and ferns are not affected.
     */
    private final float patchedGrassFlowerChance;

    /**
     * Datapack form (data/&lt;ns&gt;/ecohaven/vegetation_profiles/*.json):
     * {"biome": "minecraft:forest", "species": ["short_grass", "poppy"],
     *  "attempts_per_chunk": 22, "dominant_patch_chance": 0.18,
     *  "small_plant_chance": 0.4, "patched_grass_flower_chance": 0.35}
     * The id is the biome path.
     */
    public static final MapCodec<VegetationProfile> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            ResourceKey.codec(Registries.BIOME).fieldOf("biome").forGetter(VegetationProfile::biome),
            PlantSpeciesRegistry.CODEC.listOf().fieldOf("species").forGetter(VegetationProfile::species),
            Codec.INT.fieldOf("attempts_per_chunk").forGetter(VegetationProfile::attemptsPerChunk),
            Codec.FLOAT.fieldOf("dominant_patch_chance").forGetter(VegetationProfile::dominantPatchChance),
            Codec.FLOAT.fieldOf("small_plant_chance").forGetter(VegetationProfile::smallPlantChance),
            Codec.FLOAT.optionalFieldOf("patched_grass_flower_chance", DEFAULT_PATCHED_GRASS_FLOWER_CHANCE)
                    .forGetter(VegetationProfile::patchedGrassFlowerChance)
    ).apply(i, (biome, species, attempts, patch, small, patched) -> new VegetationProfile(
            biome.identifier().getPath(), biome, species, attempts, patch, small, patched)));

    public VegetationProfile(
            String id,
            ResourceKey<Biome> biome,
            List<PlantSpecies> species,
            int attemptsPerChunk,
            float dominantPatchChance,
            float smallPlantChance
    ) {
        this(id, biome, species, attemptsPerChunk, dominantPatchChance,
                smallPlantChance, DEFAULT_PATCHED_GRASS_FLOWER_CHANCE);
    }

    public VegetationProfile(
            String id,
            ResourceKey<Biome> biome,
            List<PlantSpecies> species,
            int attemptsPerChunk,
            float dominantPatchChance,
            float smallPlantChance,
            float patchedGrassFlowerChance
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.biome = Objects.requireNonNull(biome, "biome");
        this.species = List.copyOf(
                Objects.requireNonNull(species, "species")
        );

        if (this.species.isEmpty()) {
            throw new IllegalArgumentException(
                    "A vegetation profile must contain at least one species"
            );
        }

        if (attemptsPerChunk < 1) {
            throw new IllegalArgumentException(
                    "attemptsPerChunk must be at least 1"
            );
        }

        if (dominantPatchChance < 0.0F || dominantPatchChance > 1.0F) {
            throw new IllegalArgumentException(
                    "dominantPatchChance must be between 0 and 1"
            );
        }

        if (smallPlantChance < 0.0F || smallPlantChance > 1.0F) {
            throw new IllegalArgumentException(
                    "smallPlantChance must be between 0 and 1"
            );
        }

        if (!Float.isFinite(patchedGrassFlowerChance)
                || patchedGrassFlowerChance < 0.0F
                || patchedGrassFlowerChance > 1.0F) {
            throw new IllegalArgumentException(
                    "patchedGrassFlowerChance must be between 0 and 1"
            );
        }

        this.attemptsPerChunk = attemptsPerChunk;
        this.dominantPatchChance = dominantPatchChance;
        this.smallPlantChance = smallPlantChance;
        this.patchedGrassFlowerChance = patchedGrassFlowerChance;
    }

    public String id() {
        return id;
    }

    public ResourceKey<Biome> biome() {
        return biome;
    }

    public List<PlantSpecies> species() {
        return species;
    }

    public int attemptsPerChunk() {
        return attemptsPerChunk;
    }

    public float dominantPatchChance() {
        return dominantPatchChance;
    }

    public float smallPlantChance() {
        return smallPlantChance;
    }

    public float patchedGrassFlowerChance() {
        return patchedGrassFlowerChance;
    }

    /**
     * Whether this species may be placed on the given ground. Flowers on
     * patched grass pass with probability {@link #patchedGrassFlowerChance};
     * everything else always passes.
     */
    public boolean rollPatchedGrassFlower(
            PlantSpecies species,
            BlockState ground,
            RandomSource random
    ) {
        if (!species.isFlower() || !EcologyBlocks.isPatchedGrass(ground)) {
            return true;
        }
        return random.nextFloat() < patchedGrassFlowerChance;
    }
}