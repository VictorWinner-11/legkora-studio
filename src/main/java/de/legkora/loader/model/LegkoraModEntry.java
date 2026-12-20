package de.legkora.loader.model;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.legkora.loader.Legkora;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ReprÃ¤sentiert eine geladene .legkora-Datei: Metadaten, Config-Felder, Variablen
 * und Zugriff auf die rohen JSON-Daten (fÃ¼r Registry, Interpreter und UI).
 *
 * <p>Config-Persistenz: {@code legkora/config/<modId>.json}
 * <ul>
 *   <li>Fehlt Datei â†’ alle Defaults</li>
 *   <li>Fehlt Key â†’ Default</li>
 *   <li>Unbekannter Key â†’ ignorieren</li>
 *   <li>Wert auÃŸerhalb [min, max] â†’ klemmen</li>
 *   <li>Atomar (.tmp + rename)</li>
 * </ul>
 */
public final class LegkoraModEntry {

    public static final long MAX_FILE_SIZE = 1024L * 1024L; // 1 MB

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Path legkoraFile;
    private final String id;
    private final String name;
    private final String author;
    private final String description;
    private final List<ConfigField> configFields;
    private final Map<String, Object> variableInitials;
    private final Map<String, String> variableScopes;
    private final JsonObject rawJson;

    /** Cache fÃ¼r getConfigValue() â€“ wird von saveConfigValues() invalidiert. */
    private volatile Map<String, Object> configCache;

    private LegkoraModEntry(Path legkoraFile, String id, String name, String author, String description,
                            List<ConfigField> configFields,
                            Map<String, Object> variableInitials, Map<String, String> variableScopes,
                            JsonObject rawJson) {
        this.legkoraFile = legkoraFile;
        this.id = id;
        this.name = name;
        this.author = author;
        this.description = description;
        this.configFields = Collections.unmodifiableList(configFields);
        this.variableInitials = Collections.unmodifiableMap(variableInitials);
        this.variableScopes = Collections.unmodifiableMap(variableScopes);
        this.rawJson = rawJson;
    }

    // ---------- Laden ----------

    public static LegkoraModEntry load(Path file) throws IOException {
        if (Files.size(file) > MAX_FILE_SIZE) {
            throw new IOException("Datei ist grÃ¶ÃŸer als 1 MB");
        }
        String content = Files.readString(file, StandardCharsets.UTF_8);
        JsonElement rootEl = JsonParser.parseString(content);
        if (!rootEl.isJsonObject()) {
            throw new IOException("Datei ist kein JSON-Objekt");
        }
        JsonObject json = rootEl.getAsJsonObject();

        if (!json.has("formatVersion") || json.get("formatVersion").getAsInt() != 1) {
            throw new IOException("formatVersion unbekannt (erwartet: 1)");
        }
        JsonObject meta = json.has("metadata") && json.get("metadata").isJsonObject()
                ? json.getAsJsonObject("metadata") : new JsonObject();

        String id = optString(meta, "id");
        if (id == null || id.isBlank()) {
            id = stripExtension(file.getFileName().toString());
        }
        String name = optString(meta, "name");
        if (name == null || name.isBlank()) name = id;
        String author = optString(meta, "author");
        String description = optString(meta, "description");

        List<ConfigField> fields = parseConfig(json.get("config"));
        Map<String, Object> initials = new HashMap<>();
        Map<String, String> scopes = new HashMap<>();
        parseVariables(json.get("variables"), initials, scopes);

        return new LegkoraModEntry(file, id, name, author == null ? "" : author,
                description == null ? "" : description, fields, initials, scopes, json);
    }

    // ---------- Konfiguration ----------

