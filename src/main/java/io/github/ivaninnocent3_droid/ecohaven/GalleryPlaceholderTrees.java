package io.github.ivaninnocent3_droid.ecohaven;

import net.minecraft.core.Vec3i;

/**
 * Dev gallery only: the size of the empty slot given to each tree design
 * that doesn't exist yet. The slot is left as air to build in; nothing is
 * saved unless the user presses SAVE on its structure block.
 *
 * <p>Sizes are per family and size bucket ({@link #size}): oak's own
 * designs set the scale (small 5x7, normal 7x10), larger buckets grow from
 * there, and each family keeps its usual outline (narrow spruce and poplar,
 * wide cherry and acacia, tall jungle, squat dark oak).
 */
final class GalleryPlaceholderTrees {
    private GalleryPlaceholderTrees() {}

    /** Width (= depth) and height of the slot, per family and bucket (small … mega). */
    static Vec3i size(String family, TreeSize size) {
        int[][] table = switch (family) {
            case "birch" -> new int[][] {{5, 8}, {5, 11}, {7, 15}, {9, 20}, {13, 26}};
            case "spruce" -> new int[][] {{5, 8}, {7, 12}, {9, 17}, {11, 24}, {15, 32}};
            case "poplar" -> new int[][] {{3, 9}, {5, 13}, {5, 17}, {7, 23}, {9, 30}};
            case "dark_oak" -> new int[][] {{7, 7}, {9, 9}, {11, 12}, {15, 16}, {19, 21}};
            case "pale_oak" -> new int[][] {{7, 8}, {9, 10}, {11, 13}, {15, 17}, {19, 22}};
            case "cherry" -> new int[][] {{7, 7}, {9, 9}, {13, 12}, {17, 16}, {21, 20}};
            case "jungle" -> new int[][] {{5, 9}, {7, 13}, {11, 19}, {15, 26}, {19, 34}};
            case "acacia" -> new int[][] {{7, 7}, {9, 9}, {11, 11}, {15, 14}, {19, 17}};
            case "mangrove" -> new int[][] {{7, 9}, {9, 12}, {11, 15}, {15, 20}, {19, 26}};
            default -> new int[][] {{5, 7}, {7, 10}, {9, 14}, {13, 20}, {17, 27}}; // oak and others
        };
        int[] wh = table[size.ordinal()];
        return new Vec3i(wh[0], wh[1], wh[0]);
    }
}
