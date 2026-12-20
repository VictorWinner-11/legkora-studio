package de.legkora.loader.interpreter;

/**
 * Wird von {@code wait} geworfen und von {@link ScriptRunner} abgefangen:
 * der Skript-Durchlauf wird im {@link Scheduler} nach {@code ticks} fortgesetzt.
 * Ohne Stacktrace (Performance).
 */
public final class WaitException extends RuntimeException {

    public final int ticks;

    public WaitException(int ticks) {
        super(null, null, false, false);
        this.ticks = ticks;
    }
}
