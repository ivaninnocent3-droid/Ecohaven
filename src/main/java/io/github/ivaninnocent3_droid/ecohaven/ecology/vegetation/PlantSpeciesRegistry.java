package io.github.ivaninnocent3_droid.ecohaven.ecology.vegetation;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import net.minecraft.world.level.block.Blocks;

public final class PlantSpeciesRegistry {

    private PlantSpeciesRegistry() {
    }

    /**
     * Species by id ("poppy", "short_grass"…), collected from the constants
     * below, so a new constant is picked up automatically. Built lazily:
     * the constants must exist first.
     */
    private static final class ById {
        static final Map<String, PlantSpecies> MAP = build();

        private static Map<String, PlantSpecies> build() {
            Map<String, PlantSpecies> byId = new LinkedHashMap<>();
            for (Field field : PlantSpeciesRegistry.class.getDeclaredFields()) {
                if (field.getType() == PlantSpecies.class && Modifier.isStatic(field.getModifiers())) {
                    try {
                        PlantSpecies species = (PlantSpecies) field.get(null);
                        if (byId.put(species.id(), species) != null) {
                            throw new IllegalStateException("Duplicate plant species id: " + species.id());
                        }
                    } catch (IllegalAccessException e) {
                        throw new IllegalStateException(e);
                    }
                }
            }
            return Collections.unmodifiableMap(byId);
        }
    }

    public static PlantSpecies byId(String id) {
        return ById.MAP.get(id);
    }

    public static Collection<PlantSpecies> all() {
        return ById.MAP.values();
    }

    /** Species by id in JSON, e.g. "poppy". */
    public static final Codec<PlantSpecies> CODEC = Codec.STRING.comapFlatMap(
            id -> {
                PlantSpecies species = byId(id);
                return species != null
                        ? DataResult.success(species)
                        : DataResult.error(() -> "Unknown plant species: " + id
                                + " (known: " + ById.MAP.keySet() + ")");
            },
            PlantSpecies::id
    );

    // ------------------------------------------------------------
    // GROUND COVER
    // ------------------------------------------------------------

    public static final PlantSpecies SHORT_GRASS =
            new PlantSpecies(
                    "short_grass",
                    Blocks.SHORT_GRASS,
                    PlantRole.GROUND_COVER,
                    PlantGrowthForm.SINGLE_BLOCK,
                    35, 0.45F, 0.45F, 0.50F, 0.08F,
                    PlantNiche.grass(0.50F)
            );

    public static final PlantSpecies TALL_GRASS =
            new PlantSpecies(
                    "tall_grass",
                    Blocks.TALL_GRASS,
                    PlantRole.GROUND_COVER,
                    PlantGrowthForm.DOUBLE_BLOCK,
                    20, 0.35F, 0.40F, 0.50F, 0.06F,
                    PlantNiche.grass(0.50F).withSlope(0.45F).withEdge(0.5F).withShelter(0.5F).withLush(0.6F)
            );

    public static final PlantSpecies DANDELION =
            new PlantSpecies(
                    "dandelion",
                    Blocks.DANDELION,
                    PlantRole.GROUND_COVER,
                    PlantGrowthForm.SINGLE_BLOCK,
                    8, 0.30F, 0.35F, 0.65F, 0.025F,
                    PlantNiche.flower(0.50F, 0.75F)
            );

    public static final PlantSpecies POPPY =
            new PlantSpecies(
                    "poppy",
                    Blocks.POPPY,
                    PlantRole.GROUND_COVER,
                    PlantGrowthForm.SINGLE_BLOCK,
                    7, 0.30F, 0.40F, 0.65F, 0.025F,
                    PlantNiche.flower(0.55F, 0.50F)
            );

    public static final PlantSpecies OXEYE_DAISY =
            new PlantSpecies(
                    "oxeye_daisy",
                    Blocks.OXEYE_DAISY,
                    PlantRole.GROUND_COVER,
                    PlantGrowthForm.SINGLE_BLOCK,
                    5, 0.35F, 0.45F, 0.60F, 0.02F,
                    PlantNiche.flower(0.45F, 0.55F)
            );

    // ------------------------------------------------------------
    // UNDERSTORY
    // ------------------------------------------------------------

    public static final PlantSpecies FERN =
            new PlantSpecies(
                    "fern",
                    Blocks.FERN,
                    PlantRole.UNDERSTORY,
                    PlantGrowthForm.SINGLE_BLOCK,
                    18, 0.80F, 0.65F, 0.30F, 0.07F,
                    PlantNiche.fern(0.35F)
            );