    public Map<String, Object> loadConfigValues() {
        Map<String, Object> values = new LinkedHashMap<>();
        // 1) Defaults
        for (ConfigField f : configFields) {
            values.put(f.key(), defaultFor(f));
        }
        // 2) Persistierte Werte Ã¼bernehmen
        Path cfg = LegkoraPaths.configFile(id);
        if (Files.exists(cfg)) {
            try (Reader r = Files.newBufferedReader(cfg, StandardCharsets.UTF_8)) {
                JsonObject obj = JsonParser.parseReader(r).getAsJsonObject();
                for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                    ConfigField f = fieldByKey(e.getKey());
                    if (f == null) {
                        continue; // Unbekannter Key â†’ ignorieren
                    }
                    Object v = coerce(f, e.getValue());
                    if (v != null) {
                        values.put(f.key(), v);
                    }
                }
            } catch (Exception ex) {
                Legkora.LOGGER.warn("[Legkora:{}] Konfiguration konnte nicht gelesen werden, nutze Defaults", id, ex);
            }
        }
        return values;
    }

    public void saveConfigValues(Map<String, Object> values) {
        JsonObject obj = new JsonObject();
        for (ConfigField f : configFields) {
            Object v = values.get(f.key());
            if (v == null) {
                v = defaultFor(f);
            }
            if (v instanceof Number n) {
                if (v instanceof Double d && d == Math.floor(d) && !d.isInfinite()) {
                    obj.addProperty(f.key(), d.longValue());
                } else {
                    obj.addProperty(f.key(), n.doubleValue());
                }
            } else if (v instanceof Boolean b) {
                obj.addProperty(f.key(), b);
            } else {
                obj.addProperty(f.key(), String.valueOf(v));
            }
        }
        try {
            LegkoraPaths.configDir(); // sicherstellen
            Path cfg = LegkoraPaths.configFile(id);
            Path tmp = cfg.resolveSibling(cfg.getFileName() + ".tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(obj, w);
            }
            try {
                Files.move(tmp, cfg, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(tmp, cfg, StandardCopyOption.REPLACE_EXISTING);
            }
            configCache = new LinkedHashMap<>(values);
        } catch (IOException e) {
            Legkora.LOGGER.error("[Legkora:{}] Konfiguration konnte nicht gespeichert werden", id, e);
        }
    }

    public Object getConfigValue(String key) {
        if (key == null) {
            return null;
        }
        Map<String, Object> cache = configCache;
        if (cache == null) {
            synchronized (this) {
                if (configCache == null) {
                    configCache = loadConfigValues();
                }
                cache = configCache;
            }
        }
        return cache.get(key);
    }

    // ---------- Variablen ----------

    public boolean isGlobalVariable(String name) {
        return "global".equals(variableScopes.get(name));
    }

    public Object variableInitial(String name) {
        return variableInitials.get(name);
    }

    public Map<String, String> variableScopes() {
        return variableScopes;
    }

    // ---------- Accessoren ----------

    public Path legkoraFile() {
        return legkoraFile;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public String author() {
        return author;
    }

    public String description() {
        return description;
    }

    public List<ConfigField> configFields() {
        return configFields;
    }

    public JsonObject rawJson() {
        return rawJson;
    }

    // ---------- interne Helfer ----------

    private ConfigField fieldByKey(String key) {
        for (ConfigField f : configFields) {
            if (f.key().equals(key)) {
                return f;
            }
        }
        return null;
    }

    private static Object defaultFor(ConfigField f) {
        if (f instanceof ConfigField.NumberField n) return n.defaultValue();
        if (f instanceof ConfigField.BooleanField b) return b.defaultValue();
        if (f instanceof ConfigField.ChoiceField c) return c.defaultValue();
        if (f instanceof ConfigField.StringField s) return s.defaultValue();
        return null;
    }

    /** Wandelt einen gespeicherten JSON-Wert in den Feldtyp um und klemmt ggf. */
    private static Object coerce(ConfigField f, JsonElement el) {
        if (el == null || el.isJsonNull()) {
            return defaultFor(f);
        }
        if (f instanceof ConfigField.NumberField n) {
            double v;
            try {
                v = el.getAsDouble();
            } catch (Exception e) {
                return n.defaultValue();
            }
            return n.clamp(v);
        }
        if (f instanceof ConfigField.BooleanField) {
            if (el.isJsonPrimitive()) {
                return el.getAsBoolean();
            }
            return defaultFor(f);
        }
        if (f instanceof ConfigField.ChoiceField c) {
            String s = el.isJsonPrimitive() ? el.getAsString() : null;
            for (ConfigField.ChoiceField.Option o : c.options()) {
                if (o.value().equals(s)) {
                    return s;
                }
            }
            return c.defaultValue();
        }
        if (f instanceof ConfigField.StringField s) {
            return s.clamp(el.isJsonPrimitive() ? el.getAsString() : "");
        }
        return defaultFor(f);
    }

    private static List<ConfigField> parseConfig(JsonElement configEl) {
        List<ConfigField> fields = new ArrayList<>();
        if (configEl == null || !configEl.isJsonArray()) {
            return fields;
        }
        for (JsonElement el : configEl.getAsJsonArray()) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject o = el.getAsJsonObject();
            String type = optString(o, "type");
            String key = optString(o, "key");
            String label = optString(o, "label");
            String tooltip = optString(o, "tooltip");
            if (key == null || label == null) {
                continue;
            }
            switch (type == null ? "" : type) {
                case "number" -> {
                    double def = optDouble(o, "default", 0);
                    double min = optDouble(o, "min", -Double.MAX_VALUE);
                    double max = optDouble(o, "max", Double.MAX_VALUE);
                    double step = optDouble(o, "step", 1);
                    fields.add(new ConfigField.NumberField(key, label, def, min, max, step, tooltip));
                }
                case "boolean" -> {
                    boolean def = o.has("default") && o.get("default").isJsonPrimitive() && o.get("default").getAsBoolean();
                    fields.add(new ConfigField.BooleanField(key, label, def, tooltip));
                }
                case "choice" -> {
                    String def = optString(o, "default");
                    List<ConfigField.ChoiceField.Option> options = new ArrayList<>();
                    if (o.has("options") && o.get("options").isJsonArray()) {
                        for (JsonElement oe : o.getAsJsonArray("options")) {
                            if (!oe.isJsonObject()) continue;
                            JsonObject oo = oe.getAsJsonObject();
                            String value = optString(oo, "value");
                            if (value == null) continue;
                            options.add(new ConfigField.ChoiceField.Option(value,
                                    optString(oo, "label") == null ? value : optString(oo, "label")));
                        }
                    }
                    fields.add(new ConfigField.ChoiceField(key, label, def, options, tooltip));
                }
                case "string" -> {
                    String def = optString(o, "default") == null ? "" : optString(o, "default");
                    int maxLength = (int) optDouble(o, "maxLength", 0);
                    fields.add(new ConfigField.StringField(key, label, def, maxLength, tooltip));
                }
                default -> Legkora.LOGGER.warn("[Legkora] Unbekannter Config-Feldtyp '{}' bei key '{}'", type, key);
            }
        }
        return fields;
    }

    private static void parseVariables(JsonElement variablesEl, Map<String, Object> initials, Map<String, String> scopes) {
        if (variablesEl == null || !variablesEl.isJsonArray()) {
            return;
        }
        for (JsonElement el : variablesEl.getAsJsonArray()) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject v = el.getAsJsonObject();
            String name = optString(v, "name");
            if (name == null) {
                continue;
            }
            String scope = optString(v, "scope");
            scopes.put(name, scope == null ? "player" : scope);
            initials.put(name, literalValue(v.get("initial")));
        }
    }

    private static Object literalValue(JsonElement el) {
        if (el == null || el.isJsonNull()) {
            return 0.0;
        }
        if (el.isJsonPrimitive()) {
            var prim = el.getAsJsonPrimitive();
            if (prim.isBoolean()) return prim.getAsBoolean();
            if (prim.isNumber()) return prim.getAsDouble();
            return prim.getAsString();
        }
        return 0.0;
    }

    private static String stripExtension(String fileName) {
        int idx = fileName.lastIndexOf('.');
        return idx < 0 ? fileName : fileName.substring(0, idx);
    }

    static String optString(JsonObject o, String key) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull() || !o.get(key).isJsonPrimitive()) {
            return null;
        }
        return o.get(key).getAsString();
    }

    static double optDouble(JsonObject o, String key, double fallback) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull()) {
            return fallback;
        }
        try {
            return o.get(key).getAsDouble();
        } catch (Exception e) {
            return fallback;
        }
    }
}
