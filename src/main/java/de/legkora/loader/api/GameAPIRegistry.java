package de.legkora.loader.api;

import com.google.gson.JsonObject;
import de.legkora.loader.Legkora;
import de.legkora.loader.api.impl.GameAPI_Fabric_26_4;
import de.legkora.loader.interpreter.ExecutionContext;

/**
 * Sucht beim Start die passende {@link GameAPI}-Implementierung für die laufende
 * Minecraft-Version und stellt sie global bereit.
 */
public final class GameAPIRegistry {

    private static GameAPI api;
    private static String detectedVersion = "unbekannt";

    private GameAPIRegistry() {
    }

    /**
     * Wird in {@code LegkoraMod.onInitialize()} aufgerufen. Erkennt die Umgebung
     * und registriert die passende Implementierung.
     */
    public static void detect() {
        if (api == null) {
            api = new GameAPI_Fabric_26_4();
            detectedVersion = "Fabric (Mojang-Mappings)";
        }
        Legkora.LOGGER.info("Legkora GameAPI erkannt: {}", detectedVersion);
    }

    public static GameAPI get() {
        if (api == null) {
            throw new IllegalStateException("GameAPIRegistry.detect() wurde noch nicht aufgerufen");
        }
        return api;
    }

    public static boolean isReady() {
        return api != null;
    }

    /** Nur für Tests/Alternative-Implementierungen gedacht. */
    public static void set(GameAPI implementation, String label) {
        api = implementation;
        detectedVersion = label;
    }

    /** Hilfsmethode: Aufruf einer Funktion ohne Kontext-Auswertung. */
    public static Object call(String function, JsonObject params, ExecutionContext ctx) {
        return get().callFunction(function, params, ctx);
    }
}
