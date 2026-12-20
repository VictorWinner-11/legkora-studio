package de.legkora.loader.validator;

import com.google.gson.JsonArray;
import java.util.Map;
import com.google.gson.JsonElement;
import java.util.Map;
import com.google.gson.JsonObject;
import java.util.Map;
import de.legkora.loader.interpreter.EventDispatcher;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Prüft eine .legkora-Datei (JSON) auf strukturelle Fehler:
 *
 * <p>ERROR: metadata.id fehlt/ungültig; config.key doppelt; config.default außerhalb
 * [min, max]; choice.default nicht in options; scripts[].trigger unbekannt;
 * scripts[].id doppelt; action/control/kind unbekannt.
 * <br>WARNING: config.key-Referenz nicht existent; variable.name nicht deklariert.
 */
public final class LegkoraValidator {

    public static final int FORMAT_VERSION = 1;
    public static final int MAX_ID_LENGTH = 32;

    private static final Set<String> KNOWN_TRIGGERS = Set.of(
            EventDispatcher.TRIGGER_PLAYER_JOIN, EventDispatcher.TRIGGER_PLAYER_LEAVE,
            EventDispatcher.TRIGGER_PLAYER_DEATH, EventDispatcher.TRIGGER_BLOCK_BREAK,
            EventDispatcher.TRIGGER_BLOCK_PLACE, EventDispatcher.TRIGGER_RIGHT_CLICK,
            EventDispatcher.TRIGGER_ITEM_USE, EventDispatcher.TRIGGER_CHAT,
            EventDispatcher.TRIGGER_TICK, EventDispatcher.TRIGGER_DAMAGE_TAKEN);

    private static final Set<String> KNOWN_ACTIONS = Set.of(
            "sendMessage", "giveItem", "removeItem", "placeBlock", "breakBlock",
            "teleport", "playSound", "giveEffect", "strikeLightning", "spawnFirework",
            "setHealth", "damage", "openInventory", "log");

    private static final Set<String> KNOWN_CONTROLS = Set.of(
            "if", "repeat", "while", "setVariable", "wait", "stop");

    private static final Set<String> KNOWN_KINDS = Set.of(
            "literal", "variable", "config", "playerProperty", "worldProperty",
            "random", "math", "compare", "logic", "call");

    private static final Set<String> KNOWN_PLAYER_PROPERTIES = Set.of(
            "health", "name", "x", "y", "z", "foodLevel", "gamemode");

    private static final Set<String> KNOWN_WORLD_PROPERTIES = Set.of("time", "weather", "dimension");

    private LegkoraValidator() {
    }

    public record Issue(Severity severity, String path, String message) {
        public enum Severity { ERROR, WARNING, INFO }

        @Override
        public String toString() {
            return "[" + severity + "] " + path + ": " + message;
        }
    }

    public static List<Issue> validate(JsonObject legkora) {
        List<Issue> issues = new ArrayList<>();
        if (legkora == null) {
            issues.add(new Issue(Issue.Severity.ERROR, "/", "Datei ist kein JSON-Objekt"));
            return issues;
        }
        validateFormatVersion(legkora, issues);
        validateMetadata(legkora, issues);

        Set<String> configKeys = collectConfigKeys(legkora, issues);
        Set<String> variableNames = collectVariableNames(legkora);

        validateConfig(legkora, configKeys, variableNames, issues);
        validateScripts(legkora, configKeys, variableNames, issues);
        return issues;
    }

    // ---------- Top-Level ----------

    private static void validateFormatVersion(JsonObject root, List<Issue> issues) {
        if (!root.has("formatVersion") || !root.get("formatVersion").isJsonPrimitive()) {
            issues.add(new Issue(Issue.Severity.ERROR, "formatVersion", "formatVersion fehlt"));
            return;
        }
        try {
            int v = root.get("formatVersion").getAsInt();
            if (v != FORMAT_VERSION) {
                issues.add(new Issue(Issue.Severity.ERROR, "formatVersion",
                        "Unbekannte formatVersion " + v + " (erwartet: " + FORMAT_VERSION + ")"));
            }
        } catch (NumberFormatException e) {
            issues.add(new Issue(Issue.Severity.ERROR, "formatVersion", "formatVersion ist keine Zahl"));
        }
    }

