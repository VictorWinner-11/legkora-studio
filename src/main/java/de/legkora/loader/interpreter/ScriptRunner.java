package de.legkora.loader.interpreter;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonElement;
import de.legkora.loader.Legkora;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Führt Skript-Body-Arrays aus. <b>Fehlertoleranz ist kritisch:</b>
 * <ul>
 *   <li>Jeder Block läuft in try/catch</li>
 *   <li>{@link WaitException} → {@link Scheduler}.schedule(ctx, body, i+1, ticks), dann return true</li>
 *   <li>{@link LegkoraRuntimeException} → loggen, weitermachen</li>
 *   <li>Beliebige Exception → loggen, weitermachen</li>
 *   <li>Verschachtelungstiefe &gt; 32 → Abbruch mit Warnung</li>
 *   <li>Wall-Clock &gt; 50 ms → Abbruch mit Warnung</li>
 * </ul>
 */
public final class ScriptRunner {

    public static final Logger LOGGER = Legkora.LOGGER;

    private ScriptRunner() {
    }

    /** Führt einen kompletten Body aus (Start bei Index 0). */
    public static boolean runBody(JsonArray body, ExecutionContext ctx) {
        return runBodyFrom(body, 0, ctx);
    }

    /**
     * Führt einen Body ab {@code index} aus (für Scheduler-Fortsetzungen).
     *
     * @return {@code true} = normal fortgesetzt / stop-los beendet,
     *         {@code false} = ein Block hat {@code stop} zurückgegeben
     */
    public static boolean runBodyFrom(JsonArray body, int index, ExecutionContext ctx) {
        if (body == null || body.isEmpty()) {
            return true;
        }
        if (ctx.depth >= ExecutionContext.MAX_DEPTH) {
            LOGGER.warn("[Legkora:{}] Abbruch: Verschachtelungstiefe > {}",
                    ctx.entry.id(), ExecutionContext.MAX_DEPTH);
            return true;
        }
        ctx.depth++;
        try {
            for (int i = Math.max(0, index); i < body.size(); i++) {
                if (ctx.elapsedNanos() > ExecutionContext.MAX_NANOS) {
                    LOGGER.warn("[Legkora:{}] Abbruch: Wall-Clock-Limit ({} ms) erreicht",
                            ctx.entry.id(), ExecutionContext.MAX_NANOS / 1_000_000);
                    return true;
                }
                JsonElement el = body.get(i);
                if (!el.isJsonObject()) {
                    LOGGER.warn("[Legkora:{}] Block #{} ist kein Objekt – übersprungen", ctx.entry.id(), i);
                    continue;
                }
                JsonObject block = el.getAsJsonObject();
                try {
                    boolean cont = runBlock(block, ctx);
                    if (!cont) {
                        return false; // stop
                    }
                } catch (WaitException we) {
                    // Fortsetzung im Scheduler nach den gewarteten Ticks
                    Scheduler.schedule(ctx, body, i + 1, we.ticks);
                    return true;
                } catch (LegkoraRuntimeException e) {
                    LOGGER.warn("[Legkora:{}] Skriptfehler bei Block #{}: {}", ctx.entry.id(), i, e.getMessage());
                } catch (Exception e) {
                    LOGGER.warn("[Legkora:{}] Unerwarteter Fehler bei Block #{}: {}",
                            ctx.entry.id(), i, e.toString());
                }
            }
            return true;
        } finally {
            ctx.depth--;
        }
    }

    /** Führt einen einzelnen Block aus (action oder control). */
    public static boolean runBlock(JsonObject block, ExecutionContext ctx) {
        String type = optString(block, "type");
        switch (type == null ? "" : type) {
            case "action":
                ActionExecutor.execute(optString(block, "action"),
                        block.has("params") && block.get("params").isJsonObject()
                                ? block.getAsJsonObject("params") : new JsonObject(),
                        ctx);
                return true;
            case "control":
                return ControlExecutor.execute(block, ctx);
            default:
                throw new LegkoraRuntimeException("Unbekannter Block-Typ: " + type);
        }
    }

    private static String optString(JsonObject o, String key) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull() || !o.get(key).isJsonPrimitive()) {
            return null;
        }
        return o.get(key).getAsString();
    }
}
