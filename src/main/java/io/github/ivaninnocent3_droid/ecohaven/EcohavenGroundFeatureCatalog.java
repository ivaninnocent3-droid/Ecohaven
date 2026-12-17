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

/** Discovers ground-object NBT templates during datagen only. */
public final class EcohavenGroundFeatureCatalog {

    private static final String RESOURCE_PATH =
            "src/main/resources/data/ecohaven/structure/ground_features";

    private EcohavenGroundFeatureCatalog() {}

    public static Map<String, List<GroundObjectFeature.TemplateChoice>> discover() {
        Path root = findTemplateRoot();
        Set<String> knownWood = EcohavenGroundFeatureProfiles.knownWoodTypes();
        Set<String> knownRock = EcohavenRockMaterialProfiles.knownMaterials();
        Map<String, List<GroundObjectFeature.TemplateChoice>> categories = new LinkedHashMap<>();
        Set<String> discoveredKeys = new LinkedHashSet<>();

        try (var paths = Files.walk(root)) {
            paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".nbt"))
                    .sorted(Comparator.comparing(path ->
                            root.relativize(path).toString().replace('\\', '/')))
                    .forEach(path -> addTemplate(root, path, knownWood, knownRock,
                            categories, discoveredKeys));
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not scan ground-object templates at " + root.toAbsolutePath(), exception);
        }

        Map<String, List<GroundObjectFeature.TemplateChoice>> result = new LinkedHashMap<>();
        categories.forEach((category, templates) -> {
            templates.sort(Comparator.comparing(GroundObjectFeature.TemplateChoice::family)
                    .thenComparing(GroundObjectFeature.TemplateChoice::biome)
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
            if (Files.isDirectory(candidate)) return candidate;
            current = current.getParent();
        }
        throw new IllegalStateException("Could not locate ground-object templates. Expected '"
                + RESOURCE_PATH + "' above the datagen working directory.");
    }

    private static void addTemplate(
            Path root, Path path, Set<String> knownWood, Set<String> knownRock,
            Map<String, List<GroundObjectFeature.TemplateChoice>> categories,
            Set<String> discoveredKeys) {
        String relative = root.relativize(path).toString().replace('\\', '/');
        String[] parts = relative.split("/");
        if (parts.length < 2) {
            throw new IllegalStateException("Template must be inside a category folder: " + relative);
        }

        String category = parts[0];
        if (!EcohavenGroundFeatureProfiles.isKnownCategory(category)) {
            throw new IllegalStateException("Unknown ground-object category folder '" + category
                    + "' in " + relative + ". Supported: "
                    + EcohavenGroundFeatureProfiles.categoryIds());
        }

        String biome = "";
        String filename;
        if (parts.length == 2) {
            filename = parts[1];
        } else if (parts[1].equals("biomes")) {
            int biomeFolderCount = parts.length - 3;
            if (biomeFolderCount == 1) {
                biome = "minecraft:" + parts[2];
            } else if (biomeFolderCount == 2) {
                biome = parts[2] + ":" + parts[3];
            } else {
                throw new IllegalStateException("Biome template path must be "
                        + category + "/biomes/<biome>/... or "
                        + category + "/biomes/<namespace>/<biome>/...: " + relative);
            }
            filename = parts[parts.length - 1];
        } else {
            throw new IllegalStateException("Unexpected nested ground-object template path: " + relative
                    + ". Put biome-specific templates under biomes/<biome>/.");
        }

        if (!filename.matches("^.+_[0-9]+\\.nbt$")) {
            throw new IllegalStateException("Invalid ground-object filename: " + filename
                    + ". Expected <family>_<number>.nbt");
        }
        String stem = filename.substring(0, filename.length() - 4);
        int separator = stem.lastIndexOf('_');
        String prefix = stem.substring(0, separator);
        int variant;
        try {
            variant = Integer.parseInt(stem.substring(separator + 1));
        } catch (NumberFormatException exception) {
            throw new IllegalStateException("Invalid numeric variant in " + relative, exception);
        }
        if (variant < 1 || variant == 100) {
            throw new IllegalStateException("Variant 100 is reserved; use 01-99 for slots or 101+ "
                    + "for additions: " + relative);
        }

        ParsedName parsed = parseName(category, prefix, knownWood, knownRock);
        String templatePath = relative.substring(0, relative.length() - 4);
        Identifier template = Ecohaven.id("ground_features/" + templatePath);
        String key = category + "|" + biome + "|" + parsed.family() + "|"
                + parsed.material() + "|" + variant;
        if (!discoveredKeys.add(key)) {
            throw new IllegalStateException("Duplicate ground-object design slot: " + relative);
        }
        categories.computeIfAbsent(category, ignored -> new ArrayList<>())
                .add(new GroundObjectFeature.TemplateChoice(parsed.family(), parsed.material(),
                        biome, variant, template, 1));
    }

    private static ParsedName parseName(String category, String prefix,
            Set<String> knownWood, Set<String> knownRock) {
        EcohavenGroundFeatureProfiles.MaterialKind kind =
                EcohavenGroundFeatureProfiles.category(category).material();
        if (kind == EcohavenGroundFeatureProfiles.MaterialKind.NONE) {
            return new ParsedName(prefix, "");
        }
        if (kind == EcohavenGroundFeatureProfiles.MaterialKind.WOOD) {
            if (prefix.equals("wood")) return new ParsedName("wood", "");
            String material = matchingLeadingMaterial(prefix, knownWood);
            return material.isEmpty()
                    ? new ParsedName("wood", "")
                    : new ParsedName("wood", material);
        }

        // Rock names accept both small_granite_rock and boulder_granite.
        for (String material : knownRock.stream()
                .sorted(Comparator.comparingInt(String::length).reversed()).toList()) {
            String token = "_" + material + "_";
            int index = prefix.indexOf(token);
            if (index >= 0) {
                String family = prefix.substring(0, index) + "_"
                        + prefix.substring(index + token.length());
                if (!family.isBlank() && !family.equals("_")) {
                    return new ParsedName(family, material);
                }
            }
            String suffix = "_" + material;
            if (prefix.endsWith(suffix) && prefix.length() > suffix.length()) {
                return new ParsedName(prefix.substring(0, prefix.length() - suffix.length()), material);
            }
        }
        return new ParsedName(prefix, "");
    }

    private static String matchingLeadingMaterial(String prefix, Set<String> materials) {
        return materials.stream()
                .filter(material -> prefix.equals(material) || prefix.startsWith(material + "_"))
                .max(Comparator.comparingInt(String::length))
                .orElse("");
    }

    private record ParsedName(String family, String material) {}
}
