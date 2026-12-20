package de.legkora.loader.registry;

import de.legkora.loader.Legkora;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

/**
 * Löst Texturangaben auf – polymorph laut Spezifikation:
 * <ul>
 *   <li>{@code data:image/png;base64,...} → exportierte .legkora (Base64)</li>
 *   <li>{@code textures/items/zauberstab.png} → relative Dateireferenz (Quell-Format)</li>
 * </ul>
 * Immer 16×16 PNG mit Alpha-Kanal erwartet.
 */
public final class LegkoraTextureResolver {

    private static final String DATA_PREFIX = "data:image/png;base64,";

    private LegkoraTextureResolver() {
    }

    /**
     * @param spec Texturangabe (Base64-Data-URL oder relativer Pfad)
     * @param baseDir Basisverzeichnis für relative Pfade (der {@code legkora/}-Ordner)
     * @return PNG-Bytes oder {@code null}
     */
    public static byte[] resolve(String spec, Path baseDir) {
        if (spec == null || spec.isEmpty()) {
            return null;
        }

        // Base64-Data-URL (exportierte .legkora)
        if (spec.startsWith(DATA_PREFIX)) {
            String base64 = spec.substring(DATA_PREFIX.length());
            try {
                return Base64.getDecoder().decode(base64);
            } catch (IllegalArgumentException e) {
                Legkora.LOGGER.warn("[Legkora] Ungültige Base64-Textur");
                return null;
            }
        }

        // Dateireferenz (Quell-Format)
        Path file = baseDir.resolve(spec);
        if (Files.exists(file)) {
            try {
                return Files.readAllBytes(file);
            } catch (IOException e) {
                Legkora.LOGGER.warn("[Legkora] Textur konnte nicht gelesen werden: {}", file, e);
                return null;
            }
        }
        return null;
    }

    public static BufferedImage resolveImage(String spec, Path baseDir) {
        byte[] png = resolve(spec, baseDir);
        if (png == null) {
            return null;
        }
        try {
            return ImageIO.read(new ByteArrayInputStream(png));
        } catch (IOException e) {
            Legkora.LOGGER.warn("[Legkora] Textur konnte nicht dekodiert werden", e);
            return null;
        }
    }
}
