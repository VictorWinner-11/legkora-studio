package de.legkora.loader.registry;

import de.legkora.loader.Legkora;
import de.legkora.loader.interpreter.EventDispatcher;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

/**
 * Generisches Item aus dem Legkora-Pool. Es trägt die Zuordnung zur .legkora-Definition
 * (modId + itemId) und feuert bei Rechtsklick das {@code onItemUse}-Skript.
 *
 * <p>MC 26.4: {@code Item.use} liefert {@link InteractionResult} (statt
 * {@code InteractionResultHolder}); die Seltenheit wird über {@code Properties.rarity}
 * gesetzt (statt {@code getRarity}-Override); Tooltips laufen über
 * {@code appendHoverText(ItemStack, TooltipContext, TooltipDisplay, Consumer, TooltipFlag)}.</p>
 */
public class LegkoraGenericItem extends Item {

    private final String modId;
    private final String itemId;
    private final boolean glow;

    public LegkoraGenericItem(Properties props, String modId, String itemId, String rarity, boolean glow) {
        super(mapRarity(props, rarity));
        this.modId = modId;
        this.itemId = itemId;
        this.glow = glow;
    }

    private static Properties mapRarity(Properties props, String rarity) {
        if (rarity == null) return props;
        return switch (rarity) {
            case "uncommon" -> props.rarity(Rarity.UNCOMMON);
            case "rare" -> props.rarity(Rarity.RARE);
            case "epic" -> props.rarity(Rarity.EPIC);
            default -> props;
        };
    }

    public String legkoraModId() {
        return modId;
    }

    public String legkoraItemId() {
        return itemId;
    }

    // ---------- Anzeige ----------

    @Override
    public boolean isFoil(ItemStack stack) {
        return glow || super.isFoil(stack);
    }

    /** Anzeigename aus der .legkora-Definition (statt legkora:g_<mod>_<id>). */
    @Override
    public Component getName(ItemStack stack) {
        String name = getItemField("name");
        if (name != null && !name.isEmpty()) {
            return Component.literal(name);
        }
        return super.getName(stack);
    }

    private String getItemField(String field) {
        var entry = de.legkora.loader.LegkoraMod.registry() == null
                ? null : de.legkora.loader.LegkoraMod.registry().get(modId);
        if (entry == null || !entry.rawJson().has("items") || !entry.rawJson().get("items").isJsonArray()) {
            return null;
        }
        for (var el : entry.rawJson().getAsJsonArray("items")) {
            if (!el.isJsonObject()) continue;
            var obj = el.getAsJsonObject();
            if (obj.has("id") && itemId.equals(obj.get("id").getAsString())
                    && obj.has(field) && obj.get(field).isJsonPrimitive()) {
                return obj.get(field).getAsString();
            }
        }
        return null;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag) {
        super.appendHoverText(stack, context, display, tooltip, flag);
        var entry = de.legkora.loader.LegkoraMod.registry() == null
                ? null : de.legkora.loader.LegkoraMod.registry().get(modId);
        if (entry != null && entry.rawJson().has("items") && entry.rawJson().get("items").isJsonArray()) {
            for (var el : entry.rawJson().getAsJsonArray("items")) {
                if (!el.isJsonObject()) continue;
                var obj = el.getAsJsonObject();
                if (obj.has("id") && itemId.equals(obj.get("id").getAsString())
                        && obj.has("tooltip") && obj.get("tooltip").isJsonArray()) {
                    for (var line : obj.getAsJsonArray("tooltip")) {
                        if (line.isJsonPrimitive()) {
                            tooltip.accept(Component.literal(line.getAsString()));
                        }
                    }
                }
            }
        }
    }

    // ---------- Skript-Trigger ----------

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (!level.isClientSide()) {
            fireOnItemUse(player);
            return InteractionResult.SUCCESS_SERVER;
        }
        return InteractionResult.SUCCESS;
    }

    private void fireOnItemUse(Player player) {
        var registry = de.legkora.loader.LegkoraMod.registry();
        if (registry == null) {
            return;
        }
        var entry = registry.get(modId);
        if (entry == null || !registry.isEnabled(modId)) {
            return;
        }
        try {
            var ctx = new de.legkora.loader.interpreter.ExecutionContext(entry,
                    de.legkora.loader.api.GameAPIRegistry.get(), registry.variables());
            ctx.player = new de.legkora.loader.api.PlayerRef(player.getUUID(), player.getName().getString());
            ctx.item = BuiltInRegistries.ITEM.getKey(this).toString();
            registry.dispatcher().fire(EventDispatcher.TRIGGER_ITEM_USE, ctx);
        } catch (Exception e) {
            Legkora.LOGGER.warn("[Legkora:{}] onItemUse fehlgeschlagen: {}", modId, e.getMessage());
        }
    }
}
