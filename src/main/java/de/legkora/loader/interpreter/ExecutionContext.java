package de.legkora.loader.interpreter;

import de.legkora.loader.api.GameAPI;
import de.legkora.loader.api.PlayerRef;
import de.legkora.loader.model.LegkoraModEntry;

import java.util.UUID;

/**
 * Kontext eines Skript-Durchlaufs: die .legkora-Definition, die GameAPI und der
 * Variablenspeicher sowie die Ereignis-Daten (Spieler, Block, Position, Nachricht, …).
 * Zusätzlich Steuerung für Fehlertoleranz: Verschachtelungstiefe und Startzeit.
 */
public final class ExecutionContext {

    /** Max. Verschachtelungstiefe (if/repeat/while), danach Abbruch mit Warnung. */
    public static final int MAX_DEPTH = 32;

    /** Max. Wall-Clock-Zeit eines Durchlaufs in Nanosekunden (50 ms). */
    public static final long MAX_NANOS = 50_000_000L;

    public final LegkoraModEntry entry;
    public final GameAPI api;
    public final VariableStorage variables;

    // ---- Ereignis-Daten (je nach Trigger befüllt) ----
    public PlayerRef player;
    public String block;
    public String item;
    public String message;
    public double amount;
    public String cause;
    public String source;
    public int x, y, z;

    // ---- Ausführungs-Steuerung ----
    public int depth;
    public long startNanos;

    public ExecutionContext(LegkoraModEntry entry, GameAPI api, VariableStorage variables) {
        this.entry = entry;
        this.api = api;
        this.variables = variables;
        this.startNanos = System.nanoTime();
    }

    public UUID playerUuid() {
        return player == null ? null : player.uuid();
    }

    public boolean isGlobalVariable(String name) {
        return entry != null && entry.isGlobalVariable(name);
    }

    /** Verstrichene Zeit seit Durchlauf-Beginn in Nanosekunden. */
    public long elapsedNanos() {
        return System.nanoTime() - startNanos;
    }

    /** Kopiert die Ereignis-Daten in einen neuen Kontext (gleicher Entry/API/Storage). */
    public ExecutionContext copyFor(LegkoraModEntry newEntry) {
        ExecutionContext c = new ExecutionContext(newEntry, api, variables);
        c.player = player;
        c.block = block;
        c.item = item;
        c.message = message;
        c.amount = amount;
        c.cause = cause;
        c.source = source;
        c.x = x;
        c.y = y;
        c.z = z;
        return c;
    }
}