    public static final PlantSpecies LARGE_FERN =
            new PlantSpecies(
                    "large_fern",
                    Blocks.LARGE_FERN,
                    PlantRole.UNDERSTORY,
                    PlantGrowthForm.DOUBLE_BLOCK,
                    6, 0.90F, 0.70F, 0.25F, 0.035F,
                    PlantNiche.fern(0.35F).withSlope(0.45F).withLush(0.4F)
            );

    // ------------------------------------------------------------
    // SPECIAL SINGLE-BLOCK FLOWERS
    // ------------------------------------------------------------

    public static final PlantSpecies BLUE_ORCHID =
            new PlantSpecies(
                    "blue_orchid",
                    Blocks.BLUE_ORCHID,
                    PlantRole.SPECIAL,
                    PlantGrowthForm.SINGLE_BLOCK,
                    5, 0.65F, 0.90F, 0.25F, 0.015F,
                    PlantNiche.flower(0.75F, 0.20F).withGround(GroundType.MUD, 1.5F).withEdge(0.0F)
            );

    public static final PlantSpecies ALLIUM =
            new PlantSpecies(
                    "allium",
                    Blocks.ALLIUM,
                    PlantRole.SPECIAL,
                    PlantGrowthForm.SINGLE_BLOCK,
                    5, 0.30F, 0.40F, 0.60F, 0.015F,
                    PlantNiche.flower(0.55F, 0.45F)
            );

    public static final PlantSpecies CORNFLOWER =
            new PlantSpecies(
                    "cornflower",
                    Blocks.CORNFLOWER,
                    PlantRole.SPECIAL,
                    PlantGrowthForm.SINGLE_BLOCK,
                    5, 0.30F, 0.40F, 0.70F, 0.015F,
                    PlantNiche.flower(0.45F, 0.85F)
            );

    public static final PlantSpecies LILY_OF_THE_VALLEY =
            new PlantSpecies(
                    "lily_of_the_valley",
                    Blocks.LILY_OF_THE_VALLEY,
                    PlantRole.SPECIAL,
                    PlantGrowthForm.SINGLE_BLOCK,
                    4, 0.55F, 0.55F, 0.40F, 0.012F,
                    PlantNiche.flower(0.40F, 0.40F).withEdge(0.6F).withShelter(0.3F).withGround(GroundType.PODZOL, 1.0F).withGround(GroundType.MOSS, 0.8F)
            );

    // ------------------------------------------------------------
    // SPECIAL DOUBLE-BLOCK PLANTS
    // ------------------------------------------------------------

    public static final PlantSpecies SUNFLOWER =
            new PlantSpecies(
                    "sunflower",
                    Blocks.SUNFLOWER,
                    PlantRole.SPECIAL,
                    PlantGrowthForm.DOUBLE_BLOCK,
                    7, 0.20F, 0.40F, 0.90F, 0.015F,
                    PlantNiche.tallFlower(0.65F, -0.3F).withShelter(0.0F)
            );

    public static final PlantSpecies LILAC =
            new PlantSpecies(
                    "lilac",
                    Blocks.LILAC,
                    PlantRole.SPECIAL,
                    PlantGrowthForm.DOUBLE_BLOCK,
                    5, 0.40F, 0.50F, 0.55F, 0.012F,
                    PlantNiche.tallFlower(0.50F, 0.7F)
            );

    public static final PlantSpecies ROSE_BUSH =
            new PlantSpecies(
                    "rose_bush",
                    Blocks.ROSE_BUSH,
                    PlantRole.SPECIAL,
                    PlantGrowthForm.DOUBLE_BLOCK,
                    5, 0.35F, 0.45F, 0.60F, 0.012F,
                    PlantNiche.tallFlower(0.55F, 0.8F)
            );

    public static final PlantSpecies PEONY =
            new PlantSpecies(
                    "peony",
                    Blocks.PEONY,
                    PlantRole.SPECIAL,
                    PlantGrowthForm.DOUBLE_BLOCK,
                    5, 0.40F, 0.50F, 0.55F, 0.012F,
                    PlantNiche.tallFlower(0.50F, 0.6F)
            );
    public static final PlantSpecies WILDFLOWERS =
        new PlantSpecies(
                "wildflowers",
                Blocks.WILDFLOWERS,
                PlantRole.SPECIAL,
                PlantGrowthForm.SINGLE_BLOCK,
                4, 0.45F, 0.50F, 0.55F, 0.015F,
                    PlantNiche.flower(0.50F, 0.60F).withEdge(0.4F)
        );
}