package de.legkora.loader.interpreter;

import com.google.gson.JsonObject;
import de.legkora.loader.Legkora;
import de.legkora.loader.api.GameAPI;
import de.legkora.loader.api.PlayerRef;
import de.legkora.loader.api.Position;

import java.util.Map;

/**
 * Führt Aktions-Blöcke ({@code type: "action"}) aus. Parameter werden über den
 * {@link ValueEvaluator} ausgewertet; fehlt {@code target}, wird {@code ctx.player} genutzt.
 */
public final class ActionExecutor {

    private ActionExecutor() {
    }

    public static void execute(String action, JsonObject params, ExecutionContext ctx) {
        if (action == null) {
            throw new LegkoraRuntimeException("Aktion ohne Namen");
        }
        GameAPI api = ctx.api;
        switch (action) {
            case "sendMessage" -> {
                String text = strParam(params, params.has("message") ? "message" : "text", ctx);
                PlayerRef target = resolveTarget(params, ctx);
                if (target != null) {
                    api.sendMessage(target, text);
                }
            }
            case "giveItem" -> {
                PlayerRef target = resolveTarget(params, ctx);
                if (target != null) {
                    api.giveItem(target, strParam(params, "item", ctx),
                            (int) numParam(params, "count", ctx, 1));
                }
            }
            case "removeItem" -> {
                PlayerRef target = resolveTarget(params, ctx);
                if (target != null) {
                    api.removeItem(target, strParam(params, "item", ctx),
                            (int) numParam(params, "count", ctx, 1));
                }
            }
            case "placeBlock" -> api.placeBlock(
                    new Position(numParam(params, "x", ctx, 0), numParam(params, "y", ctx, 0),
                            numParam(params, "z", ctx, 0)),
                    strParam(params, "block", ctx));
            case "breakBlock" -> api.breakBlock(
                    new Position(numParam(params, "x", ctx, 0), numParam(params, "y", ctx, 0),
                            numParam(params, "z", ctx, 0)));
            case "teleport" -> {
                PlayerRef target = resolveTarget(params, ctx);
                if (target != null) {
                    api.teleport(target, numParam(params, "x", ctx, 0), numParam(params, "y", ctx, 0),
                            numParam(params, "z", ctx, 0));
                }
            }
            case "playSound" -> {
                PlayerRef target = resolveTarget(params, ctx);
                Position pos = target != null ? api.getPosition(target)
                        : new Position(ctx.x, ctx.y, ctx.z);
                api.playSound(pos, strParam(params, "sound", ctx),
                        (float) numParam(params, "volume", ctx, 1.0),
                        (float) numParam(params, "pitch", ctx, 1.0));
            }
            case "giveEffect" -> {
                PlayerRef target = resolveTarget(params, ctx);
                if (target != null) {
                    api.giveEffect(target, strParam(params, "effect", ctx),
                            (int) numParam(params, "duration", ctx, 1),
                            (int) numParam(params, "amplifier", ctx, 0));
                }
            }
            case "strikeLightning" -> {
                // Ziel: target mit {x,y,z}-Position (getTargetBlockPos) > target als
                // Spielername > x/y/z-Parameter > Kontext-Position
                Position pos = null;
                if (params != null && params.has("target") && !params.get("target").isJsonNull()) {
                    Object t = ValueEvaluator.evalEl(params.get("target"), ctx);
                    if (t instanceof Map<?, ?> m
                            && m.get("x") instanceof Number nx && m.get("y") instanceof Number ny
                            && m.get("z") instanceof Number nz) {
                        pos = new Position(nx.doubleValue(), ny.doubleValue(), nz.doubleValue());
                    } else if (t instanceof String s && !s.isBlank()) {
                        PlayerRef ref = s.equals("@s") || s.equals("@p")
                                ? ctx.player : api.getPlayerByName(s);
                        if (ref != null) {
                            pos = api.getPosition(ref);
                        }
                    }
                }
                if (pos == null && params != null
                        && (params.has("x") || params.has("y") || params.has("z"))) {
                    pos = new Position(numParam(params, "x", ctx, 0),
                            numParam(params, "y", ctx, 0), numParam(params, "z", ctx, 0));
                }
                if (pos == null) {
                    PlayerRef target = resolveTarget(params, ctx);
                    pos = target != null ? api.getPosition(target)
                            : new Position(ctx.x, ctx.y, ctx.z);
                }
                api.strikeLightning(pos);
            }
            case "spawnFirework" -> api.spawnFirework(
                    new Position(numParam(params, "x", ctx, 0), numParam(params, "y", ctx, 0),
                            numParam(params, "z", ctx, 0)));
            case "setHealth" -> {
                PlayerRef target = resolveTarget(params, ctx);
                if (target != null) {
                    api.setHealth(target, numParam(params, params.has("health") ? "health" : "value", ctx, 20));
                }
            }
            case "damage" -> {
                PlayerRef target = resolveTarget(params, ctx);
                if (target != null) {
                    api.damage(target, numParam(params, "amount", ctx, 0));
                }
            }
            case "openInventory" -> {
                PlayerRef target = resolveTarget(params, ctx);
                if (target != null) {
                    api.openInventory(target);
                }
            }
            case "log" -> Legkora.LOGGER.info("[legkora:{}] {}", ctx.entry.id(), strParam(params, params.has("message") ? "message" : "text", ctx));
            default -> throw new LegkoraRuntimeException("Unbekannte Aktion: " + action);
        }
    }

    /**
     * Löst {@code target} auf: Name eines Spielers (String) oder {@code ctx.player},
     * wenn kein Target angegeben ist. Zusätzlich akzeptiert werden {@code "@s"}/{@code "@p"}
     * (Kontext-Spieler).
     */
    private static PlayerRef resolveTarget(JsonObject params, ExecutionContext ctx) {
        if (params != null && params.has("target") && !params.get("target").isJsonNull()) {
            String name = ValueEvaluator.str(ValueEvaluator.evalEl(params.get("target"), ctx));
            if (name.isEmpty() || name.equals("@s") || name.equals("@p")) {
                return ctx.player;
            }
            PlayerRef ref = ctx.api.getPlayerByName(name);
            return ref != null ? ref : ctx.player;
        }
        return ctx.player;
    }

    // ---------- Parameter-Helfer ----------

    private static String strParam(JsonObject params, String key, ExecutionContext ctx) {
        return params == null || !params.has(key)
                ? "" : ValueEvaluator.str(ValueEvaluator.evalEl(params.get(key), ctx));
    }

    private static double numParam(JsonObject params, String key, ExecutionContext ctx, double fallback) {
        if (params == null || !params.has(key) || params.get(key).isJsonNull()) {
            return fallback;
        }
        return ValueEvaluator.num(ValueEvaluator.evalEl(params.get(key), ctx));
    }
}