    private static void validateMetadata(JsonObject root, List<Issue> issues) {
        if (!root.has("metadata") || !root.get("metadata").isJsonObject()) {
            issues.add(new Issue(Issue.Severity.ERROR, "metadata", "metadata fehlt"));
            return;
        }
        JsonObject meta = root.getAsJsonObject("metadata");
        if (!meta.has("id") || !meta.get("id").isJsonPrimitive()) {
            issues.add(new Issue(Issue.Severity.ERROR, "metadata.id", "id fehlt"));
        } else {
            String id = meta.get("id").getAsString();
            if (id.isBlank()) {
                issues.add(new Issue(Issue.Severity.ERROR, "metadata.id", "id ist leer"));
            } else if (!id.matches("[a-z0-9_]+")) {
                issues.add(new Issue(Issue.Severity.ERROR, "metadata.id",
                        "id enthält ungültige Zeichen (erlaubt: a-z, 0-9, _): " + id));
            } else if (id.length() > MAX_ID_LENGTH) {
                issues.add(new Issue(Issue.Severity.ERROR, "metadata.id",
                        "id länger als " + MAX_ID_LENGTH + " Zeichen: " + id));
            }
        }
        if (!meta.has("name") || !meta.get("name").isJsonPrimitive()) {
            issues.add(new Issue(Issue.Severity.WARNING, "metadata.name", "name fehlt"));
        }
    }

    // ---------- Config & Variablen ----------

    private static Set<String> collectConfigKeys(JsonObject root, List<Issue> issues) {
        Set<String> keys = new HashSet<>();
        Set<String> duplicates = new HashSet<>();
        if (!root.has("config") || !root.get("config").isJsonArray()) {
            return keys;
        }
        int index = 0;
        for (JsonElement el : root.getAsJsonArray("config")) {
            index++;
            if (!el.isJsonObject()) {
                issues.add(new Issue(Issue.Severity.ERROR, "config[" + index + "]", "Feld ist kein Objekt"));
                continue;
            }
            JsonObject field = el.getAsJsonObject();
            String key = str(field, "key");
            if (key == null) {
                issues.add(new Issue(Issue.Severity.ERROR, "config[" + index + "]", "key fehlt"));
                continue;
            }
            if (!keys.add(key)) {
                duplicates.add(key);
            }
        }
        for (String dup : duplicates) {
            issues.add(new Issue(Issue.Severity.ERROR, "config", "config.key doppelt: " + dup));
        }
        return keys;
    }

    private static Set<String> collectVariableNames(JsonObject root) {
        Set<String> names = new HashSet<>();
        if (!root.has("variables") || !root.get("variables").isJsonArray()) {
            return names;
        }
        for (JsonElement el : root.getAsJsonArray("variables")) {
            if (el.isJsonObject()) {
                String name = str(el.getAsJsonObject(), "name");
                if (name != null) {
                    names.add(name);
                }
            }
        }
        return names;
    }

