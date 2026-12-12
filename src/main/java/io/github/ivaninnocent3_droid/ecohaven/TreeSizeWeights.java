package io.github.ivaninnocent3_droid.ecohaven;

public record TreeSizeWeights(
        int small,
        int normal,
        int large,
        int giant,
        int mega
) {
    public static final TreeSizeWeights DEFAULT =
            new TreeSizeWeights(3, 12, 2, 1, 1);

    public TreeSizeWeights {
        if (small < 0 || normal < 0 || large < 0
                || giant < 0 || mega < 0) {
            throw new IllegalArgumentException(
                    "Tree size weights cannot be negative"
            );
        }

        if (small + normal + large + giant + mega == 0) {
            throw new IllegalArgumentException(
                    "At least one tree size weight must be positive"
            );
        }
    }

    public int weight(TreeSize size) {
        return switch (size) {
            case SMALL -> small;
            case NORMAL -> normal;
            case LARGE -> large;
            case GIANT -> giant;
            case MEGA -> mega;
        };
    }

    public static TreeSizeWeights of(
            int small,
            int normal,
            int large,
            int giant,
            int mega
    ) {
        return new TreeSizeWeights(
                small, normal, large, giant, mega
        );
    }
}