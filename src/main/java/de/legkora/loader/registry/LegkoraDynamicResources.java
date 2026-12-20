package de.legkora.loader.registry;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import de.legkora.loader.Legkora;
import de.legkora.loader.LegkoraMod;
import de.legkora.loader.model.LegkoraModEntry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraft.world.flag.FeatureFlags;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Erzeugt beim Client-Start ein dynamisches Ressourcenpaket für die Items/Blöcke
 * aller geladenen .legkora-Mods und hängt es an den Ressourcenpaket-Repository an.
 *
 * <p>Aufbau unter {@code <Spielordner>/legkora/assets_pack/}:
 * <pre>
 *   assets/legkora/items/&lt;id&gt;.json       (Item-Model-Definition, MC 1.21.4+)
 *   assets/legkora/models/item/&lt;id&gt;.json (item/generated)
 *   assets/legkora/models/block/&lt;id&gt;.json (cube_all)
 *   assets/legkora/blockstates/&lt;id&gt;.json
 *   assets/legkora/textures/item/&lt;id&gt;.png
 *   assets/legkora/textures/block/&lt;id&gt;.png
 * </pre>
 *
 * <p>Die Pack-Metadaten werden direkt gesetzt (keine pack.mcmeta nötig), damit die
 * Pack-Format-Prüfung nie fehlschlägt. Das Paket wird per Reflection in die
 * Quellen des {@link PackRepository} eingehängt und automatisch aktiviert.
 */
public final class LegkoraDynamicResources {

    public static final String PACK_ID = "legkora_dynamic";

    private LegkoraDynamicResources() {
    }

    /** Pack-Quelle ins Client-Repository einhängen + Paket aktivieren. */
    public static boolean attachTo(PackRepository repository) {
        try {
            generate();

            // Quelle ergänzen (sources ist final, aber keine nicht-änderbare Kopie der Inhalte nötig)
            var sourcesField = PackRepository.class.getDeclaredField("sources");
            sourcesField.setAccessible(true);
            @SuppressWarnings("unchecked")
            Set<RepositorySource> sources = (Set<RepositorySource>) sourcesField.get(repository);
            Set<RepositorySource> newSources = new HashSet<>(sources);
            boolean already = newSources.stream().anyMatch(s -> s instanceof DynamicRepositorySource);
            if (!already) {
                newSources.add(new DynamicRepositorySource());
                sourcesField.set(repository, newSources);
            }

            repository.reload();
            if (!repository.getSelectedIds().contains(PACK_ID)) {
                repository.addPack(PACK_ID);
            }
            Legkora.LOGGER.info("[Legkora] Dynamisches Ressourcenpaket aktiviert ({})", PACK_ID);
            return true;
        } catch (Throwable t) {
            Legkora.LOGGER.error("[Legkora] Dynamisches Ressourcenpaket konnte nicht angehängt werden", t);
            return false;
        }
    }

    /** Erzeugt/aktualisiert alle Dateien unter legkora/assets_pack/. */
    public static void generate() {
        try {
            Path root = FabricLoader.getInstance().getGameDir()
                    .resolve("legkora").resolve("assets_pack");
            Files.createDirectories(root);
            int textures = 0;
            int sounds = 0;

            if (LegkoraMod.registry() != null) {
                for (LegkoraModEntry entry : LegkoraMod.registry().loaded()) {
                    textures += generateMod(entry, root);
                }
                sounds = generateSounds(root);
            }
            if (textures > 0) {
                Legkora.LOGGER.info("[Legkora] Dynamisches Ressourcenpaket erzeugt: {} Textur(en)", textures);
            }
            if (sounds > 0) {
                Legkora.LOGGER.info("[Legkora] {} eigener Sound(s) ins Ressourcenpaket geschrieben", sounds);
            }
        } catch (Exception e) {
            Legkora.LOGGER.error("[Legkora] Dynamisches Ressourcenpaket konnte nicht erzeugt werden", e);
        }
    }

