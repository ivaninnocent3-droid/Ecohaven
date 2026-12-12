package io.github.ivaninnocent3_droid.ecohaven;

public enum TreeSize {
    SMALL("small"),
    NORMAL(""),
    LARGE("large"),
    GIANT("giant"),
    MEGA("mega");

    private final String filenameToken;

    TreeSize(String filenameToken) {
        this.filenameToken = filenameToken;
    }

    public String filenameToken() {
        return filenameToken;
    }

    public static TreeSize fromToken(String token) {
        if (token == null || token.isBlank()) {
            return NORMAL;
        }

        return switch (token) {
            case "small" -> SMALL;
            case "large" -> LARGE;
            case "giant" -> GIANT;
            case "mega" -> MEGA;
            default -> throw new IllegalArgumentException(
                    "Unknown tree size token: " + token
            );
        };
    }
}