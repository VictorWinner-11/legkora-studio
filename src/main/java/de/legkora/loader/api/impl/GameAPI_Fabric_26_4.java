package de.legkora.loader.api.impl;

import com.google.gson.JsonObject;
import de.legkora.loader.Legkora;
import de.legkora.loader.api.GameAPI;
import de.legkora.loader.api.PlayerRef;
import de.legkora.loader.api.Position;
import de.legkora.loader.interpreter.ExecutionContext;
import de.legkora.loader.registry.LegkoraItemBlockRegistrar;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Fabric-Implementierung der {@link GameAPI} fÃ¼r Minecraft 26.4 (Mojang-Mappings).
 * Alle Aufrufe laufen serverseitig; ohne laufenden Server sind sie wirkungslos.
 */
public final class GameAPI_Fabric_26_4 implements GameAPI {

    private static final double MAX_INTERACTION_DISTANCE = 5.0;

    // ---------- interne Helfer ----------

    private static MinecraftServer server() {
        MinecraftServer server = de.legkora.loader.LegkoraMod.getServer();
        if (server == null) {
            throw new IllegalStateException("Kein Server aktiv (GameAPI nur serverseitig nutzbar)");
        }
        return server;
    }

    private static ServerLevel overworld() {
        return server().overworld();
    }

    private static ServerPlayer unwrap(PlayerRef p) {
        if (p == null || p.uuid() == null) {
            throw new IllegalArgumentException("Kein Spieler angegeben");
        }
        ServerPlayer spe = server().getPlayerList().getPlayer(p.uuid());
        if (spe == null) {
            throw new IllegalArgumentException("Spieler nicht online: " + p.name());
        }
        return spe;
    }

    private static Identifier id(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (!s.contains(":")) {
            s = "minecraft:" + s;
        }
        return Identifier.parse(s);
    }

    private static ServerLevel levelOf(ServerPlayer spe) {
        return spe.level();
    }

    // ---------- Spieler ----------

    @Override
    public double getHealth(PlayerRef p) {
        return unwrap(p).getHealth();
    }

    @Override
    public void setHealth(PlayerRef p, double v) {
        ServerPlayer spe = unwrap(p);
        spe.setHealth((float) Math.max(0.0, Math.min(v, spe.getMaxHealth())));
    }

    @Override
    public int getFoodLevel(PlayerRef p) {
        return unwrap(p).getFoodData().getFoodLevel();
    }

    @Override
    public String getGamemode(PlayerRef p) {
        GameType type = unwrap(p).gameMode.getGameModeForPlayer();
        return type.getName();
    }

    @Override
    public Position getPosition(PlayerRef p) {
        ServerPlayer spe = unwrap(p);
        Vec3 pos = spe.position();
        return new Position(pos.x, pos.y, pos.z);
    }

    @Override
    public void teleport(PlayerRef p, double x, double y, double z) {
        ServerPlayer spe = unwrap(p);
        spe.teleportTo(overworld(), x, y, z, Set.<Relative>of(), spe.getYRot(), spe.getXRot(), false);
    }

    @Override
    public void sendMessage(PlayerRef p, String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        unwrap(p).sendSystemMessage(net.minecraft.network.chat.Component.literal(text));
    }

    @Override
    public void giveItem(PlayerRef p, String item, int count) {
        ServerPlayer spe = unwrap(p);
        Item resolved = resolveItem(item);
        int amount = Math.max(1, count);
        while (amount > 0) {
            int stackSize = Math.min(amount, Math.min(resolved.getDefaultMaxStackSize(), 64));
            ItemStack stack = new ItemStack(resolved, stackSize);
            if (!spe.getInventory().add(stack)) {
                spe.drop(stack, false, Prediction.SERVER_ONLY);
            }
            amount -= stackSize;
        }
    }

    @Override
    public void removeItem(PlayerRef p, String item, int count) {
        ServerPlayer spe = unwrap(p);
        Item resolved = resolveItem(item);
        int remaining = Math.max(0, count);
        for (int slot = 0; slot < spe.getInventory().getContainerSize() && remaining > 0; slot++) {
            ItemStack stack = spe.getInventory().getItem(slot);
            if (!stack.isEmpty() && stack.getItem() == resolved) {
                int take = Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
            }
        }
        spe.getInventory().setChanged();
    }

    @Override
    public void damage(PlayerRef p, double amount) {
        ServerPlayer spe = unwrap(p);
        ServerLevel level = spe.level();
        spe.hurtServer(level, level.damageSources().generic(), (float) amount);
    }