    private static int generateMod(LegkoraModEntry entry, Path root) {
        int count = 0;
        Path assets = root.resolve("assets").resolve("legkora");
        try {
            var raw = entry.rawJson();
            if (raw.has("items") && raw.get("items").isJsonArray()) {
                for (var el : raw.getAsJsonArray("items")) {
                    if (!el.isJsonObject()) continue;
                    var obj = el.getAsJsonObject();
                    if (!obj.has("id")) continue;
                    String full = fullId(entry.id(), obj.get("id").getAsString());
                    byte[] png = textureBytes(entry, obj);
                    if (png == null) continue;
                    writeBytes(assets.resolve("textures").resolve("item").resolve(full + ".png"), png);
                    writeJson(assets.resolve("models").resolve("item").resolve(full + ".json"),
                            modelJson("minecraft:item/generated", "legkora:item/" + full));
                    writeJson(assets.resolve("items").resolve(full + ".json"),
                            itemDefinitionJson("legkora:item/" + full));
                    count++;
                }
            }
            if (raw.has("blocks") && raw.get("blocks").isJsonArray()) {
                for (var el : raw.getAsJsonArray("blocks")) {
                    if (!el.isJsonObject()) continue;
                    var obj = el.getAsJsonObject();
                    if (!obj.has("id")) continue;
                    String full = fullId(entry.id(), obj.get("id").getAsString());
                    String itemModel = null;
                    JsonObject perFace = obj.has("textures") && obj.get("textures").isJsonObject()
                            ? obj.getAsJsonObject("textures") : null;
                    if (perFace != null && !perFace.entrySet().isEmpty()) {
                        itemModel = writePerFaceBlockModel(entry, assets, full, perFace);
                        count += 1;
                    } else {
                        byte[] png = textureBytes(entry, obj);
                        if (png == null) continue;
                        writeBytes(assets.resolve("textures").resolve("block").resolve(full + ".png"), png);
                        writeJson(assets.resolve("models").resolve("block").resolve(full + ".json"),
                                modelJson("minecraft:block/cube_all", "legkora:block/" + full));
                        itemModel = "legkora:block/" + full;
                        count++;
                    }
                    writeJson(assets.resolve("items").resolve(full + ".json"),
                            itemDefinitionJson(itemModel));
                    // BlockItem-Modell zeigt auf das Block-Modell
                    JsonObject blockDef = new JsonObject();
                    blockDef.addProperty("parent", itemModel);
                    writeJson(assets.resolve("models").resolve("item").resolve(full + ".json"), blockDef);
                    writeJson(assets.resolve("blockstates").resolve(full + ".json"),
                            blockStateJson(itemModel));
                }
            }
        } catch (Exception e) {
            Legkora.LOGGER.error("[Legkora:{}] Ressourcen konnten nicht erzeugt werden", entry.id(), e);
        }
        return count;
    }

    /**
     * Schreibt Texturen für die 6 Blockseiten und erzeugt ein cube-Modell
     * (north/south/east/west/up/down). Fehlende Seiten nutzen eine vorhandene
     * Textur als Fallback. Gibt die Modell-ID zurück oder null, wenn keine Textur.
     */
    private static String writePerFaceBlockModel(LegkoraModEntry entry, Path assets,
            String full, JsonObject perFace) {
        JsonObject modelTextures = new JsonObject();
        String fallback = null;
        for (String face : List.of("north", "south", "east", "west", "top", "bottom")) {
            if (!perFace.has(face) || !perFace.get(face).isJsonPrimitive()) continue;
            String spec = perFace.get(face).getAsString();
            if (spec == null || spec.isEmpty()) continue;
            byte[] png = resolveTexture(entry, spec);
            if (png == null) continue;
            String file = full + "_" + face;
            writeBytesQuietly(assets.resolve("textures").resolve("block").resolve(file + ".png"), png);
            String key = switch (face) {
                case "top" -> "up";
                case "bottom" -> "down";
                default -> face;
            };
            modelTextures.addProperty(key, "legkora:block/" + file);
            if (fallback == null) fallback = "legkora:block/" + file;
        }
        if (fallback == null) return null;
        // Fehlende Seiten auffüllen, damit das cube-Modell vollständig ist
        for (String key : List.of("north", "south", "east", "west", "up", "down")) {
            if (!modelTextures.has(key)) modelTextures.addProperty(key, fallback);
        }
        JsonObject model = new JsonObject();
        model.addProperty("parent", "minecraft:block/cube");
        model.add("textures", modelTextures);
        writeJsonQuietly(assets.resolve("models").resolve("block").resolve(full + ".json"), model);
        return "legkora:block/" + full;
    }