    private static void validateConfig(JsonObject root, Set<String> configKeys,
                                       Set<String> variableNames, List<Issue> issues) {
        if (!root.has("config") || !root.get("config").isJsonArray()) {
            return;
        }
        int index = 0;
        for (JsonElement el : root.getAsJsonArray("config")) {
            index++;
            if (!el.isJsonObject()) continue;
            JsonObject field = el.getAsJsonObject();
            String key = str(field, "key");
            String type = str(field, "type");
            String path = key != null ? "config[" + key + "]" : "config[" + index + "]";
            switch (type == null ? "" : type) {
                case "number" -> {
                    double def = dbl(field, "default", 0);
                    if (field.has("min") && field.has("max")) {
                        double min = field.get("min").getAsDouble();
                        double max = field.get("max").getAsDouble();
                        if (def < Math.min(min, max) || def > Math.max(min, max)) {
                            issues.add(new Issue(Issue.Severity.ERROR, path,
                                    "default außerhalb [min, max]: " + def + " ∉ [" + min + ", " + max + "]"));
                        }
                    }
                }
                case "choice" -> {
                    String def = str(field, "default");
                    if (def != null) {
                        boolean found = false;
                        if (field.has("options") && field.get("options").isJsonArray()) {
                            for (JsonElement oe : field.getAsJsonArray("options")) {
                                if (oe.isJsonObject() && def.equals(str(oe.getAsJsonObject(), "value"))) {
                                    found = true;
                                    break;
                                }
                            }
                        }
                        if (!found) {
                            issues.add(new Issue(Issue.Severity.ERROR, path,
                                    "choice.default '" + def + "' nicht in options"));
                        }
                    }
                }
                case "boolean", "string" -> { /* keine Zusatzregeln */ }
                case "" -> issues.add(new Issue(Issue.Severity.ERROR, path, "type fehlt"));
                default -> issues.add(new Issue(Issue.Severity.ERROR, path, "Unbekannter Feldtyp: " + type));
            }
            // Tooltip / Ausdrücke prüfen
            validateValues(field, configKeys, variableNames, issues, path);
        }
    }

    // ---------- Skripte ----------

    private static void validateScripts(JsonObject root, Set<String> configKeys,
                                        Set<String> variableNames, List<Issue> issues) {
        if (!root.has("scripts") || !root.get("scripts").isJsonArray()) {
            return;
        }
        Set<String> scriptIds = new HashSet<>();
        int index = 0;
        for (JsonElement el : root.getAsJsonArray("scripts")) {
            index++;
            String path = "scripts[" + index + "]";
            if (!el.isJsonObject()) {
                issues.add(new Issue(Issue.Severity.ERROR, path, "Skript ist kein Objekt"));
                continue;
            }
            JsonObject script = el.getAsJsonObject();
            String id = str(script, "id");
            if (id == null) {
                issues.add(new Issue(Issue.Severity.ERROR, path + ".id", "Skript-id fehlt"));
            } else if (!scriptIds.add(id)) {
                issues.add(new Issue(Issue.Severity.ERROR, path + ".id", "Skript-id doppelt: " + id));
            }
            String trigger = str(script, "trigger");
            if (trigger == null || !KNOWN_TRIGGERS.contains(trigger)) {
                issues.add(new Issue(Issue.Severity.ERROR, path + ".trigger",
                        "Unbekannter Trigger: " + trigger));
            }
            if (script.has("body")) {
                if (script.get("body").isJsonArray()) {
                    validateBody(script.getAsJsonArray("body"), configKeys, variableNames, issues,
                            path + ".body", 0);
                } else {
                    issues.add(new Issue(Issue.Severity.ERROR, path + ".body", "body ist kein Array"));
                }
            }
        }
    }

