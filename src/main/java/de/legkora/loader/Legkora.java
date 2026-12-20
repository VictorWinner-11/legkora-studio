package de.legkora.loader;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Zentrale Konstanten des Legkora-Loaders.
 * Wird u. a. von {@code LegkoraTextureResolver} als {@code Legkora.LOGGER} genutzt.
 */
public final class Legkora {
    public static final String MOD_ID = "legkora";
    public static final String LOGGER_NAME = "Legkora";
    public static final Logger LOGGER = LoggerFactory.getLogger(LOGGER_NAME);

    private Legkora() {
    }
}
