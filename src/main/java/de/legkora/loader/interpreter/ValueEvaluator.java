package de.legkora.loader.interpreter;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * Wertet Wert-Blöcke ({@code kind}) aus: literal, variable, config, playerProperty,
 * worldProperty, random, math, compare, logic, call.
 *
 * <p>Toleranzregeln laut Spezifikation: {@code math} mit "+" und String-Operand →
 * Konkatenation; Division durch 0 → 0.0; {@code num()} toleriert String-Zahlen;
 * {@code bool()} toleriert "true"/"1"; unbekannter kind → {@link LegkoraRuntimeException}.
 */
public final class ValueEvaluator {

    private ValueEvaluator() {
    }

    /** Haupt-Einstieg: wertet einen Ausdruck ({@code {"kind": ...}}) aus. */
    public static Object evaluate(JsonObject expr, ExecutionContext ctx) {
        if (expr == null) {
            throw new LegkoraRuntimeException("Ausdruck fehlt");
        }
        String kind = optString(expr, "kind");
        if (kind == null) {
            throw new LegkoraRuntimeException("Ausdruck ohne kind");
        }
        switch (kind) {
            case "literal": {
                JsonElement v = expr.get("value");
                if (v == null || v.isJsonNull()) return null;
                if (v.isJsonPrimitive()) {
                    var prim = v.getAsJsonPrimitive();
                    if (prim.isBoolean()) return prim.getAsBoolean();
                    if (prim.isNumber()) return prim.getAsDouble();
                    return prim.getAsString();
                }
                return null;
            }
            case "variable": {
                String name = optString(expr, "name");
                Object initial = ctx.entry == null ? null : ctx.entry.variableInitial(name);
                return ctx.variables.get(ctx.entry.id(), ctx.playerUuid(), name, initial == null ? 0.0 : initial);
            }
            case "config": {
                String key = optString(expr, "key");
                return ctx.entry == null ? null : ctx.entry.getConfigValue(key);
            }
            case "playerProperty":
                return playerProperty(optString(expr, "property"), ctx);
            case "worldProperty":
                return worldProperty(optString(expr, "property"), ctx);
            case "random": {
                double min = num(evalEl(expr.get("min"), ctx));
                double max = num(evalEl(expr.get("max"), ctx));
                if (max < min) {
                    double t = min;
                    min = max;
                    max = t;
                }
                return min + Math.random() * (max - min);
            }
            case "math":
                return math(optString(expr, "op"), expr.get("left"), expr.get("right"), ctx);
            case "compare":
                return compare(optString(expr, "op"), expr.get("left"), expr.get("right"), ctx);
            case "logic":
                return logic(optString(expr, "op"), expr.get("left"), expr.get("right"), ctx);
            case "call":
                return ctx.api.callFunction(optString(expr, "function"),
                        expr.has("params") && expr.get("params").isJsonObject()
                                ? expr.getAsJsonObject("params") : new JsonObject(), ctx);
            default:
                throw new LegkoraRuntimeException("Unbekannter Wert-Typ: " + kind);
        }
    }

    /**
     * Wertet ein JSON-Element aus: Objekt → {@link #evaluate}, Primitive → Literal-Wert,
     * fehlend → {@code null}.
     */
    public static Object evalEl(JsonElement el, ExecutionContext ctx) {
        if (el == null || el.isJsonNull()) {
            return null;
        }
        if (el.isJsonObject()) {
            return evaluate(el.getAsJsonObject(), ctx);
        }
        if (el.isJsonPrimitive()) {
            var prim = el.getAsJsonPrimitive();
            if (prim.isBoolean()) return prim.getAsBoolean();
            if (prim.isNumber()) return prim.getAsDouble();
            return prim.getAsString();
        }
        return null;
    }

    // ---------- Teilauswertungen ----------

    private static Object playerProperty(String property, ExecutionContext ctx) {
        if (ctx.player == null) {
            return "name".equals(property) || "gamemode".equals(property) ? "" : 0.0;
        }
        return switch (property == null ? "" : property) {
            case "health" -> ctx.api.getHealth(ctx.player);
            case "name" -> ctx.player.name();
            case "x" -> ctx.api.getPosition(ctx.player).x();
            case "y" -> ctx.api.getPosition(ctx.player).y();
            case "z" -> ctx.api.getPosition(ctx.player).z();
            case "foodLevel" -> (double) ctx.api.getFoodLevel(ctx.player);
            case "gamemode" -> ctx.api.getGamemode(ctx.player);
            default -> throw new LegkoraRuntimeException("Unbekannte Spieler-Eigenschaft: " + property);
        };
    }

    private static Object worldProperty(String property, ExecutionContext ctx) {
        return switch (property == null ? "" : property) {
            case "time" -> (double) ctx.api.getWorldTime();
            case "weather" -> ctx.api.getWeather();
            case "dimension" -> ctx.api.getDimension();
            default -> throw new LegkoraRuntimeException("Unbekannte Welt-Eigenschaft: " + property);
        };
    }

