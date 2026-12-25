package io.github.ivaninnocent3_droid.ecohaven;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * A trace of ore in surface rocks, as weathered outcrops show it: about one
 * rock in {@link #ROCK_CHANCE_INVERSE} gets one or two exposed full blocks
 * swapped for ore. Which ore comes from the rock's stone set
 * ({@link EcohavenRockMaterialProfiles.StoneSet#ores()}: coal in grey
 * sedimentary rock, copper in granite and slate, iron in red beds); a set
 * with no ore weights never shows any. Dark host stones (cobbled deepslate,
 * blackstone, smooth basalt) get the deepslate ore.
 */
public final class RockOres {
    private RockOres() {}

    /** One rock in this many shows ore ("trace", the user's choice). */
    static final int ROCK_CHANCE_INVERSE = 30;
    /** Ore blocks in a rock that shows ore: 1 to this many. */
    static final int MAX_BLOCKS = 2;

    private static final Set<Block> DEEPSLATE_HOSTS =
            Set.of(Blocks.COBBLED_DEEPSLATE, Blocks.DEEPSLATE, Blocks.BLACKSTONE, Blocks.SMOOTH_BASALT);

    /** Runs after the rock is placed; only blocks inside its box change. */
    public static void apply(WorldGenLevel level, RandomSource random, BoundingBox box,
            EcohavenRockMaterialProfiles.StoneSet set) {
        if (set.ores().isEmpty() || random.nextInt(ROCK_CHANCE_INVERSE) != 0) return;
        String kind = pick(set.ores(), random);
        if (kind == null) return;

        Set<Block> hosts = new HashSet<>();
        for (String material : set.materials().keySet()) {
            Block full = GroundMaterialProcessor.fullStoneBlock(material);
            if (full != null) hosts.add(full);
        }

        // Exposed full blocks of the rock's own stones.
        List<BlockPos> candidates = new ArrayList<>();
        BlockPos.MutableBlockPos side = new BlockPos.MutableBlockPos();
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(),
                box.maxX(), box.maxY(), box.maxZ())) {
            if (!hosts.contains(level.getBlockState(pos).getBlock())) continue;
            for (Direction direction : Direction.values()) {
                side.setWithOffset(pos, direction);
                if (!level.getBlockState(side).isSolidRender()) {
                    candidates.add(pos.immutable());
                    break;
                }
            }
        }
        if (candidates.isEmpty()) return;

        int count = 1 + random.nextInt(MAX_BLOCKS);
        for (int i = 0; i < count && !candidates.isEmpty(); i++) {
            BlockPos pos = candidates.remove(random.nextInt(candidates.size()));
            boolean deep = DEEPSLATE_HOSTS.contains(level.getBlockState(pos).getBlock());
            Block ore = ore(kind, deep);
            if (ore != null) level.setBlock(pos, ore.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private static String pick(Map<String, Integer> weights, RandomSource random) {
        int total = 0;
        for (int weight : weights.values()) total += weight;
        if (total <= 0) return null;
        int roll = random.nextInt(total);
        for (Map.Entry<String, Integer> entry : weights.entrySet()) {
            roll -= entry.getValue();
            if (roll < 0) return entry.getKey();
        }
        return null;
    }

    /** minecraft:&lt;kind&gt;_ore, or deepslate_&lt;kind&gt;_ore on dark stone (falls back to the plain ore). */
    private static Block ore(String kind, boolean deep) {
        int colon = kind.indexOf(':');
        String namespace = colon < 0 ? "minecraft" : kind.substring(0, colon);
        String name = colon < 0 ? kind : kind.substring(colon + 1);
        if (deep) {
            Block block = lookup(namespace, "deepslate_" + name + "_ore");
            if (block != null) return block;
        }
        return lookup(namespace, name + "_ore");
    }

    private static Block lookup(String namespace, String path) {
        Identifier id = Identifier.tryBuild(namespace, path);
        if (id == null) return null;
        return BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
    }
}
