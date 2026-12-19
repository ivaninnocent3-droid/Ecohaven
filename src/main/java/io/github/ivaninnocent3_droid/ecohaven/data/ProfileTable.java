package io.github.ivaninnocent3_droid.ecohaven.data;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import com.mojang.serialization.Codec;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A keyed profile table: built-in Java defaults, overridable from datapacks.
 *
 * <p>Each JSON file under {@code data/<namespace>/<directory>/} describes one
 * entry. It names its key in {@code keyField} (for example
 * {@code "entity": "minecraft:fox"} or {@code "biome": "minecraft:forest"})
 * and carries the value's fields next to it. A file
 * <ul>
 *   <li>replaces the built-in entry for that key, or adds a new key;</li>
 *   <li>with {@code "disabled": true} removes the key (other fields are
 *       then ignored).</li>
 * </ul>
 * Files are applied in file-id order, so with two files for one key the
 * later id wins (a warning is logged). Every reload starts again from the
 * Java defaults, so removing a datapack restores them.
 *
 * <p>Reads are lock-free: the merged map is swapped atomically, so world
 * generation threads always see one consistent table.
 *
 * <p>A copy of Ecology's {@code com.innspectre.ecology.data.ProfileTable},
 * so Ecohaven runs without Ecology. Keep the two in step when changing one.
 */
public final class ProfileTable<K, V> {

    private static final Logger LOGGER = LoggerFactory.getLogger("ecohaven/profiles");

    private final String name;
    private final Map<K, V> defaults;
    private final List<Runnable> listeners = new ArrayList<>();
    private volatile Map<K, V> current;

    public ProfileTable(String name, Map<K, V> defaults) {
        this.name = name;
        this.defaults = Collections.unmodifiableMap(new LinkedHashMap<>(defaults));
        this.current = this.defaults;
    }

    public Optional<V> get(K key) {
        return Optional.ofNullable(current.get(key));
    }

    public V getOrNull(K key) {
        return current.get(key);
    }

    public boolean contains(K key) {
        return current.containsKey(key);
    }

    /** The merged table (defaults plus datapack overrides). */
    public Map<K, V> all() {
        return current;
    }

    public Collection<V> values() {
        return current.values();
    }

    /** The built-in Java entries, ignoring datapacks. */
    public Map<K, V> defaults() {
        return defaults;
    }

    /** Runs after every reload, e.g. to refresh cached values. */
    public void onReload(Runnable listener) {
        listeners.add(listener);
    }

    /**
     * Registers the datapack reload listener for this table.
     *
     * @param id         unique listener id
     * @param directory  data directory, e.g. "ecohaven/rock_profiles"
     * @param keyField   JSON field holding the key, e.g. "entity"
     * @param keyCodec   codec for the key
     * @param valueCodec codec for the remaining fields
     */
    public void registerReloader(
            Identifier id,
            String directory,
            String keyField,
            Codec<K> keyCodec,
            MapCodec<V> valueCodec
    ) {
        ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(
                id, new Listener(directory, keyField, keyCodec, valueCodec));
    }

    private void apply(Map<K, Optional<V>> overrides) {
        Map<K, V> merged = new LinkedHashMap<>(defaults);
        overrides.forEach((key, value) -> {
            if (value.isPresent()) {
                merged.put(key, value.get());
            } else {
                merged.remove(key);
            }
        });
        current = Collections.unmodifiableMap(merged);
        if (!overrides.isEmpty()) {
            LOGGER.info("Loaded {} datapack override(s) for {} ({} entries)",
                    overrides.size(), name, merged.size());
        }
        listeners.forEach(Runnable::run);
    }

    private final class Listener extends SimpleJsonResourceReloadListener<Dynamic<?>> {
        private final String keyField;
        private final Codec<K> keyCodec;
        private final MapCodec<V> valueCodec;

        private Listener(String directory, String keyField, Codec<K> keyCodec, MapCodec<V> valueCodec) {
            super(Codec.PASSTHROUGH, FileToIdConverter.json(directory));
            this.keyField = keyField;
            this.keyCodec = keyCodec;
            this.valueCodec = valueCodec;
        }

        @Override
        protected void apply(Map<Identifier, Dynamic<?>> files, ResourceManager manager, ProfilerFiller profiler) {
            Map<K, Optional<V>> overrides = new LinkedHashMap<>();
            Map<K, Identifier> sources = new LinkedHashMap<>();

            for (Map.Entry<Identifier, Dynamic<?>> file : new TreeMap<>(files).entrySet()) {
                Identifier fileId = file.getKey();
                Dynamic<?> json = file.getValue();
                try {
                    K key = keyCodec.parse(json.get(keyField).orElseEmptyMap())
                            .getOrThrow(error -> new IllegalArgumentException(
                                    "missing or invalid \"" + keyField + "\": " + error));

                    Optional<V> value;
                    if (json.get("disabled").asBoolean(false)) {
                        value = Optional.empty();
                    } else {
                        value = Optional.of(valueCodec.codec().parse(json)
                                .getOrThrow(IllegalArgumentException::new));
                    }

                    Identifier previous = sources.put(key, fileId);
                    if (previous != null) {
                        LOGGER.warn("{}: {} overrides {} for the same {}",
                                name, fileId, previous, keyField);
                    }
                    overrides.put(key, value);
                } catch (RuntimeException e) {
                    // Record constructors validate their inputs and throw.
                    LOGGER.error("{}: skipping invalid data file {}: {}", name, fileId, e.getMessage());
                }
            }

            ProfileTable.this.apply(overrides);
        }
    }
}
