package io.github.ivaninnocent3_droid.ecohaven;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.resources.Identifier;

/**
 * Discovers fallen-log NBT templates during datagen only.
 *
 * Naming convention: <family>_<number>.nbt
 * Examples: oak_01.nbt, oak_02.nbt, birch_01.nbt
 *
 * Templates live in:
 * data/ecohaven/structure/ground_features/fallen_logs/
 * No filesystem scanning occurs during normal game runtime.
 */
public final class EcohavenGroundFeatureCatalog {

    private static final String RESOURCE_PATH =
            "src/main/resources/data/ecohaven/structure/ground_features";

    private static final Pattern TEMPLATE_PATTERN =
            Pattern.compile("^(.+)_([0-9]+)\\.nbt$");

    private EcohavenGroundFeatureCatalog() {}

    public record LogTemplate(
            String family,
            String variant,
            Identifier template
    ) {}

    public static Map<String, List<LogTemplate>> discover() {
        Path root = findTemplateRoot();
        Map<String, List<LogTemplate>> families = new LinkedHashMap<>();

        try (var paths = Files.walk(root)) {
            paths
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".nbt"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .forEach(path -> addTemplate(families, path));
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not scan fallen-log templates at "
                            + root.toAbsolutePath(),
                    exception
            );
        }

        if (families.isEmpty()) {
            throw new IllegalStateException(
                    "No fallen-log NBT templates were found in "
                            + root.toAbsolutePath()
                            + ". Add at least one file such as oak_01.nbt."
            );
        }

        families.values().forEach(list ->
                list.sort(Comparator.comparingInt(template ->
                        variantNumber(template.variant())))
        );

        return Map.copyOf(families);
    }

    private static Path findTemplateRoot() {
        Path current = Path.of("").toAbsolutePath().normalize();

        while (current != null) {
            Path candidate = current.resolve(RESOURCE_PATH);
            if (Files.isDirectory(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }

        throw new IllegalStateException(
                "Could not locate the fallen-log template directory. Expected '"
                        + RESOURCE_PATH + "' above the datagen working directory."
        );
    }

    private static void addTemplate(
            Map<String, List<LogTemplate>> families,
            Path path
    ) {
        String filename = path.getFileName().toString();
        Matcher matcher = TEMPLATE_PATTERN.matcher(filename);

        if (!matcher.matches()) {
            throw new IllegalStateException(
                    "Invalid fallen-log template filename: " + filename
                            + ". Expected <family>_<number>.nbt"
            );
        }

        String family = matcher.group(1);
        String variant = matcher.group(2);
        if (family.isBlank()) {
            throw new IllegalStateException(
                    "Invalid fallen-log family in filename: " + filename
            );
        }

        String relativePath = rootRelativeTemplatePath(path);
        Identifier template = Ecohaven.id("ground_features/" + relativePath);

        families
                .computeIfAbsent(family, ignored -> new ArrayList<>())
                .add(new LogTemplate(family, variant, template));
    }

    private static String rootRelativeTemplatePath(Path path) {
        Path root = findTemplateRoot();
        String relative = root.relativize(path).toString().replace('\\', '/');
        return relative.substring(0, relative.length() - ".nbt".length());
    }

    private static int variantNumber(String variant) {
        try {
            return Integer.parseInt(variant);
        } catch (NumberFormatException exception) {
            throw new IllegalStateException(
                    "Invalid numeric fallen-log variant: " + variant,
                    exception
            );
        }
    }
}