    private static Object math(String op, JsonElement leftEl, JsonElement rightEl, ExecutionContext ctx) {
        Object left = evalEl(leftEl, ctx);
        Object right = evalEl(rightEl, ctx);
        if ("+".equals(normalizeMathOp(op)) && (left instanceof String || right instanceof String)) {
            return str(left) + str(right); // Konkatenation
        }
        double a = num(left), b = num(right);
        return switch (normalizeMathOp(op)) {
            case "+" -> a + b;
            case "-" -> a - b;
            case "*" -> a * b;
            case "/" -> b == 0 ? 0.0 : a / b;   // Division durch 0 → 0.0
            case "%" -> b == 0 ? 0.0 : a % b;
            default -> throw new LegkoraRuntimeException("Unbekannter Mathe-Operator: " + op);
        };
    }

    private static Boolean compare(String op, JsonElement leftEl, JsonElement rightEl, ExecutionContext ctx) {
        Object left = evalEl(leftEl, ctx);
        Object right = evalEl(rightEl, ctx);
        String o = normalizeCompareOp(op);
        boolean bothNumeric = isNumeric(left) && isNumeric(right);
        if (bothNumeric) {
            double a = num(left), b = num(right);
            return switch (o) {
                case "==" -> a == b;
                case "!=" -> a != b;
                case "<" -> a < b;
                case "<=" -> a <= b;
                case ">" -> a > b;
                case ">=" -> a >= b;
                default -> throw new LegkoraRuntimeException("Unbekannter Vergleichs-Operator: " + op);
            };
        }
        String a = str(left), b = str(right);
        return switch (o) {
            case "==" -> a.equals(b);
            case "!=" -> !a.equals(b);
            case "<" -> a.compareTo(b) < 0;
            case "<=" -> a.compareTo(b) <= 0;
            case ">" -> a.compareTo(b) > 0;
            case ">=" -> a.compareTo(b) >= 0;
            default -> throw new LegkoraRuntimeException("Unbekannter Vergleichs-Operator: " + op);
        };
    }

    private static String normalizeCompareOp(String op) {
        return switch (op == null ? "" : op) {
            case "eq" -> "=="; case "neq" -> "!="; case "lt" -> "<";
            case "lte" -> "<="; case "gt" -> ">"; case "gte" -> ">=";
            default -> op;
        };
    }

    private static String normalizeMathOp(String op) {
        return switch (op == null ? "" : op) {
            case "add" -> "+"; case "sub" -> "-"; case "mul" -> "*";
            case "div" -> "/"; case "mod" -> "%";
            default -> op;
        };
    }

    private static Boolean logic(String op, JsonElement leftEl, JsonElement rightEl, ExecutionContext ctx) {
        return switch (normalizeMathOp(op)) {
            case "and" -> bool(evalEl(leftEl, ctx)) && bool(evalEl(rightEl, ctx));
            case "or" -> bool(evalEl(leftEl, ctx)) || bool(evalEl(rightEl, ctx));
            case "not" -> !bool(evalEl(leftEl, ctx));
            default -> throw new LegkoraRuntimeException("Unbekannter Logik-Operator: " + op);
        };
    }

    // ---------- Typ-Toleranz-Helfer ----------

    public static boolean isNumeric(Object v) {
        if (v instanceof Number || v instanceof Boolean) {
            return true;
        }
        if (v instanceof String s) {
            try {
                Double.parseDouble(s.trim());
                return true;
            } catch (NumberFormatException e) {
                return false;
            }
        }
        return false;
    }

    /** Zahl: toleriert Number, Boolean (0/1), String-Zahlen; null/ungültig → 0. */
    public static double num(Object v) {
        if (v == null) return 0.0;
        if (v instanceof Number n) return n.doubleValue();
        if (v instanceof Boolean b) return b ? 1.0 : 0.0;
        if (v instanceof String s) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException e) {
                return 0.0;
            }
        }
        return 0.0;
    }

    /** String: null → "", Double ohne Nachkommastellen ohne ".0". */
    public static String str(Object v) {
        if (v == null) return "";
        if (v instanceof Double d && !d.isInfinite() && !d.isNaN() && d == Math.floor(d)
                && Math.abs(d) < 9.0e15) {
            return String.valueOf(d.longValue());
        }
        return String.valueOf(v);
    }

    /** Boolean: Boolean, Number (!=0), "true"/"1" (case-insensitiv); null → false. */
    public static boolean bool(Object v) {
        if (v == null) return false;
        if (v instanceof Boolean b) return b;
        if (v instanceof Number n) return n.doubleValue() != 0.0;
        if (v instanceof String s) {
            s = s.trim();
            return s.equalsIgnoreCase("true") || s.equals("1");
        }
        return false;
    }

    static String optString(JsonObject o, String key) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull() || !o.get(key).isJsonPrimitive()) {
            return null;
        }
        return o.get(key).getAsString();
    }
}
