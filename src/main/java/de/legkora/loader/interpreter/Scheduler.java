package de.legkora.loader.interpreter;

import com.google.gson.JsonArray;
import de.legkora.loader.Legkora;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Setzt Skript-Durchläufe nach {@code wait} fort. Wird einmal pro Server-Tick
 * aus {@code ServerTickEvents.END_SERVER_TICK} aufgerufen.
 */
public final class Scheduler {

    /** Obergrenze offener Fortsetzungen (Schutz vor Endlos-Spawn von wait-Skripten). */
    public static final int MAX_PENDING = 10_000;

    private record Pending(long fireTick, JsonArray body, int index, ExecutionContext ctx) {
    }

    private static long currentTick;
    private static final List<Pending> pending = new ArrayList<>();

    private Scheduler() {
    }

    /**
     * Plant die Fortsetzung eines Bodies ab {@code index} nach {@code ticks} Server-Ticks.
     */
    public static void schedule(ExecutionContext ctx, JsonArray body, int index, int ticks) {
        if (pending.size() >= MAX_PENDING) {
            Legkora.LOGGER.warn("[Legkora:{}] Scheduler voll ({} offene Fortsetzungen) – wait verworfen",
                    ctx.entry.id(), pending.size());
            return;
        }
        int wait = Math.max(1, ticks);
        synchronized (pending) {
            pending.add(new Pending(currentTick + wait, body, index, ctx));
        }
    }

    /** Wird pro Server-Tick aufgerufen. */
    public static void tick() {
        currentTick++;
        if (pending.isEmpty()) {
            return;
        }
        List<Pending> due = null;
        synchronized (pending) {
            Iterator<Pending> it = pending.iterator();
            while (it.hasNext()) {
                Pending p = it.next();
                if (p.fireTick() <= currentTick) {
                    it.remove();
                    if (due == null) {
                        due = new ArrayList<>();
                    }
                    due.add(p);
                }
            }
        }
        if (due == null) {
            return;
        }
        for (Pending p : due) {
            ExecutionContext ctx = p.ctx();
            ctx.startNanos = System.nanoTime(); // frisches Zeitbudget für die Fortsetzung
            try {
                ScriptRunner.runBodyFrom(p.body(), p.index(), ctx);
            } catch (Exception e) {
                Legkora.LOGGER.warn("[Legkora:{}] Fortsetzung fehlgeschlagen: {}", ctx.entry.id(), e.toString());
            }
        }
    }

    public static int pendingCount() {
        synchronized (pending) {
            return pending.size();
        }
    }

    /** Entfernt alle offenen Fortsetzungen (z. B. bei Reload). */
    public static void clear() {
        synchronized (pending) {
            pending.clear();
        }
    }
}
