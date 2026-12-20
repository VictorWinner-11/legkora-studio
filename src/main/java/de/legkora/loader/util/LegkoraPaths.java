package de.legkora.loader.util;

import de.legkora.loader.Legkora;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Zentrale Pfade der Legkora-Laufzeit, alle relativ zum Spielverzeichnis.
 */
public final class LegkoraPaths {

    private LegkoraPaths() {
    }

    public static Path legkoraDir() {
        Path dir = FabricLoaderHolder.gameDir().resolve("legkora");
        ensure(dir);
        return dir;
    }

    public static Path configDir() {
        Path dir = legkoraDir().resolve("config");
        ensure(dir);
        return dir;
    }

    public static Path variablesDir() {
        Path dir = legkoraDir().resolve("variables");
        ensure(dir);
        return dir;
    }

    public static Path trashDir() {
        Path dir = legkoraDir().resolve("trash");
        ensure(dir);
        return dir;
    }

    public static Path enabledFile() {
        return configDir().resolve("enabled.json");
    }

    public static Path configFile(String modId) {
        return configDir().resolve(sanitize(modId) + ".json");
    }

    public static Path variableFile(String modId) {
        return variablesDir().resolve(sanitize(modId) + ".json");
    }

    public static String sanitize(String id) {
        return id == null ? "" : id.toLowerCase().replaceAll("[^a-z0-9_-]", "_");
    }

    private static void ensure(Path dir) {
        if (!Files.exists(dir)) {
            try {
                Files.createDirectories(dir);
            } catch (IOException e) {
                Legkora.LOGGER.warn("[Legkora] Konnte Ordner nicht anlegen: {}", dir, e);
            }
        }
    }

    /** Späte Bindung, damit die Klasse auch ohne FabricLoader (z. B. in Tests) ladbar bleibt. */
    private static final class FabricLoaderHolder {
        static final net.fabricmc.loader.api.FabricLoader LOADER = net.fabricmc.loader.api.FabricLoader.getInstance();

        static java.nio.file.Path gameDir() {
            return LOADER.getGameDir();
        }
    }
}
