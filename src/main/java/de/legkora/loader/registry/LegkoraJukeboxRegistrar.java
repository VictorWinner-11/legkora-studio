package de.legkora.loader.registry;

import de.legkora.loader.Legkora;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.JukeboxSong;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * Registriert die Jukebox-Songs der Musik-Disk-Items in der JUKEBOX_SONG-Registry
 * des laufenden Servers. Das muss nach dem Weltladen geschehen (die Registry ist
 * ein Datenpack-Registry), aber vor dem ersten Spieler-Login, damit die Songs
 * zum Client synchronisiert werden - sonst bleibt der Plattenspieler stumm.
 */
public final class LegkoraJukeboxRegistrar {

    /** Wartende Songs: Registry-Schlüssel + Song-Instanz (aus LegkoraItemBlockRegistrar). */
    private static final List<Object[]> PENDING = new ArrayList<>();

    private LegkoraJukeboxRegistrar() {
    }

    public static void addPending(Identifier key, JukeboxSong song) {
        PENDING.add(new Object[]{key, song});
    }

    public static void registerSongs(MinecraftServer server) {
        if (PENDING.isEmpty()) return;
        try {
            Registry<JukeboxSong> registry = server.registryAccess()
                    .lookupOrThrow(Registries.JUKEBOX_SONG);
            List<Object[]> toRegister = new ArrayList<>();
            for (Object[] p : PENDING) {
                Identifier key = (Identifier) p[0];
                if (registry.getKey((JukeboxSong) p[1]) != null) continue;
                if (registry.containsKey(ResourceKey.create(Registries.JUKEBOX_SONG, key))) continue;
                toRegister.add(p);
            }
            if (toRegister.isEmpty()) return;
            boolean wasFrozen = setFrozen(registry, false);
            try {
                for (Object[] p : toRegister) {
                    Identifier key = (Identifier) p[0];
                    JukeboxSong song = (JukeboxSong) p[1];
                    Registry.register(registry,
                            ResourceKey.create(Registries.JUKEBOX_SONG, key), song);
                }
            } finally {
                if (wasFrozen) setFrozen(registry, true);
            }
            Legkora.LOGGER.info("[Legkora] {} Jukebox-Song(s) in der Welt-Registry registriert",
                    toRegister.size());
            PENDING.clear();
        } catch (Throwable t) {
            Legkora.LOGGER.error("[Legkora] Jukebox-Songs konnten nicht registriert werden", t);
        }
    }

    private static boolean setFrozen(Registry<?> registry, boolean frozen) {
        try {
            Field f = MappedRegistry.class.getDeclaredField("frozen");
            f.setAccessible(true);
            boolean was = f.getBoolean(registry);
            f.setBoolean(registry, frozen);
            return was;
        } catch (Throwable t) {
            Legkora.LOGGER.warn("[Legkora] Registry-Freeze konnte nicht geändert werden", t);
            return false;
        }
    }
}
