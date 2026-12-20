package de.legkora.loader.registry;

import de.legkora.loader.Legkora;
import de.legkora.loader.api.GameAPIRegistry;
import de.legkora.loader.interpreter.ExecutionContext;
import de.legkora.loader.interpreter.EventDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;


/**
 * Generischer Block aus dem Legkora-Pool: Härte, Lichtlevel, eigener Drop
 * ({@code drops: { item, count, chance }}) und Skript-Trigger
 * {@code onBreak}, {@code onPlace}, {@code onRightClick}.
 */
public class LegkoraGenericBlock extends Block {

    private final String modId;
    private final String blockId;

    public LegkoraGenericBlock(Properties props, String modId, String blockId) {
        super(props);
        this.modId = modId;
        this.blockId = blockId;
    }

    public String legkoraModId() {
        return modId;
    }

    public String legkoraBlockId() {
        return blockId;
    }

    // ---------- Drops ----------

    @Override
    public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state,
                              BlockEntity blockEntity, ItemStack tool) {
        Drop drop = dropConfig();
        if (drop == null) {
            super.playerDestroy(level, player, pos, state, blockEntity, tool);
            return;
        }
        // Eigener Drop mit Chance statt Loot-Tabelle
        level.destroyBlock(pos, false, null, 512);
        if (level.getRandom().nextFloat() <= drop.chance()) {
            ItemStack stack = drop.stack();
            if (!stack.isEmpty()) {
                popResource(level, pos, stack);
            }
        }
        fireScript(EventDispatcher.TRIGGER_BLOCK_BREAK, level, pos, player);
    }

    private Drop dropConfig() {
        var registry = de.legkora.loader.LegkoraMod.registry();
        if (registry == null) return null;
        var entry = registry.get(modId);
        if (entry == null || !entry.rawJson().has("blocks")) return null;
        for (var el : entry.rawJson().getAsJsonArray("blocks")) {
            if (!el.isJsonObject()) continue;
            var obj = el.getAsJsonObject();
            if (!obj.has("id") || !blockId.equals(obj.get("id").getAsString())) continue;
            if (!obj.has("drops") || !obj.get("drops").isJsonObject()) return null;
            var drops = obj.getAsJsonObject("drops");
            String item = drops.has("item") && drops.get("item").isJsonPrimitive() ? drops.get("item").getAsString() : null;
            int count = drops.has("count") ? drops.get("count").getAsInt() : 1;
            double chance = drops.has("chance") ? drops.get("chance").getAsDouble() : 1.0;
            if (chance > 1.0) chance = 1.0;
            return new Drop(modId, item, count, chance);
        }
        return null;
    }

    private record Drop(String modId, String item, int count, double chance) {
        ItemStack stack() {
            if (item == null) return ItemStack.EMPTY;
            // Item-Auflösung ohne Spieler: eigener Pool oder Vanilla-Registry
            try {
                Item resolved = LegkoraItemBlockRegistrar.findItem(item);
                if (resolved == null && item.contains(":")) {
                    String ns = item.substring(0, item.indexOf(':'));
                    String path = item.substring(item.indexOf(':') + 1);
                    resolved = LegkoraItemBlockRegistrar.getItem(ns, path);
                }
                if (resolved == null) {
                    Identifier rl = Identifier.parse(item.contains(":") ? item : "minecraft:" + item);
                    resolved = BuiltInRegistries.ITEM.getValue(rl);
                }
                return new ItemStack(resolved, Math.max(1, count));
            } catch (Exception e) {
                Legkora.LOGGER.warn("[Legkora:{}] Drop-Item '{}' unbekannt", modId, item);
                return ItemStack.EMPTY;
            }
        }
    }

    // ---------- Skript-Trigger ----------

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide()) {
            fireScript(EventDispatcher.TRIGGER_BLOCK_PLACE, level, pos, null);
        }
    }

    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide()) {
            fireScript(EventDispatcher.TRIGGER_BLOCK_BREAK, level, pos, player);
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (!level.isClientSide()) {
            fireScript(EventDispatcher.TRIGGER_RIGHT_CLICK, level, pos, player);
        }
        return super.useWithoutItem(state, level, pos, player, hit);
    }

    private void fireScript(String trigger, Level level, BlockPos pos, Player player) {
        var registry = de.legkora.loader.LegkoraMod.registry();
        if (registry == null) {
            return;
        }
        var entry = registry.get(modId);
        if (entry == null || !registry.isEnabled(modId)) {
            return;
        }
        try {
            ExecutionContext ctx = new ExecutionContext(entry, GameAPIRegistry.get(), registry.variables());
            if (player instanceof ServerPlayer spe) {
                ctx.player = new de.legkora.loader.api.PlayerRef(spe.getUUID(), spe.getName().getString());
            }
            ctx.block = BuiltInRegistries.BLOCK.getKey(this).toString();
            ctx.x = pos.getX();
            ctx.y = pos.getY();
            ctx.z = pos.getZ();
            registry.dispatcher().fire(trigger, ctx);
        } catch (Exception e) {
            Legkora.LOGGER.warn("[Legkora:{}] Skript '{}' fehlgeschlagen: {}", modId, trigger, e.getMessage());
        }
    }
}