    private static void validateBody(JsonArray body, Set<String> configKeys, Set<String> variableNames,
                                     List<Issue> issues, String path, int depth) {
        if (depth > 32) {
            issues.add(new Issue(Issue.Severity.WARNING, path, "Verschachtelung tiefer als 32 – wird zur Laufzeit abgebrochen"));
            return;
        }
        int index = 0;
        for (JsonElement el : body) {
            index++;
            String blockPath = path + "[" + index + "]";
            if (!el.isJsonObject()) {
                issues.add(new Issue(Issue.Severity.ERROR, blockPath, "Block ist kein Objekt"));
                continue;
            }
            JsonObject block = el.getAsJsonObject();
            String type = str(block, "type");
            switch (type == null ? "" : type) {
                case "action" -> {
                    String action = str(block, "action");
                    if (action == null || !KNOWN_ACTIONS.contains(action)) {
                        issues.add(new Issue(Issue.Severity.ERROR, blockPath, "Unbekannte Aktion: " + action));
                    }
                    if (block.has("params") && block.get("params").isJsonObject()) {
                        validateValues(block.getAsJsonObject("params"), configKeys, variableNames,
                                issues, blockPath + ".params");
                    }
                }
                case "control" -> {
                    String control = str(block, "control");
                    if (control == null || !KNOWN_CONTROLS.contains(control)) {
                        issues.add(new Issue(Issue.Severity.ERROR, blockPath, "Unbekannte Kontrolle: " + control));
                        continue;
                    }
                    switch (control) {
                        case "if" -> {
                            validateValueEl(block.get("condition"), configKeys, variableNames, issues,
                                    blockPath + ".condition");
                            if (block.has("then")) {
                                requireArray(block, "then", issues, blockPath);
                                if (block.get("then").isJsonArray()) {
                                    validateBody(block.getAsJsonArray("then"), configKeys, variableNames,
                                            issues, blockPath + ".then", depth + 1);
                                }
                            }
                            if (block.has("else") && block.get("else").isJsonArray()) {
                                validateBody(block.getAsJsonArray("else"), configKeys, variableNames,
                                        issues, blockPath + ".else", depth + 1);
                            }
                        }
                        case "repeat", "while" -> {
                            JsonElement cond = control.equals("while") ? block.get("condition") : block.get("times");
                            validateValueEl(cond, configKeys, variableNames, issues,
                                    blockPath + (control.equals("while") ? ".condition" : ".times"));
                            if (block.has("body")) {
                                requireArray(block, "body", issues, blockPath);
                                if (block.get("body").isJsonArray()) {
                                    validateBody(block.getAsJsonArray("body"), configKeys, variableNames,
                                            issues, blockPath + ".body", depth + 1);
                                }
                            }
                        }
                        case "setVariable" -> {
                            if (!block.has("params") || !block.get("params").isJsonObject()) {
                                issues.add(new Issue(Issue.Severity.ERROR, blockPath + ".params",
                                        "setVariable benötigt params"));
                            } else {
                                JsonObject params = block.getAsJsonObject("params");
                                if (str(params, "name") == null) {
                                    issues.add(new Issue(Issue.Severity.ERROR, blockPath + ".params.name",
                                            "params.name fehlt"));
                                } else if (!variableNames.contains(str(params, "name"))) {
                                    issues.add(new Issue(Issue.Severity.WARNING, blockPath + ".params.name",
                                            "Variable '" + str(params, "name") + "' nicht deklariert"));
                                }
                                validateValueEl(params.get("value"), configKeys, variableNames, issues,
                                        blockPath + ".params.value");
                            }
                        }
                        case "wait" ->
                                validateValueEl(block.get("ticks"), configKeys, variableNames, issues,
                                        blockPath + ".ticks");
                        default -> { /* stop */ }
                    }
                }
                case "" -> issues.add(new Issue(Issue.Severity.ERROR, blockPath, "type fehlt"));
                default -> issues.add(new Issue(Issue.Severity.ERROR, blockPath, "Unbekannter Block-Typ: " + type));
            }
        }
    }

    // ---------- Wert-Blöcke ----------

    private static void validateValues(JsonObject holder, Set<String> configKeys,
                                       Set<String> variableNames, List<Issue> issues, String path) {
        for (Map.Entry<String, JsonElement> e : holder.entrySet()) {
            validateValueEl(e.getValue(), configKeys, variableNames, issues, path + "." + e.getKey());
        }
    }

