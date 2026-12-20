package de.legkora.loader.api;

import java.util.UUID;

/**
 * Referenz auf einen Spieler, unabhängig von der Minecraft-Version.
 * Wird vom Interpreter und der {@link GameAPI} verwendet.
 */
public record PlayerRef(UUID uuid, String name) {

    @Override
    public String toString() {
        return name + " (" + uuid + ")";
    }
}
