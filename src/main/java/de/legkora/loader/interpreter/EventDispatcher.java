package de.legkora.loader.interpreter;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import de.legkora.loader.Legkora;
import de.legkora.loader.LegkoraMod;
import de.legkora.loader.api.GameAPIRegistry;
import de.legkora.loader.api.PlayerRef;
import de.legkora.loader.model.LegkoraModEntry;
import de.legkora.loader.registry.LegkoraModRegistry;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Indexiert die Skripte aller Mods nach Trigger und feuert sie bei Ereignissen.
 * Die Fabric-Anbindung ({@link #registerFabricHooks()}) wird einmalig in
 * {@code LegkoraMod.onInitialize()} registriert.
 */
public final class EventDispatcher {

    // ---- Trigger-Konstanten (Katalog 6.1) ----
    public static final String TRIGGER_PLAYER_JOIN = "onPlayerJoin";
    public static final String TRIGGER_PLAYER_LEAVE = "onPlayerLeave";
    public static final String TRIGGER_PLAYER_DEATH = "onPlayerDeath";
    public static final String TRIGGER_BLOCK_BREAK = "onBlockBreak";
    public static final String TRIGGER_BLOCK_PLACE = "onBlockPlace";
    public static final String TRIGGER_RIGHT_CLICK = "onRightClick";
    public static final String TRIGGER_ITEM_USE = "onItemUse";
    public static final String TRIGGER_CHAT = "onChat";
    public static final String TRIGGER_TICK = "onTick";
    public static final String TRIGGER_DAMAGE_TAKEN = "onDamageTaken";

    private static final int TICKS_PER_SECOND = 20;

    /** trigger → modId → Skript-JSON-Objekte. */
    private final Map<String, Map<String, List<JsonObject>>> index = new HashMap<>();
    private final LegkoraModRegistry registry;

    public EventDispatcher(LegkoraModRegistry registry) {
        this.registry = registry;
    }

    // ---------- Registrierung ----------

    public synchronized void register(LegkoraModEntry entry) {
        unregister(entry.id());
        JsonObject raw = entry.rawJson();
        if (!raw.has("scripts") || !raw.get("scripts").isJsonArray()) {
            return;
        }
        for (JsonElement el : raw.getAsJsonArray("scripts")) {
            if (!el.isJsonObject()) continue;
            JsonObject script = el.getAsJsonObject();
            String trigger = str(script, "trigger");
            if (trigger == null || trigger.isBlank()) continue;
            index.computeIfAbsent(trigger, k -> new HashMap<>())
                    .computeIfAbsent(entry.id(), k -> new CopyOnWriteArrayList<>())
                    .add(script);
        }
    }

    public synchronized void unregister(LegkoraModEntry entry) {
        if (entry != null) {
            unregister(entry.id());
        }
    }

    public synchronized void unregister(String modId) {
        for (Map<String, List<JsonObject>> perMod : index.values()) {
            perMod.remove(modId);
        }
    }

    public synchronized void clear() {
        index.clear();
    }

    // ---------- Auslösen ----------

    /**
     * Feuert alle Skripte des Mods aus {@code ctx.entry} mit dem Trigger.
     * Der Aufrufer erzeugt einen Kontext pro Mod (siehe Fabric-Hooks).
     */
    public void fire(String trigger, ExecutionContext ctx) {
        if (trigger == null || ctx == null || ctx.entry == null) {
            return;
        }
        Map<String, List<JsonObject>> perMod;
        synchronized (this) {
            Map<String, List<JsonObject>> m = index.get(trigger);
            if (m == null) return;
            perMod = Map.copyOf(m);
        }
        List<JsonObject> scripts = perMod.get(ctx.entry.id());
        if (scripts == null || scripts.isEmpty()) {
            return;
        }
        for (JsonObject script : scripts) {
            // onItemUse: Wenn das Skript ein "onUse"-Feld hat, nur für das
            // passende Item feuern (Item-ID endet auf "_<onUse>", Loader-Präfix g_<mod>_).
            if (TRIGGER_ITEM_USE.equals(trigger) && ctx.item != null) {
                String onUse = str(script, "onUse");
                if (onUse != null && !onUse.isBlank()) {
                    String simple = ctx.item.substring(ctx.item.indexOf(':') + 1);
                    if (!simple.equals(onUse) && !simple.endsWith("_" + onUse)) {
                        continue;
                    }
                }
            }
            JsonElement bodyEl = script.get("body");
            JsonArray body = bodyEl != null && bodyEl.isJsonArray() ? bodyEl.getAsJsonArray() : new JsonArray();
            try {
                ScriptRunner.runBody(body, ctx);
            } catch (Exception e) {
                Legkora.LOGGER.warn("[Legkora:{}] Trigger '{}' fehlgeschlagen: {}",
                        ctx.entry.id(), trigger, e.toString());
            }
        }
    }

    // ---------- Fabric-Anbindung ----------

    /** Registriert alle Server-Hooks. Einmalig beim Mod-Init aufrufen. */
    public static void registerFabricHooks() {
        // Durch Übergabe des statischen Registries (späte Bindung) bleibt reload() wirksam.

        // ---- Spieler beitritt / verlässt ----
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            for (LegkoraModEntry entry : LegkoraMod.registry().loaded()) {
                if (!LegkoraMod.registry().isEnabled(entry.id())) continue;
                ExecutionContext ctx = new ExecutionContext(entry, GameAPIRegistry.get(),
                        LegkoraMod.registry().variables());
                ctx.player = new PlayerRef(handler.player.getUUID(),
                        handler.player.getName().getString());
                LegkoraMod.registry().dispatcher().fire(TRIGGER_PLAYER_JOIN, ctx);
            }
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            for (LegkoraModEntry entry : LegkoraMod.registry().loaded()) {
                if (!LegkoraMod.registry().isEnabled(entry.id())) continue;
                ExecutionContext ctx = new ExecutionContext(entry, GameAPIRegistry.get(),
                        LegkoraMod.registry().variables());
                ctx.player = new PlayerRef(handler.player.getUUID(),
                        handler.player.getName().getString());
                LegkoraMod.registry().dispatcher().fire(TRIGGER_PLAYER_LEAVE, ctx);
            }
        });

        // ---- Block abbauen ----
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (!(player instanceof ServerPlayer spe) || world.isClientSide()) return;
            for (LegkoraModEntry entry : LegkoraMod.registry().loaded()) {
                if (!LegkoraMod.registry().isEnabled(entry.id())) continue;
                ExecutionContext ctx = new ExecutionContext(entry, GameAPIRegistry.get(),
                        LegkoraMod.registry().variables());
                ctx.player = new PlayerRef(spe.getUUID(), spe.getName().getString());
                ctx.block = blockId(world, pos, state);
                ctx.x = pos.getX();
                ctx.y = pos.getY();
                ctx.z = pos.getZ();
                LegkoraMod.registry().dispatcher().fire(TRIGGER_BLOCK_BREAK, ctx);
            }
        });

        // ---- Rechtsklick auf Block + Block-Platzieren (Näherung: BlockItem in Hand) ----
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (!(player instanceof ServerPlayer spe) || world.isClientSide()) return InteractionResult.PASS;
            BlockHitResult hit = hitResult;
            var pos = hit.getBlockPos();
            var state = world.getBlockState(pos);
            ItemStack stack = spe.getItemInHand(hand);
            for (LegkoraModEntry entry : LegkoraMod.registry().loaded()) {
                if (!LegkoraMod.registry().isEnabled(entry.id())) continue;
                // onRightClick: geklickter Block
                ExecutionContext ctx = new ExecutionContext(entry, GameAPIRegistry.get(),
                        LegkoraMod.registry().variables());
                ctx.player = new PlayerRef(spe.getUUID(), spe.getName().getString());
                ctx.block = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                ctx.x = pos.getX();
                ctx.y = pos.getY();
                ctx.z = pos.getZ();
                LegkoraMod.registry().dispatcher().fire(TRIGGER_RIGHT_CLICK, ctx);
                // onBlockPlace (Näherung): Spieler hält einen Block in der Hand
                if (stack.getItem() instanceof BlockItem bi) {
                    ctx.block = net.minecraft.core.registries.BuiltInRegistries.BLOCK
                            .getKey(bi.getBlock()).toString();
                    var targetPos = pos.relative(hit.getDirection());
                    ctx.x = targetPos.getX();
                    ctx.y = targetPos.getY();
                    ctx.z = targetPos.getZ();
                    LegkoraMod.registry().dispatcher().fire(TRIGGER_BLOCK_PLACE, ctx);
                }
            }
            return InteractionResult.PASS;
        });

        // ---- Item benutzen ----
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (!(player instanceof ServerPlayer spe) || world.isClientSide()) {
                return InteractionResult.PASS;
            }
            ItemStack stack = spe.getItemInHand(hand);
            // Nur die Mods feuern, zu deren eigenem Item der Gegenstand gehört -
            // sonst bekommen alle Mods den onItemUse-Trigger (auch bei Vanilla-Items).
            if (!(stack.getItem() instanceof de.legkora.loader.registry.LegkoraGenericItem gi)) {
                return InteractionResult.PASS;
            }
            LegkoraModEntry owner = LegkoraMod.registry().get(gi.legkoraModId());
            if (owner == null || !LegkoraMod.registry().isEnabled(owner.id())) {
                return InteractionResult.PASS;
            }
            ExecutionContext ctx = new ExecutionContext(owner, GameAPIRegistry.get(),
                    LegkoraMod.registry().variables());
            ctx.player = new PlayerRef(spe.getUUID(), spe.getName().getString());
            ctx.item = net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .getKey(stack.getItem()).toString();
            LegkoraMod.registry().dispatcher().fire(TRIGGER_ITEM_USE, ctx);
            return InteractionResult.PASS;
        });

        // ---- Chat ----
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> {
            ServerPlayer spe = sender;
            if (spe == null) return;
            for (LegkoraModEntry entry : LegkoraMod.registry().loaded()) {
                if (!LegkoraMod.registry().isEnabled(entry.id())) continue;
                ExecutionContext ctx = new ExecutionContext(entry, GameAPIRegistry.get(),
                        LegkoraMod.registry().variables());
                ctx.player = new PlayerRef(spe.getUUID(), spe.getName().getString());
                ctx.message = message.signedContent();
                LegkoraMod.registry().dispatcher().fire(TRIGGER_CHAT, ctx);
            }
        });

        // ---- Tod ----
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
            if (!(entity instanceof ServerPlayer spe)) return;
            for (LegkoraModEntry entry : LegkoraMod.registry().loaded()) {
                if (!LegkoraMod.registry().isEnabled(entry.id())) continue;
                ExecutionContext ctx = new ExecutionContext(entry, GameAPIRegistry.get(),
                        LegkoraMod.registry().variables());
                ctx.player = new PlayerRef(spe.getUUID(), spe.getName().getString());
                ctx.cause = damageSource.getMsgId();
                ctx.source = damageSource.getMsgId();
                LegkoraMod.registry().dispatcher().fire(TRIGGER_PLAYER_DEATH, ctx);
            }
        });

        // ---- Schaden ----
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, damageSource, baseDamageTaken, damageTaken, blocked) -> {
            if (!(entity instanceof ServerPlayer spe)) return;
            for (LegkoraModEntry entry : LegkoraMod.registry().loaded()) {
                if (!LegkoraMod.registry().isEnabled(entry.id())) continue;
                ExecutionContext ctx = new ExecutionContext(entry, GameAPIRegistry.get(),
                        LegkoraMod.registry().variables());
                ctx.player = new PlayerRef(spe.getUUID(), spe.getName().getString());
                ctx.amount = damageTaken;
                ctx.source = damageSource.getMsgId();
                LegkoraMod.registry().dispatcher().fire(TRIGGER_DAMAGE_TAKEN, ctx);
            }
        });

        // ---- onTick: alle 20 Server-Ticks (1 Sekunde) ----
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % TICKS_PER_SECOND != 0) {
                return;
            }
            for (LegkoraModEntry entry : LegkoraMod.registry().loaded()) {
                if (!LegkoraMod.registry().isEnabled(entry.id())) continue;
                ExecutionContext ctx = new ExecutionContext(entry, GameAPIRegistry.get(),
                        LegkoraMod.registry().variables());
                LegkoraMod.registry().dispatcher().fire(TRIGGER_TICK, ctx);
            }
        });

        Legkora.LOGGER.info("[Legkora] Fabric-Ereignis-Hooks registriert");
    }

    private static String blockId(Level world, net.minecraft.core.BlockPos pos,
                                  net.minecraft.world.level.block.state.BlockState state) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .getKey(state.getBlock()).toString();
    }

    private static String str(JsonObject o, String key) {
        if (o == null || !o.has(key) || o.get(key).isJsonNull() || !o.get(key).isJsonPrimitive()) {
            return null;
        }
        return o.get(key).getAsString();
    }
}