    private static void validateValueEl(JsonElement el, Set<String> configKeys, Set<String> variableNames,
                                        List<Issue> issues, String path) {
        if (el == null || el.isJsonPrimitive() || el.isJsonNull()) {
            return;
        }
        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            String kind = str(obj, "kind");
            if (kind != null) {
                validateValue(obj, kind, configKeys, variableNames, issues, path);
                return;
            }
            // Normales Objekt (z. B. params-Unterelemente) rekursiv prüfen
            for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                validateValueEl(e.getValue(), configKeys, variableNames, issues, path + "." + e.getKey());
            }
            return;
        }
        if (el.isJsonArray()) {
            int i = 0;
            for (JsonElement child : el.getAsJsonArray()) {
                validateValueEl(child, configKeys, variableNames, issues, path + "[" + ++i + "]");
            }
        }
    }

    private static void validateValue(JsonObject expr, String kind, Set<String> configKeys,
                                      Set<String> variableNames, List<Issue> issues, String path) {
        switch (kind) {
            case "config" -> {
                String key = str(expr, "key");
                if (key == null) {
                    issues.add(new Issue(Issue.Severity.ERROR, path, "config-Wert ohne key"));
                } else if (!configKeys.contains(key)) {
                    issues.add(new Issue(Issue.Severity.WARNING, path,
                            "config.key-Referenz '" + key + "' existiert nicht"));
                }
            }
            case "variable" -> {
                String name = str(expr, "name");
                if (name == null) {
                    issues.add(new Issue(Issue.Severity.ERROR, path, "variable-Wert ohne name"));
                } else if (!variableNames.contains(name)) {
                    issues.add(new Issue(Issue.Severity.WARNING, path,
                            "Variable '" + name + "' nicht deklariert"));
                }
            }
            case "playerProperty" -> {
                String property = str(expr, "property");
                if (property == null || !KNOWN_PLAYER_PROPERTIES.contains(property)) {
                    issues.add(new Issue(Issue.Severity.ERROR, path,
                            "Unbekannte Spieler-Eigenschaft: " + property));
                }
            }
            case "worldProperty" -> {
                String property = str(expr, "property");
                if (property == null || !KNOWN_WORLD_PROPERTIES.contains(property)) {
                    issues.add(new Issue(Issue.Severity.ERROR, path,
                            "Unbekannte Welt-Eigenschaft: " + property));
                }
            }
            case "math" -> {
                String op = str(expr, "op");
                if (op == null || !Set.of("+", "-", "*", "/", "%", "add", "sub", "mul", "div", "mod").contains(op)) {
                    issues.add(new Issue(Issue.Severity.ERROR, path, "Unbekannter Mathe-Operator: " + op));
                }
                validateValueEl(expr.get("left"), configKeys, variableNames, issues, path + ".left");
                validateValueEl(expr.get("right"), configKeys, variableNames, issues, path + ".right");
            }
            case "compare" -> {
                String op = str(expr, "op");
                if (op == null || !Set.of("==", "!=", "<", "<=", ">", ">=", "eq", "neq", "lt", "lte", "gt", "gte").contains(op)) {
                    issues.add(new Issue(Issue.Severity.ERROR, path, "Unbekannter Vergleichs-Operator: " + op));
                }
                validateValueEl(expr.get("left"), configKeys, variableNames, issues, path + ".left");
                validateValueEl(expr.get("right"), configKeys, variableNames, issues, path + ".right");
            }
            case "logic" -> {
                String op = str(expr, "op");
                if (op == null || !Set.of("and", "or", "not").contains(op)) {
                    issues.add(new Issue(Issue.Severity.ERROR, path, "Unbekannter Logik-Operator: " + op));
                }
                validateValueEl(expr.get("left"), configKeys, variableNames, issues, path + ".left");
                validateValueEl(expr.get("right"), configKeys, variableNames, issues, path + ".right");
            }
            case "call" -> {
                String fn = str(expr, "function");
                if (fn == null || !Set.of("getBlockAt", "getTargetBlock", "getTargetBlockPos", "getPlayerByName",
                        "getOnlinePlayers", "getItemInHand").contains(fn)) {
                    issues.add(new Issue(Issue.Severity.ERROR, path, "Unbekannte Funktion: " + fn));
                }
            }
            case "literal", "random" -> { /* beliebig; random: min/max sind Werte */ }
            case "" -> issues.add(new Issue(Issue.Severity.ERROR, path, "kind fehlt"));
            default -> issues.add(new Issue(Issue.Severity.ERROR, path, "Unbekannter Wert-Typ (kind): " + kind));
        }
    }

    // ---------- Helfer ----------

    private static void requireArray(JsonObject block, String key, List<Issue> issues, String path) {
        if (!block.get(key).isJsonArray()) {
            issues.add(new Issue(Issue.Severity.ERROR, path + "." + key, key + " ist kein Array"));
        }
    }

    private static String str(JsonObject o, String key) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull() || !o.get(key).isJsonPrimitive()) {
            return null;
        }
        return o.get(key).getAsString();
    }

    private static double dbl(JsonObject o, String key, double fallback) {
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