    private static void writeBytesQuietly(Path file, byte[] data) {
        try {
            writeBytes(file, data);
        } catch (Exception e) {
            Legkora.LOGGER.error("[Legkora] Textur konnte nicht geschrieben werden: {}", file, e);
        }
    }

    private static void writeJsonQuietly(Path file, JsonObject json) {
        try {
            writeJson(file, json);
        } catch (Exception e) {
            Legkora.LOGGER.error("[Legkora] Modell konnte nicht geschrieben werden: {}", file, e);
        }
    }

    /** Textur-Bytes: Base64-Data-URL oder relative Datei; null, wenn keine Angabe/Datei. */
    private static byte[] textureBytes(LegkoraModEntry entry, JsonObject obj) {
        if (!obj.has("texture") || !obj.get("texture").isJsonPrimitive()) {
            return null;
        }
        return resolveTexture(entry, obj.get("texture").getAsString());
    }

    private static byte[] resolveTexture(LegkoraModEntry entry, String spec) {
        if (spec == null || spec.isEmpty()) return null;
        byte[] png = LegkoraTextureResolver.resolve(spec, entry.legkoraFile().getParent());
        if (png == null) {
            png = LegkoraTextureResolver.resolve(spec, LegkoraMod.registry().legkoraDir());
        }
        return png;
    }

    /**
     * Kopiert die .ogg-Dateien der registrierten Sounds ins Paket und erzeugt
     * die zentrale sounds.json. Gibt die Anzahl der Sounds zurück.
     */
    private static int generateSounds(Path root) {
        try {
            Path assets = root.resolve("assets").resolve("legkora");
            JsonObject soundsJson = new JsonObject();
            int count = 0;
            for (String[] s : LegkoraSoundRegistrar.registered()) {
                String modId = s[0];
                String full = s[1];
                // Quelldatei über die JSON-Spezifikation des Mods finden
                String spec = findSoundSpec(modId, full);
                if (spec == null) continue;
                byte[] ogg = resolveSoundBytes(modId, spec);
                if (ogg == null) continue;
                writeBytes(assets.resolve("sounds").resolve(full + ".ogg"), ogg);
                JsonObject def = new JsonObject();
                JsonArray list = new JsonArray();
                list.add("legkora:" + full);
                def.add("sounds", list);
                soundsJson.add(full, def);
                // Alias ohne Mod-Präfix: legkora:<id> → gleiche Datei
                String alias = full.substring(("g_" + sanitize(modId) + "_").length());
                if (!soundsJson.has(alias)) {
                    JsonObject aliasDef = new JsonObject();
                    JsonArray aliasList = new JsonArray();
                    aliasList.add("legkora:" + full);
                    aliasDef.add("sounds", aliasList);
                    soundsJson.add(alias, aliasDef);
                }
                count++;
            }
            if (count > 0) {
                writeJson(assets.resolve("sounds.json"), soundsJson);
            }
            return count;
        } catch (Exception e) {
            Legkora.LOGGER.error("[Legkora] Sounds konnten nicht ins Ressourcenpaket geschrieben werden", e);
            return 0;
        }
    }

    /** Sucht in der Mod-JSON den "file"-Wert für die Sound-ID (fullId ohne g_-Präfix-Ende). */
    private static String findSoundSpec(String modId, String full) {
        if (LegkoraMod.registry() == null) return null;
        for (LegkoraModEntry entry : LegkoraMod.registry().loaded()) {
            if (!entry.id().equals(modId)) continue;
            var raw = entry.rawJson();
            if (!raw.has("sounds") || !raw.get("sounds").isJsonArray()) continue;
            for (var el : raw.getAsJsonArray("sounds")) {
                if (!el.isJsonObject()) continue;
                var obj = el.getAsJsonObject();
                if (!obj.has("id") || !obj.get("id").isJsonPrimitive()) continue;
                String cand = "g_" + sanitize(modId) + "_"
                        + sanitize(obj.get("id").getAsString());
                if (cand.equals(full) && obj.has("file") && obj.get("file").isJsonPrimitive()) {
                    return obj.get("file").getAsString();
                }
            }
        }
        return null;
    }

