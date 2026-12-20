package de.legkora.loader.interpreter;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.legkora.loader.Legkora;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Persistenter Variablenspeicher mit zwei Scopes:
 * <ul>
 *   <li>{@code player} → {@code perPlayer[modId][uuid][name]}</li>
 *   <li>{@code global} → {@code global[modId][name]} (auch für {@code null}-Spieler)</li>
 * </ul>
 * Persistenz: {@code legkora/variables/<modId>.json} -
 * {@code {"global": {"counter": 5}, "players": {"<uuid>": {"punkte": 10}}}}
 */
public final class VariableStorage {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Map<String, Map<UUID, Map<String, Object>>> perPlayer = new HashMap<>();
    private final Map<String, Map<String, Object>> global = new HashMap<>();

    public Object get(String modId, UUID player, String name, Object defaultValue) {
        if (name == null) {
            return defaultValue;
        }
        if (player == null) {
            Map<String, Object> values = global.get(modId);
            return values != null && values.containsKey(name) ? values.get(name) : defaultValue;
        }
        Map<UUID, Map<String, Object>> players = perPlayer.get(modId);
        if (players == null) {
            return defaultValue;
        }
        Map<String, Object> values = players.get(player);
        return values != null && values.containsKey(name) ? values.get(name) : defaultValue;
    }

    public void set(String modId, UUID player, String name, Object value) {
        if (name == null) {
            return;
        }
        if (player == null) {
            global.computeIfAbsent(modId, k -> new HashMap<>()).put(name, value);
        } else {
            perPlayer.computeIfAbsent(modId, k -> new HashMap<>())
                    .computeIfAbsent(player, k -> new HashMap<>())
                    .put(name, value);
        }
    }

    public void clear() {
        perPlayer.clear();
        global.clear();
    }

    // ---------- Persistenz ----------

    public synchronized void saveAll(Path dir) {
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            Legkora.LOGGER.error("[Legkora] Variablen-Ordner konnte nicht angelegt werden: {}", dir, e);
            return;
        }
        java.util.Set<String> allMods = new java.util.LinkedHashSet<>();
        allMods.addAll(global.keySet());
        allMods.addAll(perPlayer.keySet());
        for (String modId : allMods) {
            JsonObject root = new JsonObject();
            root.add("global", toJsonObject(global.get(modId)));
            JsonObject players = new JsonObject();
            Map<UUID, Map<String, Object>> modPlayers = perPlayer.get(modId);
            if (modPlayers != null) {
                for (Map.Entry<UUID, Map<String, Object>> e : modPlayers.entrySet()) {
                    players.add(e.getKey().toString(), toJsonObject(e.getValue()));
                }
            }
            root.add("players", players);
            Path file = dir.resolve(sanitize(modId) + ".json");
            try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(root, w);
            } catch (IOException e) {
                Legkora.LOGGER.warn("[Legkora:{}] Variablen konnten nicht gespeichert werden", modId, e);
            }
        }
    }

    public synchronized void loadAll(Path dir) {
        clear();
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (var stream = Files.list(dir)) {
            stream.filter(p -> p.getFileName().toString().toLowerCase().endsWith(".json"))
                    .forEach(this::loadOne);
        } catch (IOException e) {
            Legkora.LOGGER.warn("[Legkora] Variablen konnten nicht geladen werden: {}", dir, e);
        }
    }

    private void loadOne(Path file) {
        String modId = file.getFileName().toString();
        int idx = modId.lastIndexOf('.');
        if (idx > 0) {
            modId = modId.substring(0, idx);
        }
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonObject root = JsonParser.parseReader(r).getAsJsonObject();
            if (root.has("global") && root.get("global").isJsonObject()) {
                Map<String, Object> values = new HashMap<>();
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("global").entrySet()) {
                    values.put(e.getKey(), jsonValue(e.getValue()));
                }
                if (!values.isEmpty()) {
                    global.put(modId, values);
                }
            }
            if (root.has("players") && root.get("players").isJsonObject()) {
                for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("players").entrySet()) {
                    if (!e.getValue().isJsonObject()) continue;
                    Map<String, Object> values = new HashMap<>();
                    for (Map.Entry<String, JsonElement> ve : e.getValue().getAsJsonObject().entrySet()) {
                        values.put(ve.getKey(), jsonValue(ve.getValue()));
                    }
                    try {
                        perPlayer.computeIfAbsent(modId, k -> new HashMap<>())
                                .put(UUID.fromString(e.getKey()), values);
                    } catch (IllegalArgumentException badUuid) {
                        Legkora.LOGGER.warn("[Legkora:{}] Ungültige UUID in Variablendatei: {}", modId, e.getKey());
                    }
                }
            }
        } catch (Exception e) {
            Legkora.LOGGER.warn("[Legkora:{}] Variablendatei konnte nicht gelesen werden: {}", modId, file, e);
        }
    }

    private static JsonObject toJsonObject(Map<String, Object> values) {
        JsonObject obj = new JsonObject();
        if (values != null) {
            for (Map.Entry<String, Object> e : values.entrySet()) {
                Object v = e.getValue();
                if (v instanceof Number n) {
                    obj.addProperty(e.getKey(), n.doubleValue());
                } else if (v instanceof Boolean b) {
                    obj.addProperty(e.getKey(), b);
                } else if (v != null) {
                    obj.addProperty(e.getKey(), String.valueOf(v));
                }
            }
        }
        return obj;
    }

    private static Object jsonValue(JsonElement el) {
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
            return null;
        }
        var prim = el.getAsJsonPrimitive();
        if (prim.isBoolean()) return prim.getAsBoolean();
        if (prim.isNumber()) return prim.getAsDouble();
        return prim.getAsString();
    }

    private static String sanitize(String id) {
        return id == null ? "" : id.toLowerCase().replaceAll("[^a-z0-9_-]", "_");
    }
}
