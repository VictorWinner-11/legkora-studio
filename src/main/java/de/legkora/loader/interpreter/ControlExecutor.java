package de.legkora.loader.interpreter;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.UUID;

/**
 * Führt Kontroll-Blöcke ({@code type: "control"}) aus: if, repeat, while, setVariable,
 * wait, stop. Rückgabe {@code false} bedeutet „stop“.
 *
 * <p>repeat/while: max. 10.000 Iterationen, dann Warnung + Abbruch.
 * wait: wirft {@link WaitException} → {@link ScriptRunner} plant die Fortsetzung.
 */
public final class ControlExecutor {

    public static final int MAX_ITERATIONS = 10_000;

    private ControlExecutor() {
    }

    public static boolean execute(JsonObject block, ExecutionContext ctx) {
        String control = optString(block, "control");
        if (control == null) {
            throw new LegkoraRuntimeException("Kontroll-Block ohne control");
        }
        switch (control) {
            case "if": {
                boolean condition = ValueEvaluator.bool(ValueEvaluator.evalEl(block.get("condition"), ctx));
                JsonArray branch = condition ? optArray(block, "then") : optArray(block, "else");
                return ScriptRunner.runBody(branch, ctx);
            }
            case "repeat": {
                int times = (int) ValueEvaluator.num(ValueEvaluator.evalEl(block.get("times"), ctx));
                if (times < 0) {
                    times = 0;
                }
                if (times > MAX_ITERATIONS) {
                    warnIterations(ctx, "repeat", times);
                    times = MAX_ITERATIONS;
                }
                JsonArray body = optArray(block, "body");
                for (int i = 0; i < times; i++) {
                    if (!ScriptRunner.runBody(body, ctx)) {
                        return false;
                    }
                    if (ctx.elapsedNanos() > ExecutionContext.MAX_NANOS) {
                        warnTimeLimit(ctx);
                        break;
                    }
                }
                return true;
            }
            case "while": {
                JsonElement conditionEl = block.get("condition");
                JsonArray body = optArray(block, "body");
                int iterations = 0;
                while (ValueEvaluator.bool(ValueEvaluator.evalEl(conditionEl, ctx))) {
                    if (++iterations > MAX_ITERATIONS) {
                        warnIterations(ctx, "while", MAX_ITERATIONS + 1);
                        break;
                    }
                    if (!ScriptRunner.runBody(body, ctx)) {
                        return false;
                    }
                    if (ctx.elapsedNanos() > ExecutionContext.MAX_NANOS) {
                        warnTimeLimit(ctx);
                        break;
                    }
                }
                return true;
            }
            case "setVariable": {
                JsonObject params = block.has("params") && block.get("params").isJsonObject()
                        ? block.getAsJsonObject("params") : new JsonObject();
                String name = optString(params, "name");
                if (name == null) {
                    throw new LegkoraRuntimeException("setVariable ohne params.name");
                }
                Object value = ValueEvaluator.evalEl(params.get("value"), ctx);
                // Scope: global laut Deklaration → null-UUID; sonst Spieler (falls vorhanden)
                UUID uuid = ctx.isGlobalVariable(name) ? null : ctx.playerUuid();
                ctx.variables.set(ctx.entry.id(), uuid, name, value);
                return true;
            }
            case "wait": {
                int ticks = (int) ValueEvaluator.num(ValueEvaluator.evalEl(block.get("ticks"), ctx));
                throw new WaitException(Math.max(1, ticks));
            }
            case "stop":
                return false;
            default:
                throw new LegkoraRuntimeException("Unbekannte Kontrolle: " + control);
        }
    }

    private static void warnIterations(ExecutionContext ctx, String kind, int requested) {
        ScriptRunner.LOGGER.warn("[Legkora:{}] {} mit {} Iterationen abgebrochen (Limit {})",
                ctx.entry.id(), kind, requested, MAX_ITERATIONS);
    }

    private static void warnTimeLimit(ExecutionContext ctx) {
        ScriptRunner.LOGGER.warn("[Legkora:{}] Schleife abgebrochen: Wall-Clock-Limit ({} ms) erreicht",
                ctx.entry.id(), ExecutionContext.MAX_NANOS / 1_000_000);
    }

    private static JsonArray optArray(JsonObject o, String key) {
        if (o == null || !o.has(key) || !o.get(key).isJsonArray()) {
            return new JsonArray();
        }
        return o.getAsJsonArray(key);
    }

    static String optString(JsonObject o, String key) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull() || !o.get(key).isJsonPrimitive()) {
            return null;
        }
        return o.get(key).getAsString();
    }
}
