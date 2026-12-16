package io.github.ivaninnocent3_droid.ecohaven;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.resources.Identifier;

/**
 * Discovers ground-object NBT templates during datagen only.
 *
 * Wood-based folders use:
 *     oak_01.nbt
 *     birch_01.nbt
 *
 * Material-specific design folders use:
 *     small_rock_01.nbt
 *     small_acacia_rock_01.nbt
 *     small_acacia_rock_101.nbt
 *
 * A material-specific design numbered 01-99 replaces the general design
 * in the same slot. Numbered designs 101+ are additional designs.
 *
 * No filesystem scanning occurs during normal game runtime.
 */
public final class EcohavenGroundFeatureCatalog {

    private static final String RESOURCE_PATH =
            "src/main/resources/data/ecohaven/structure/ground_features";

    private static final Set<String> WOOD_CATEGORIES = Set.of(
            "fallen_logs", "stumps", "wood_piles"
    );

    private EcohavenGroundFeatureCatalog() {}

    public static Map<String, List<GroundObjectFeature.TemplateChoice>> discover() {
        Path root = findTemplateRoot();
        Set<String> knownMaterials =
                EcohavenGroundFeatureProfiles.knownWoodTypes();

        Map<String, List<GroundObjectFeature.TemplateChoice>> categories =
                new LinkedHashMap<>();
        Set<String> discoveredKeys = new LinkedHashSet<>();

        try (var paths = Files.walk(root)) {
            paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".nbt"))
                    .sorted(Comparator.comparing(
                            path -> root.relativize(path).toString().replace('\\', '/')
                    ))
                    .forEach(path -> addTemplate(
                            root, path, knownMaterials, categories, discoveredKeys
                    ));
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not scan ground-object templates at " + root.toAbsolutePath(),
                    exception
            );
        }

        Map<String, List<GroundObjectFeature.TemplateChoice>> result =
                new LinkedHashMap<>();
        categories.forEach((category, templates) -> {
            templates.sort(Comparator
                    .comparing(GroundObjectFeature.TemplateChoice::family)
                    .thenComparing(GroundObjectFeature.TemplateChoice::material)
                    .thenComparingInt(GroundObjectFeature.TemplateChoice::variant));
            result.put(category, List.copyOf(templates));
        });

        return Map.copyOf(result);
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
                "Could not locate ground-object templates. Expected '"
                        + RESOURCE_PATH + "' above the datagen working directory."
        );
    }

    private static void addTemplate(
            Path root,
            Path path,
            Set<String> knownMaterials,
            Map<String, List<GroundObjectFeature.TemplateChoice>> categories,
            Set<String> discoveredKeys
    ) {
        String relative = root.relativize(path).toString().replace('\\', '/');
        int slash = relative.indexOf('/');
        if (slash < 1) {
            throw new IllegalStateException(
                    "Ground-object template must be inside a category folder: " + relative
            );
        }

        String category = relative.substring(0, slash);
        if (!EcohavenGroundFeatureProfiles.isKnownCategory(category)) {
            throw new IllegalStateException(
                    "Unknown ground-object category folder '" + category
                            + "' in " + relative
                            + ". Supported folders: "
                            + EcohavenGroundFeatureProfiles.categoryIds()
            );
        }

        String filename = path.getFileName().toString();
        if (!filename.matches("^.+_[0-9]+\\.nbt$")) {
            throw new IllegalStateException(
                    "Invalid ground-object filename: " + filename
                            + ". Expected <family>_<number>.nbt"
            );
        }

        int extension = filename.length() - ".nbt".length();
        String stem = filename.substring(0, extension);
        int separator = stem.lastIndexOf('_');
        String prefix = stem.substring(0, separator);
        int variant;
        try {
            variant = Integer.parseInt(stem.substring(separator + 1));
        } catch (NumberFormatException exception) {
            throw new IllegalStateException(
                    "Invalid numeric ground-object variant: " + filename, exception
            );
        }

        if (variant < 1 || variant == 100) {
            throw new IllegalStateException(
                    "Ground-object variant 100 is reserved; use 01-99 for design slots "
                            + "or 101+ for additions: " + filename
            );
        }

        ParsedName parsed = parseName(category, prefix, knownMaterials);
        String templatePath = relative.substring(0, relative.length() - ".nbt".length());
        Identifier template = Ecohaven.id("ground_features/" + templatePath);

        String key = category + "|" + parsed.family() + "|"
                + parsed.material() + "|" + variant;
        if (!discoveredKeys.add(key)) {
            throw new IllegalStateException(
                    "Duplicate ground-object design slot: " + relative
            );
        }

        categories.computeIfAbsent(category, ignored -> new ArrayList<>())
                .add(new GroundObjectFeature.TemplateChoice(
                        parsed.family(), parsed.material(), variant, template, 1
                ));
    }

    private static ParsedName parseName(
            String category,
            String prefix,
            Set<String> knownMaterials
    ) {
        if (WOOD_CATEGORIES.contains(category)) {
            String material = matchingLeadingMaterial(prefix, knownMaterials);
            return new ParsedName("wood", material);
        }

        // For names such as small_acacia_rock, remove the material token to
        // recover the shared design family small_rock.
        List<String> materials = knownMaterials.stream()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .toList();

        for (String material : materials) {
            String token = "_" + material + "_";
            int index = prefix.indexOf(token);
            if (index >= 0) {
                String family = prefix.substring(0, index)
                        + "_" + prefix.substring(index + token.length());
                if (family.isBlank() || family.equals("_")) {
                    break;
                }
                return new ParsedName(family, material);
            }
        }

        return new ParsedName(prefix, "");
    }

        private static String matchingLeadingMaterial(
                String prefix,
                Set<String> knownMaterials
        ) {
        return knownMaterials.stream()
                .filter(material ->
                        prefix.equals(material)
                                || prefix.startsWith(material + "_")
                )
                .max(Comparator.comparingInt(String::length))
                .orElse("");
        }

    private record ParsedName(String family, String material) {}
}