    @Override
    public void giveEffect(PlayerRef p, String effect, int duration, int amplifier) {
        ServerPlayer spe = unwrap(p);
        Holder<MobEffect> effectHolder = BuiltInRegistries.MOB_EFFECT.get(id(effect)).orElse(null);
        if (effectHolder == null) {
            throw new IllegalArgumentException("Unbekannter Effekt: " + effect);
        }
        spe.addEffect(new MobEffectInstance(effectHolder, Math.max(1, duration) * 20, Math.max(0, amplifier)));
    }

    @Override
    public void openInventory(PlayerRef p) {
        ServerPlayer spe = unwrap(p);
        // Best-Effort: Inventar-Öffnen ist clientseitig nicht direkt triggerbar;
        // wir schließen ein offenes Container-Menu, damit das Inventar aufgefrischt wird.
        spe.doCloseContainer();
    }

    @Override
    public PlayerRef getPlayerByName(String name) {
        ServerPlayer spe = server().getPlayerList().getPlayerByName(name);
        if (spe == null) {
            return null;
        }
        return new PlayerRef(spe.getUUID(), spe.getName().getString());
    }

    // ---------- Welt ----------

    @Override
    public void placeBlock(Position pos, String blockId) {
        Block block = resolveBlock(blockId);
        if (block == null) {
            throw new IllegalArgumentException("Unbekannter Block: " + blockId);
        }
        BlockState state = block.defaultBlockState();
        overworld().setBlock(pos.blockPos(), state, 3);
    }

    @Override
    public void breakBlock(Position pos) {
        BlockPos bp = pos.blockPos();
        if (!overworld().getBlockState(bp).isAir()) {
            overworld().destroyBlock(bp, true);
        }
    }

    @Override
    public void strikeLightning(Position pos) {
        LightningBolt lightning = EntityTypes.LIGHTNING_BOLT.create(overworld(), EntitySpawnReason.MOB_SUMMONED);
        if (lightning == null) {
            return;
        }
        lightning.snapTo(pos.x(), pos.y(), pos.z());
        overworld().addFreshEntity(lightning);
    }

    @Override
    public void spawnFirework(Position pos) {
        FireworkRocketEntity firework =
                new FireworkRocketEntity(overworld(), pos.x(), pos.y(), pos.z(), ItemStack.EMPTY);
        overworld().addFreshEntity(firework);
        overworld().sendParticles(ParticleTypes.FIREWORK, pos.x(), pos.y(), pos.z(), 10, 0.2, 0.2, 0.2, 0.01);
    }

    @Override
    public void playSound(Position pos, String sound, float volume, float pitch) {
        SoundEvent soundEvent = BuiltInRegistries.SOUND_EVENT.getValue(id(sound));
        if (soundEvent == null) {
            Legkora.LOGGER.warn("[Legkora] Unbekannter Sound: {}", sound);
            return;
        }
        overworld().playSound(null, pos.blockPos(), soundEvent, SoundSource.PLAYERS,
                volume <= 0 ? 1.0f : volume, pitch <= 0 ? 1.0f : pitch);
    }

    @Override
    public long getWorldTime() {
        return overworld().getOverworldClockTime();
    }

    @Override
    public String getWeather() {
        ServerLevel level = overworld();
        if (level.isThundering()) {
            return "thunder";
        }
        return level.isRaining() ? "rain" : "clear";
    }

    @Override
    public String getDimension() {
        return overworld().dimension().identifier().toString();
    }

    // ---------- Funktionen (Wert-Block "call") ----------

