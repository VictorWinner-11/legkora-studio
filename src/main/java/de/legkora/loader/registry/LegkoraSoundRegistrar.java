package de.legkora.loader.registry;

import de.legkora.loader.Legkora;
import de.legkora.loader.LegkoraMod;
import de.legkora.loader.model.LegkoraModEntry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Registriert eigene Sounds der .legkora-Mods (JSON: {@code "sounds": [{"id": "...", "file": "..."}]}).
 * Die Sound-IDs landen unter {@code legkora:g_<mod>_<id>} und können im Blockly-Block
 * "play sound" mit der Option "custom…" abgespielt werden (eigene Musik-Disk:
 * Item + onItemUse-Skript → playSound).
 */
public final class LegkoraSoundRegistrar {

    public static final int MAX_SOUNDS_PER_MOD = 32;

    /** Registrierte Sounds pro Mod (modId → Liste der vollen IDs) für die Ressourcen-Generierung. */
    private static final List<String[]> REGISTERED = new ArrayList<>();
    /** Voller Sound-Name (ohne Namespace) → SoundEvent, zum Abspielen/Disks. */
    private static final Map<String, SoundEvent> SOUND_EVENTS = new HashMap<>();

    private LegkoraSoundRegistrar() {
    }

    public static void registerPool(LegkoraModRegistry registry) {
        REGISTERED.clear();
        SOUND_EVENTS.clear();
        if (registry == null) return;
        int count = 0;
        for (LegkoraModEntry entry : registry.loaded()) {
            try {
                count += registerMod(entry);
            } catch (Exception e) {
                Legkora.LOGGER.error("[Legkora:{}] Sounds konnten nicht registriert werden",
                        entry.id(), e);
            }
        }
        if (count > 0) {
            Legkora.LOGGER.info("[Legkora] Sound-Pool registriert: {} Sound(s)", count);
        }
    }

    private static int registerMod(LegkoraModEntry entry) {
        var raw = entry.rawJson();
        if (!raw.has("sounds") || !raw.get("sounds").isJsonArray()) return 0;
        int c = 0;
        for (var el : raw.getAsJsonArray("sounds")) {
            if (c >= MAX_SOUNDS_PER_MOD) break;
            if (!el.isJsonObject()) continue;
            var obj = el.getAsJsonObject();
            if (!obj.has("id") || !obj.get("id").isJsonPrimitive()) continue;
            String id = obj.get("id").getAsString();
            String full = "g_" + sanitize(entry.id()) + "_" + sanitize(id);
            Identifier key = Identifier.parse("legkora:" + full);
            SoundEvent event = SoundEvent.createVariableRangeEvent(key);
            Registry.register(BuiltInRegistries.SOUND_EVENT, key, event);
            // Alias ohne Mod-Präfix (legkora:<id>), für Blockly-Sound-Auswahl
            Identifier alias = Identifier.parse("legkora:" + sanitize(id));
            if (BuiltInRegistries.SOUND_EVENT.getValue(alias) == null) {
                Registry.register(BuiltInRegistries.SOUND_EVENT, alias,
                        SoundEvent.createVariableRangeEvent(alias));
            }
            REGISTERED.add(new String[]{entry.id(), full});
            SOUND_EVENTS.put(full, event);
            c++;
        }
        return c;
    }

    /** Sucht einen registrierten Sound über Mod-ID + Sound-ID (wie im Studio angegeben). */
    public static SoundEvent getSound(String modId, String soundId) {
        return SOUND_EVENTS.get("g_" + sanitize(modId) + "_" + sanitize(soundId));
    }

    /** Alle registrierten Sounds als {modId, fullId}-Paare (für LegkoraDynamicResources). */
    public static List<String[]> registered() {
        return REGISTERED;
    }

    private static String sanitize(String id) {
        return id == null ? "" : id.toLowerCase().replaceAll("[^a-z0-9_]", "_");
    }
}