    /** Sound-Bytes: data:audio/ogg;base64-URL oder relative Datei; null, wenn nicht gefunden. */
    private static byte[] resolveSoundBytes(String modId, String spec) {
        if (spec == null || spec.isEmpty()) return null;
        if (spec.startsWith("data:") && spec.contains("base64,")) {
            try {
                return Base64.getDecoder().decode(spec.substring(spec.indexOf("base64,") + 7));
            } catch (IllegalArgumentException e) {
                Legkora.LOGGER.warn("[Legkora] Ungültige Base64-Sounddatei ({})", modId);
                return null;
            }
        }
        try {
            Path base = LegkoraMod.registry().legkoraDir();
            Path file = base.resolve(spec);
            if (!Files.exists(file) && LegkoraMod.registry() != null) {
                for (LegkoraModEntry entry : LegkoraMod.registry().loaded()) {
                    if (!entry.id().equals(modId)) continue;
                    Path alt = entry.legkoraFile().getParent().resolve(spec);
                    if (Files.exists(alt)) file = alt;
                }
            }
            return Files.exists(file) ? Files.readAllBytes(file) : null;
        } catch (Exception e) {
            Legkora.LOGGER.warn("[Legkora] Sounddatei konnte nicht gelesen werden: {}", spec);
            return null;
        }
    }

    private static String fullId(String modId, String id) {
        return "g_" + sanitize(modId) + "_" + sanitize(id);
    }

    private static JsonObject itemDefinitionJson(String model) {
        JsonObject def = new JsonObject();
        JsonObject m = new JsonObject();
        m.addProperty("type", "minecraft:model");
        m.addProperty("model", model);
        def.add("model", m);
        return def;
    }

    private static JsonObject modelJson(String parent, String texture) {
        JsonObject model = new JsonObject();
        model.addProperty("parent", parent);
        JsonObject textures = new JsonObject();
        String key = parent.endsWith("cube_all") ? "all" : "layer0";
        textures.addProperty(key, texture);
        model.add("textures", textures);
        return model;
    }

    private static JsonObject blockStateJson(String model) {
        JsonObject state = new JsonObject();
        JsonObject variants = new JsonObject();
        JsonObject variant = new JsonObject();
        variant.addProperty("model", model);
        variants.add("", variant);
        state.add("variants", variants);
        return state;
    }

    private static void writeBytes(Path file, byte[] data) throws Exception {
        Files.createDirectories(file.getParent());
        Files.write(file, data);
    }

    private static void writeJson(Path file, JsonObject json) throws Exception {
        Files.createDirectories(file.getParent());
        Files.writeString(file, json.toString(), StandardCharsets.UTF_8);
    }

    private static String sanitize(String id) {
        return id == null ? "" : id.toLowerCase().replaceAll("[^a-z0-9_]", "_");
    }

    // ------------------------------------------------------------------ Pack

    /** RepositorySource, die genau unser Ordnerpaket liefert. */
    private static final class DynamicRepositorySource implements RepositorySource {
        @Override
        public void loadPacks(java.util.function.Consumer<Pack> consumer) {
            try {
                Path dir = FabricLoader.getInstance().getGameDir()
                        .resolve("legkora").resolve("assets_pack");
                if (!Files.isDirectory(dir)) {
                    return;
                }
                PackLocationInfo loc = new PackLocationInfo(PACK_ID,
                        Component.literal("Legkora Items").withStyle(ChatFormatting.AQUA),
                        PackSource.BUILT_IN, java.util.Optional.empty());
                Pack pack = new Pack(loc,
                        new Pack.ResourcesSupplier() {
                            @Override
                            public net.minecraft.server.packs.PackMetadataResources openMetadata(PackLocationInfo location) {
                                // PathPackResources implementiert PackMetadataResources
                                return new PathPackResources(location, dir);
                            }

                            @Override
                            public java.util.stream.Stream<net.minecraft.server.packs.PackResources> openResources(
                                    PackLocationInfo location, Pack.Metadata metadata) {
                                return java.util.stream.Stream.of(new PathPackResources(location, dir));
                            }
                        },
                        new Pack.Metadata(
                                Component.literal("Texturen der Legkora-Mods"),
                                PackCompatibility.COMPATIBLE,
                                FeatureFlags.VANILLA_SET,
                                List.of()),
                        new PackSelectionConfig(false, Pack.Position.TOP, false));
                consumer.accept(pack);
            } catch (Throwable t) {
                Legkora.LOGGER.error("[Legkora] Pack konnte nicht bereitgestellt werden", t);
            }
        }
    }
}