    @Override
    public Object callFunction(String name, JsonObject params, ExecutionContext ctx) {
        if (name == null) {
            throw new IllegalArgumentException("call ohne function");
        }
        switch (name) {
            case "getBlockAt": {
                int x = (int) Math.floor(numOf(params, "x", ctx));
                int y = (int) Math.floor(numOf(params, "y", ctx));
                int z = (int) Math.floor(numOf(params, "z", ctx));
                BlockState state = overworld().getBlockState(new BlockPos(x, y, z));
                return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
            }
            case "getTargetBlock": {
                if (ctx.player == null) {
                    return "";
                }
                ServerPlayer spe = unwrap(ctx.player);
                HitResult hit = spe.pick(MAX_INTERACTION_DISTANCE, 1.0f, false);
                if (hit.getType() == HitResult.Type.BLOCK && hit instanceof BlockHitResult bhr) {
                    BlockState state = overworld().getBlockState(bhr.getBlockPos());
                    return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                }
                return "";
            }
            case "getTargetBlockPos": {
                if (ctx.player == null) {
                    return Map.of();
                }
                ServerPlayer spe = unwrap(ctx.player);
                HitResult hit = spe.pick(MAX_INTERACTION_DISTANCE, 1.0f, false);
                if (hit.getType() == HitResult.Type.BLOCK && hit instanceof BlockHitResult bhr) {
                    var bp = bhr.getBlockPos();
                    return Map.of("x", (double) bp.getX(), "y", (double) bp.getY(), "z", (double) bp.getZ());
                }
                return Map.of();
            }
            case "getPlayerByName": {
                String target = stringOf(params, "name", ctx);
                PlayerRef ref = getPlayerByName(target);
                return ref != null ? ref.name() : "";
            }
            case "getOnlinePlayers": {
                return server().getPlayerList().getPlayerCount();
            }
            case "getItemInHand": {
                if (ctx.player == null) {
                    return "";
                }
                ServerPlayer spe = unwrap(ctx.player);
                ItemStack stack = spe.getItemInHand(InteractionHand.MAIN_HAND);
                if (stack.isEmpty()) {
                    return "";
                }
                return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            }
            default:
                throw new IllegalArgumentException("Unbekannte Funktion: " + name);
        }
    }

    // ---------- Item-/Block-AuflÃ¶sung ----------

    /**
     * AuflÃ¶sung polymorpher Item-IDs:
     * <ul>
     *   <li>Mit {@code :} â†’ {@code legkora:<id>} (eigener Pool) oder {@code <modId>:<itemId>} (eigener
     *       Pool des Mods, sonst Vanilla-Registry).</li>
     *   <li>Ohne {@code :} â†’ eigener Pool (irgendein Mod), sonst {@code minecraft:<name>}.</li>
     * </ul>
     */
    private Item resolveItem(String spec) {
        String s = spec == null ? "" : spec.trim();
        if (s.isEmpty()) {
            return Items.AIR;
        }
        if (s.contains(":")) {
            int idx = s.indexOf(':');
            String namespace = s.substring(0, idx);
            String path = s.substring(idx + 1);
            Item pooled = LegkoraItemBlockRegistrar.getItem(namespace, path);
            if (pooled != null) {
                return pooled;
            }
            if (namespace.equals("legkora")) {
                Item any = LegkoraItemBlockRegistrar.findItem(path);
                if (any != null) {
                    return any;
                }
            }
            return BuiltInRegistries.ITEM.getValue(id(s));
        }
        Item any = LegkoraItemBlockRegistrar.findItem(s);
        if (any != null) {
            return any;
        }
        return BuiltInRegistries.ITEM.getValue(id(s));
    }

    private Block resolveBlock(String spec) {
        String s = spec == null ? "" : spec.trim();
        if (s.isEmpty()) {
            return Blocks.AIR;
        }
        if (s.contains(":")) {
            int idx = s.indexOf(':');
            String namespace = s.substring(0, idx);
            String path = s.substring(idx + 1);
            Block pooled = LegkoraItemBlockRegistrar.getBlock(namespace, path);
            if (pooled != null) {
                return pooled;
            }
            if (namespace.equals("legkora")) {
                Block any = LegkoraItemBlockRegistrar.findBlock(path);
                if (any != null) {
                    return any;
                }
            }
            return BuiltInRegistries.BLOCK.getValue(id(s));
        }
        Block any = LegkoraItemBlockRegistrar.findBlock(s);
        if (any != null) {
            return any;
        }
        return BuiltInRegistries.BLOCK.getValue(id(s));
    }

    // ---------- Parameter-Helfer fÃ¼r callFunction ----------

    private static double numOf(JsonObject params, String key, ExecutionContext ctx) {
        if (params == null || !params.has(key)) {
            return 0;
        }
        return de.legkora.loader.interpreter.ValueEvaluator.num(
                de.legkora.loader.interpreter.ValueEvaluator.evalEl(params.get(key), ctx));
    }

    private static String stringOf(JsonObject params, String key, ExecutionContext ctx) {
        if (params == null || !params.has(key)) {
            return "";
        }
        return de.legkora.loader.interpreter.ValueEvaluator.str(
                de.legkora.loader.interpreter.ValueEvaluator.evalEl(params.get(key), ctx));
    }
}
