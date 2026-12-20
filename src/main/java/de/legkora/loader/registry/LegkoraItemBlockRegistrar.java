package de.legkora.loader.registry;

import de.legkora.loader.Legkora;
import de.legkora.loader.LegkoraMod;
import de.legkora.loader.model.LegkoraModEntry;
import de.legkora.loader.util.LegkoraPaths;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.JukeboxPlayable;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Registriert einen <b>festen Pool</b> generischer Items/Blöcke für alle .legkora-Mods.
 *
 * <p>MC 26.4 (intrusive Holder): Die Registry-ID muss <b>auf den Properties</b> gesetzt
 * werden ({@code setId(ResourceKey)}), bevor das Item/Block-Objekt konstruiert wird –
 * sonst bricht der Registry-Freeze mit „Some intrusive holders were not registered" ab.
 * Registriert wird per {@code Registry.register(registry, resourceKey, value)}.
 * Pro Block wird zusätzlich ein {@link BlockItem} registriert.
 *
 * <p>Pro .legkora-Mod wird außerdem ein eigener Kreativ-Tab
 * ({@code legkora:tab_<modId>}) mit allen Items/BlockItems der Mod angelegt.
 *
 * <p>Problem: Minecraft friert die Registries beim Start ein. Eigene Items/Blöcke müssen
 * daher vor dem Freeze registriert werden – {@link #registerPool(LegkoraModRegistry)} wird
 * in {@code LegkoraMod.onInitialize()} aufgerufen (nach dem Laden aller .legkora-Dateien,
 * unabhängig von enabled.json). Neue Items/Blöcke in später hinzugefügten .legkora-Dateien
 * erfordern einen Spielneustart (Reload lädt nur Skripte/Config neu).
 */
public final class LegkoraItemBlockRegistrar {

    public static final int MAX_ITEMS_PER_MOD = 16;
    public static final int MAX_BLOCKS_PER_MOD = 16;

    private static final Map<String, Item> REGISTERED_ITEMS = new HashMap<>();   // "modId:itemId" -> Item
    private static final Map<String, Block> REGISTERED_BLOCKS = new HashMap<>(); // "modId:blockId" -> Block
    private static final Map<String, byte[]> TEXTURE_CACHE = new HashMap<>();    // "modId:id" -> PNG
    private static final Map<String, List<Item>> MOD_ITEMS = new LinkedHashMap<>(); // modId -> Items (Reihenfolge)

    private LegkoraItemBlockRegistrar() {
    }

    public static void registerPool(LegkoraModRegistry registry) {
        for (LegkoraModEntry entry : registry.loaded()) {
            // try/catch pro Mod: ein Fehler blockiert nicht die anderen Mods
            try {
                registerModEntries(entry);
            } catch (Exception e) {
                Legkora.LOGGER.error("[Legkora:{}] Items/Blöcke konnten nicht registriert werden",
                        entry.id(), e);
            }
        }
        Legkora.LOGGER.info("[Legkora] Item-/Block-Pool registriert: {} Items, {} Blöcke",
                REGISTERED_ITEMS.size(), REGISTERED_BLOCKS.size());
    }

    private static void registerModEntries(LegkoraModEntry entry) {
        String modId = entry.id();
        List<Item> modItems = new ArrayList<>();
        var raw = entry.rawJson();
        if (raw.has("items") && raw.get("items").isJsonArray()) {
            int c = 0;
            for (var el : raw.getAsJsonArray("items")) {
                if (c++ >= MAX_ITEMS_PER_MOD) break;
                if (!el.isJsonObject()) continue;
                var obj = el.getAsJsonObject();
                String id = obj.has("id") ? obj.get("id").getAsString() : null;
                if (id == null) continue;
                String tex = obj.has("texture") && obj.get("texture").isJsonPrimitive()
                        ? obj.get("texture").getAsString() : null;
                int maxStack = obj.has("maxStack") ? obj.get("maxStack").getAsInt() : 64;
                int durability = obj.has("durability") ? obj.get("durability").getAsInt() : 0;
                Item item = registerItem(modId, id, tex, maxStack, durability);
                if (item != null) {
                    modItems.add(item);
                }
            }
        }
        if (raw.has("blocks") && raw.get("blocks").isJsonArray()) {
            int c = 0;
            for (var el : raw.getAsJsonArray("blocks")) {
                if (c++ >= MAX_BLOCKS_PER_MOD) break;
                if (!el.isJsonObject()) continue;
                var obj = el.getAsJsonObject();
                String id = obj.has("id") ? obj.get("id").getAsString() : null;
                if (id == null) continue;
                String tex = obj.has("texture") && obj.get("texture").isJsonPrimitive()
                        ? obj.get("texture").getAsString() : null;
                float hardness = obj.has("hardness") ? obj.get("hardness").getAsFloat() : 3.0f;
                int lightLevel = obj.has("lightLevel") ? obj.get("lightLevel").getAsInt() : 0;
                Item blockItem = registerBlock(modId, id, tex, hardness, lightLevel);
                if (blockItem != null) {
                    modItems.add(blockItem);
                }
            }
        }
        MOD_ITEMS.put(modId, modItems);
        registerCreativeTab(entry, modItems);
    }

    // ---------- Items ----------

    private static Item registerItem(String modId, String itemId, String texSpec, int maxStack, int durability) {
        String key = modId + ":" + itemId;
        if (REGISTERED_ITEMS.containsKey(key)) {
            return REGISTERED_ITEMS.get(key);
        }
        try {
            String full = "g_" + sanitize(modId) + "_" + sanitize(itemId);
            Identifier rl = Identifier.parse(Legkora.MOD_ID + ":" + full);
            ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, rl);

            // MC 26.4: ID auf den Properties setzen (Pflicht, intrusive Holder)
            Item.Properties props = new Item.Properties()
                    .setId(itemKey)
                    .stacksTo(Math.max(1, Math.min(64, maxStack)));
            if (durability > 0) {
                props.durability(durability);
            }

            // Musik-Disk (Plattenspieler): JUKEBOX_PLAYABLE-Komponente setzen
            if ("true".equals(getItemField(modId, itemId, "disc"))) {
                String soundId = getItemField(modId, itemId, "sound");
                net.minecraft.sounds.SoundEvent ev = soundId == null
                        ? null : LegkoraSoundRegistrar.getSound(modId, soundId);
                if (ev != null) {
                    float length = 120f;
                    try {
                        String l = getItemField(modId, itemId, "discLength");
                        if (l != null) length = Math.max(1f, Float.parseFloat(l));
                    } catch (NumberFormatException ignored) {
                    }
                    String discName = getItemField(modId, itemId, "name");
                    JukeboxSong song = new JukeboxSong(Holder.direct(ev),
                            Component.literal(discName == null ? itemId : discName),
                            length, 15);
                    Identifier songRl = Identifier.parse(Legkora.MOD_ID + ":" + full + "_song");
                    LegkoraJukeboxRegistrar.addPending(songRl, song);
                    props.component(DataComponents.JUKEBOX_PLAYABLE,
                            new JukeboxPlayable(Holder.direct(song)));
                } else {
                    Legkora.LOGGER.warn("[Legkora:{}] Disk '{}' hat keinen gültigen Sound: {}",
                            modId, itemId, soundId);
                }
            }

            String rarity = getItemField(modId, itemId, "rarity");
            String glow = getItemField(modId, itemId, "glow");

            LegkoraGenericItem item = new LegkoraGenericItem(props, modId, itemId, rarity, glow != null && glow.equals("true"));
            Registry.register(BuiltInRegistries.ITEM, itemKey, item);
            REGISTERED_ITEMS.put(key, item);

            cacheTexture(modId, itemId, texSpec);
            return item;
        } catch (Exception e) {
            Legkora.LOGGER.error("[Legkora:{}] Item '{}' konnte nicht registriert werden", modId, itemId, e);
            return null;
        }
    }

    // ---------- Blöcke ----------

    private static Item registerBlock(String modId, String blockId, String texSpec, float hardness, int lightLevel) {
        String key = modId + ":" + blockId;
        if (REGISTERED_BLOCKS.containsKey(key)) {
            Item existing = BuiltInRegistries.ITEM.getValue(
                    Identifier.parse(Legkora.MOD_ID + ":g_" + sanitize(modId) + "_" + sanitize(blockId)));
            return existing;
        }
        try {
            String full = "g_" + sanitize(modId) + "_" + sanitize(blockId);
            Identifier rl = Identifier.parse(Legkora.MOD_ID + ":" + full);
            ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, rl);
            ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, rl);

            BlockBehaviour.Properties props = BlockBehaviour.Properties.of()
                    .setId(blockKey)
                    .mapColor(MapColor.COLOR_PURPLE)
                    .strength(Math.max(0.05f, hardness));
            if (lightLevel > 0) {
                int level = Math.min(15, lightLevel);
                props.lightLevel(state -> level);
            }
            // Eigener Drop → keine Vanilla-Loot-Tabelle
            if (getDropItem(modId, blockId) != null) {
                props.noLootTable();
            }

            LegkoraGenericBlock block = new LegkoraGenericBlock(props, modId, blockId);
            Registry.register(BuiltInRegistries.BLOCK, blockKey, block);
            REGISTERED_BLOCKS.put(key, block);

            // BlockItem mit eigener Item-ID registrieren
            Item.Properties itemProps = new Item.Properties().setId(itemKey);
            BlockItem blockItem = new BlockItem(block, itemProps);
            Registry.register(BuiltInRegistries.ITEM, itemKey, blockItem);

            cacheTexture(modId, blockId, texSpec);
            return blockItem;
        } catch (Exception e) {
            Legkora.LOGGER.error("[Legkora:{}] Block '{}' konnte nicht registriert werden", modId, blockId, e);
            return null;
        }
    }

    // ---------- Kreativ-Tabs ----------

    /**
     * Legt einen eigenen Kreativ-Tab pro Mod an: {@code legkora:tab_<modId>},
     * Titel = Mod-Name, Icon = erstes Item/BlockItem (Fallback Diamant).
     */
    private static void registerCreativeTab(LegkoraModEntry entry, List<Item> modItems) {
        String modId = entry.id();
        try {
            Identifier rl = Identifier.parse(Legkora.MOD_ID + ":tab_" + sanitize(modId));
            ResourceKey<CreativeModeTab> tabKey = ResourceKey.create(Registries.CREATIVE_MODE_TAB, rl);
            if (BuiltInRegistries.CREATIVE_MODE_TAB.containsKey(tabKey)) {
                return;
            }

            List<Item> items = List.copyOf(modItems);

            // WICHTIG: ItemStacks nicht schon bei der Mod-Init erzeugen – die
            // Item-Components sind zu diesem Zeitpunkt noch nicht gebunden
            // ("Components not bound yet"). Erst lazily im Lambda (Spielstart/Anzeige).
            CreativeModeTab tab = CreativeModeTab.builder(CreativeModeTab.Row.TOP, 0)
                    .title(Component.literal(entry.name()))
                    .icon(() -> items.isEmpty()
                            ? new ItemStack(Items.DIAMOND)
                            : new ItemStack(items.get(0)))
                    .displayItems((params, output) -> {
                        for (Item item : items) {
                            output.accept(new ItemStack(item));
                        }
                    })
                    .build();
            Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, tabKey, tab);
        } catch (Exception e) {
            Legkora.LOGGER.error("[Legkora:{}] Kreativ-Tab konnte nicht registriert werden", modId, e);
        }
    }

    /**
     * Versucht, beim Reload neu hinzugekommene Items/Blöcke zu registrieren.
     *
     * <p>Wird beim Reload aufgerufen. Neue IDs können nur <b>vor</b> dem Registry-Freeze
     * (Mod-Init) registriert werden; nach Spielstart wirft {@code Registry.register} eine
     * Exception (wird geloggt). Rückgabe {@code true} bedeutet: Es gab neue Einträge,
     * die erst nach einem Spiel-Neustart verfügbar sein können.</p>
     */
    public static boolean registerNewEntries(LegkoraModRegistry registry) {
        int beforeItems = REGISTERED_ITEMS.size();
        int beforeBlocks = REGISTERED_BLOCKS.size();
        registerPool(registry);
        boolean newEntries = REGISTERED_ITEMS.size() > beforeItems
                || REGISTERED_BLOCKS.size() > beforeBlocks;
        if (newEntries) {
            Legkora.LOGGER.warn("[Legkora] Neue Items/Blöcke nach dem Spielstart gefunden – " +
                    "diese benötigen einen Spiel-Neustart (Registry ist eingefroren).");
        }
        return newEntries;
    }

    // ---------- Auflösung ----------

    public static Item getItem(String modId, String itemId) {
        return itemId == null ? null : REGISTERED_ITEMS.get(modId + ":" + itemId);
    }

    public static Block getBlock(String modId, String blockId) {
        return blockId == null ? null : REGISTERED_BLOCKS.get(modId + ":" + blockId);
    }

    /** Sucht ein eigenes Item über alle Mods hinweg (für Namen ohne Namespace). */
    public static Item findItem(String itemId) {
        if (itemId == null) {
            return null;
        }
        // 1) exakter Key in irgendeinem Mod
        for (Map.Entry<String, Item> e : REGISTERED_ITEMS.entrySet()) {
            if (e.getKey().endsWith(":" + itemId)) {
                return e.getValue();
            }
        }
        // 2) generischer Registrierungsname legkora:g_<mod>_<id>
        Item byRl = BuiltInRegistries.ITEM.getValue(Identifier.parse(Legkora.MOD_ID + ":g_" + itemId));
        return byRl == null ? null : byRl;
    }

    public static Block findBlock(String blockId) {
        if (blockId == null) {
            return null;
        }
        for (Map.Entry<String, Block> e : REGISTERED_BLOCKS.entrySet()) {
            if (e.getKey().endsWith(":" + blockId)) {
                return e.getValue();
            }
        }
        Block byRl = BuiltInRegistries.BLOCK.getValue(Identifier.parse(Legkora.MOD_ID + ":g_" + blockId));
        return byRl == null ? null : byRl;
    }

    public static byte[] getTexture(String modId, String id) {
        return TEXTURE_CACHE.get(modId + ":" + id);
    }

    // ---------- interne Helfer ----------

    private static void cacheTexture(String modId, String id, String texSpec) {
        if (texSpec == null) {
            return;
        }
        try {
            byte[] png = LegkoraTextureResolver.resolve(texSpec, LegkoraMod.registry().legkoraDir());
            if (png != null) {
                TEXTURE_CACHE.put(modId + ":" + id, png);
            }
        } catch (Exception e) {
            Legkora.LOGGER.error("[Legkora:{}] Textur '{}' konnte nicht geladen werden", modId, id, e);
        }
    }

    private static String getItemField(String modId, String itemId, String field) {
        if (LegkoraMod.registry() == null) return null;
        LegkoraModEntry entry = LegkoraMod.registry().get(modId);
        if (entry == null) return null;
        var raw = entry.rawJson();
        if (!raw.has("items") || !raw.get("items").isJsonArray()) return null;
        for (var el : raw.getAsJsonArray("items")) {
            if (!el.isJsonObject()) continue;
            var obj = el.getAsJsonObject();
            if (obj.has("id") && itemId.equals(obj.get("id").getAsString())
                    && obj.has(field) && obj.get(field).isJsonPrimitive()) {
                return obj.get(field).getAsString();
            }
        }
        return null;
    }

    private static String getDropItem(String modId, String blockId) {
        if (LegkoraMod.registry() == null) return null;
        LegkoraModEntry entry = LegkoraMod.registry().get(modId);
        if (entry == null) return null;
        var raw = entry.rawJson();
        if (!raw.has("blocks") || !raw.get("blocks").isJsonArray()) return null;
        for (var el : raw.getAsJsonArray("blocks")) {
            if (!el.isJsonObject()) continue;
            var obj = el.getAsJsonObject();
            if (obj.has("id") && blockId.equals(obj.get("id").getAsString())
                    && obj.has("drops") && obj.get("drops").isJsonObject()
                    && obj.getAsJsonObject("drops").has("item")
                    && obj.getAsJsonObject("drops").get("item").isJsonPrimitive()) {
                return obj.getAsJsonObject("drops").get("item").getAsString();
            }
        }
        return null;
    }

    private static String sanitize(String id) {
        return id == null ? "" : id.toLowerCase().replaceAll("[^a-z0-9_]", "_");
    }
}
