package de.legkora.loader.registry;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.legkora.loader.Legkora;
import de.legkora.loader.interpreter.EventDispatcher;
import de.legkora.loader.interpreter.VariableStorage;
import de.legkora.loader.model.LegkoraModEntry;
import de.legkora.loader.validator.LegkoraValidator;
import de.legkora.loader.util.LegkoraPaths;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Scannt {@code legkora/*.legkora} (max. 1 MB pro Datei), parst, validiert und
 * lädt die Mods. Fehlerhafte Mods landen in {@link #failed()} und werden nicht geladen.
 */
public final class LegkoraModRegistry {

    private final Path legkoraDir;
    private final Map<String, LegkoraModEntry> loaded = new LinkedHashMap<>();
    private final Map<String, List<LegkoraValidator.Issue>> failed = new LinkedHashMap<>();
    private final EventDispatcher dispatcher;
    private final VariableStorage variables = new VariableStorage();

    /** Cache von enabled.json; null = Datei fehlt/leer = alle aktiv. */
    private Set<String> enabledCache;
    private boolean enabledCacheLoaded;

    public LegkoraModRegistry(Path legkoraDir) {
        this.legkoraDir = legkoraDir;
        this.dispatcher = new EventDispatcher(this);
    }

    // ---------- Laden / Reload ----------

    public synchronized void reload() {
        loaded.clear();
        failed.clear();
        invalidateEnabledCache();
        try {
            Files.createDirectories(legkoraDir);
            try (Stream<Path> stream = Files.list(legkoraDir)) {
                stream.filter(p -> Files.isRegularFile(p)
                                && p.getFileName().toString().toLowerCase().endsWith(".legkora"))
                        .sorted((a, b) -> a.getFileName().toString().compareToIgnoreCase(b.getFileName().toString()))
                        .forEach(this::loadOne);
            }
        } catch (IOException e) {
            Legkora.LOGGER.error("[Legkora] legkora-Ordner konnte nicht gelesen werden: {}", legkoraDir, e);
        }
        dispatcher.clear();
        for (LegkoraModEntry entry : loaded.values()) {
            dispatcher.register(entry);
        }
        Legkora.LOGGER.info("[Legkora] {} Mod(s) geladen, {} fehlerhaft", loaded.size(), failed.size());
    }

    public synchronized void reloadOne(String id) {
        if (id == null) {
            return;
        }
        loaded.remove(id);
        failed.remove(id);
        Path file = legkoraDir.resolve(id + ".legkora");
        if (Files.exists(file)) {
            loadOne(file);
        }
        // Dispatcher für diesen Mod auffrischen
        dispatcher.unregister(id);
        LegkoraModEntry entry = loaded.get(id);
        if (entry != null) {
            dispatcher.register(entry);
        }
    }

    private void loadOne(Path file) {
        try {
            LegkoraModEntry entry = LegkoraModEntry.load(file);
            List<LegkoraValidator.Issue> issues = LegkoraValidator.validate(entry.rawJson());
            List<LegkoraValidator.Issue> errors = issues.stream()
                    .filter(i -> i.severity() == LegkoraValidator.Issue.Severity.ERROR).toList();
            if (!errors.isEmpty()) {
                failed.put(entry.id(), issues);
                Legkora.LOGGER.warn("[Legkora:{}] Mod nicht geladen ({} Fehler): {}",
                        entry.id(), errors.size(), errors.get(0).message());
                return;
            }
            issues.stream()
                    .filter(i -> i.severity() == LegkoraValidator.Issue.Severity.WARNING)
                    .forEach(w -> Legkora.LOGGER.warn("[Legkora:{}] Warnung ({}): {}", entry.id(), w.path(), w.message()));
            loaded.put(entry.id(), entry);
        } catch (Exception e) {
            String name = file.getFileName().toString();
            failed.put(name, List.of(new LegkoraValidator.Issue(
                    LegkoraValidator.Issue.Severity.ERROR, "datei", e.getMessage() == null ? e.toString() : e.getMessage())));
            Legkora.LOGGER.warn("[Legkora] Datei konnte nicht geladen werden: {} ({})", name, e.getMessage());
        }
    }

    // ---------- Aktivierung ----------

    public synchronized boolean isEnabled(String id) {
        Set<String> enabled = readEnabled();
        return enabled == null || enabled.contains(id);
    }

    public synchronized void setEnabled(String id, boolean enabled) {
        Set<String> current = readEnabled();
        if (current == null) {
            // Datei fehlt/leer → alle aktiv. Beim Deaktivieren explizite Liste bauen.
            current = new LinkedHashSet<>();
            if (!enabled) {
                for (String loadedId : loaded.keySet()) {
                    if (!loadedId.equals(id)) {
                        current.add(loadedId);
                    }
                }
            }
        } else if (enabled) {
            current.add(id);
        } else {
            current.remove(id);
        }
        writeEnabled(current);
        enabledCache = current;
        enabledCacheLoaded = true;
    }

    private Set<String> readEnabled() {
        if (enabledCacheLoaded) {
            return enabledCache;
        }
        enabledCacheLoaded = true;
        Path file = LegkoraPaths.enabledFile();
        if (!Files.exists(file)) {
            enabledCache = null;
            return null;
        }
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonObject obj = JsonParser.parseReader(r).getAsJsonObject();
            Set<String> set = new LinkedHashSet<>();
            if (obj.has("enabled") && obj.get("enabled").isJsonArray()) {
                JsonArray arr = obj.getAsJsonArray("enabled");
                for (JsonElement el : arr) {
                    if (el.isJsonPrimitive()) {
                        set.add(el.getAsString());
                    }
                }
            }
            // Leere Liste = alle aktiv
            enabledCache = set.isEmpty() ? null : set;
        } catch (Exception e) {
            Legkora.LOGGER.warn("[Legkora] enabled.json konnte nicht gelesen werden – alle Mods aktiv", e);
            enabledCache = null;
        }
        return enabledCache;
    }

    private void writeEnabled(Set<String> ids) {
        try {
            LegkoraPaths.configDir();
            Path file = LegkoraPaths.enabledFile();
            JsonObject obj = new JsonObject();
            JsonArray arr = new JsonArray();
            for (String s : ids) {
                arr.add(s);
            }
            obj.add("enabled", arr);
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(obj, w);
            }
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            Legkora.LOGGER.error("[Legkora] enabled.json konnte nicht gespeichert werden", e);
        }
    }

    private void invalidateEnabledCache() {
        enabledCache = null;
        enabledCacheLoaded = false;
    }

    // ---------- Accessoren ----------

    public synchronized List<LegkoraModEntry> loaded() {
        return List.copyOf(loaded.values());
    }

    public synchronized LegkoraModEntry get(String id) {
        return id == null ? null : loaded.get(id);
    }

    public synchronized Map<String, List<LegkoraValidator.Issue>> failed() {
        return Collections.unmodifiableMap(failed);
    }

    public EventDispatcher dispatcher() {
        return dispatcher;
    }

    public VariableStorage variables() {
        return variables;
    }

    public Path legkoraDir() {
        return legkoraDir;
    }
}
