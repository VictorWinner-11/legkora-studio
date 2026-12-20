package de.legkora.loader.registry;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import de.legkora.loader.Legkora;
import de.legkora.loader.model.LegkoraModEntry;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeMap;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.item.crafting.ShapelessRecipe;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;

/**
 * <b>Experimentell:</b> Registriert {@code recipes} aus .legkora-Dateien zur Laufzeit,
 * indem die Rezept-Map des {@link RecipeManager} per Reflection ergänzt wird.
 *
 * <p>Scheitert die Injektion (z. B. wegen obfuskierter Feldnamen in Produktion), wird
 * das einmalig geloggt und die Rezepte der betreffenden Mods sind einfach nicht verfügbar -
 * der Rest des Mods funktioniert unbeeinträchtigt.
 */
public final class LegkoraRecipeRegistrar {

    private static boolean injectionFailedLogged;

    private LegkoraRecipeRegistrar() {
    }

    public static void registerRecipes(MinecraftServer server, LegkoraModRegistry registry) {
        RecipeManager manager = server.getRecipeManager();
        if (manager == null) {
            return;
        }
        int registered = 0;
        for (LegkoraModEntry entry : registry.loaded()) {
            JsonObject raw = entry.rawJson();
            if (!raw.has("recipes") || !raw.get("recipes").isJsonArray()) {
                continue;
            }
            int index = 0;
            for (JsonElement el : raw.getAsJsonArray("recipes")) {
                if (!el.isJsonObject()) continue;
                index++;
                try {
                    RecipeHolder<?> holder = buildRecipe(entry.id(), index, el.getAsJsonObject());
                    if (holder != null && inject(manager, holder)) {
                        registered++;
                    }
                } catch (Exception e) {
                    Legkora.LOGGER.warn("[Legkora:{}] Rezept #{} konnte nicht registriert werden: {}",
                            entry.id(), index, e.getMessage());
                }
            }
        }
        if (registered > 0) {
            Legkora.LOGGER.info("[Legkora] {} Rezept(e) registriert", registered);
        }
        diagnose(server);
    }

    /** TEMP: Prüft beim Weltstart, ob die injizierten Rezepte wirklich auffindbar sind. */
    private static void diagnose(MinecraftServer server) {
        try {
            var overworld = server.overworld();
            if (overworld == null) {
                return;
            }
            // Blitzstab-Raster: Blitzableiter oben rechts, zwei Blaze-Stäbe diagonal
            java.util.List<ItemStack> grid = new java.util.ArrayList<>();
            for (int i = 0; i < 9; i++) grid.add(ItemStack.EMPTY);
            grid.set(2, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("minecraft:lightning_rod"))));
            grid.set(4, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("minecraft:blaze_rod"))));
            grid.set(6, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("minecraft:blaze_rod"))));
            CraftingInput input = CraftingInput.of(3, 3, grid);
            var found = server.getRecipeManager().getRecipeFor(
                    net.minecraft.world.item.crafting.RecipeType.CRAFTING, input, overworld);
            Legkora.LOGGER.info("[Legkora] DIAG Blitzstab-Crafting: {}",
                    found.map(h -> h.id().identifier().toString()).orElse("NICHT GEFUNDEN"));

            // Ei-Raster: Spawn-Ei oben links
            java.util.List<ItemStack> grid2 = new java.util.ArrayList<>();
            for (int i = 0; i < 9; i++) grid2.add(ItemStack.EMPTY);
            grid2.set(0, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse("minecraft:allay_spawn_egg"))));
            var found2 = server.getRecipeManager().getRecipeFor(
                    net.minecraft.world.item.crafting.RecipeType.CRAFTING, CraftingInput.of(3, 3, grid2), overworld);
            Legkora.LOGGER.info("[Legkora] DIAG Ei-Crafting: {}",
                    found2.map(h -> h.id().identifier().toString()).orElse("NICHT GEFUNDEN"));
        } catch (Throwable t) {
            Legkora.LOGGER.warn("[Legkora] DIAG fehlgeschlagen: {}", t.toString());
        }
    }

    // ---------- Rezept-Bau ----------

    private static RecipeHolder<?> buildRecipe(String modId, int index, JsonObject recipe) {
        String type = recipe.has("type") ? recipe.get("type").getAsString() : "";
        // Ergebnis kann zwei Formen haben:
        //  - Objekt: {"item": "minecraft:egg", "count": 2}   (Loader-Format)
        //  - String: "minecraft:egg" + "count" auf Rezept-Ebene (Studio-Export)
        ItemStack result;
        JsonElement resEl = recipe.get("result");
        if (resEl != null && resEl.isJsonObject()) {
            result = buildResult(modId, resEl.getAsJsonObject());
        } else if (resEl != null && resEl.isJsonPrimitive()) {
            int count = recipe.has("count") ? recipe.get("count").getAsInt() : 1;
            JsonObject obj = new JsonObject();
            obj.addProperty("item", resEl.getAsString());
            obj.addProperty("count", Math.max(1, count));
            result = buildResult(modId, obj);
        } else {
            result = ItemStack.EMPTY;
        }
        Identifier id = Identifier.parse(Legkora.MOD_ID + ":auto_" + sanitize(modId) + "_" + index);

        return switch (type) {
            case "shaped" -> buildShaped(id, recipe, result);
            case "shapeless" -> buildShapeless(id, recipe, result);
            default -> null;
        };
    }

    private static RecipeHolder<ShapedRecipe> buildShaped(Identifier id, JsonObject recipe, ItemStack result) {
        JsonArray patternArr = recipe.getAsJsonArray("pattern");
        var rows = new java.util.ArrayList<String>();
        for (JsonElement el : patternArr) {
            rows.add(el.getAsString());
        }

        Map<Character, Ingredient> key = new HashMap<>();
        if (recipe.has("key") && recipe.get("key").isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : recipe.getAsJsonObject("key").entrySet()) {
                if (e.getKey().length() != 1) continue;
                Ingredient ing = ingredientOf(e.getValue().getAsString());
                if (ing != null) {
                    key.put(e.getKey().charAt(0), ing);
                }
            }
        }

        ShapedRecipePattern pattern = ShapedRecipePattern.of(key, rows);
        ShapedRecipe shaped = new ShapedRecipe(new Recipe.CommonInfo(true),
                new CraftingRecipe.CraftingBookInfo(CraftingBookCategory.MISC, ""),
                pattern, ItemStackTemplate.fromNonEmptyStack(result));
        return new RecipeHolder<>(recipeKey(id), shaped);
    }

    private static RecipeHolder<ShapelessRecipe> buildShapeless(Identifier id, JsonObject recipe, ItemStack result) {
        NonNullList<Ingredient> ingredients = NonNullList.create();
        for (JsonElement el : recipe.getAsJsonArray("ingredients")) {
            Ingredient ing = ingredientOf(el.getAsString());
            if (ing != null) {
                ingredients.add(ing);
            }
        }
        ShapelessRecipe shapeless = new ShapelessRecipe(new Recipe.CommonInfo(true),
                new CraftingRecipe.CraftingBookInfo(CraftingBookCategory.MISC, ""),
                ItemStackTemplate.fromNonEmptyStack(result), ingredients);
        return new RecipeHolder<>(recipeKey(id), shapeless);
    }

    /** MC 26.4: RecipeHolder verlangt einen ResourceKey statt Identifier. */
    private static ResourceKey<Recipe<?>> recipeKey(Identifier id) {
        return ResourceKey.create(Registries.RECIPE, id);
    }

    private static ItemStack buildResult(String modId, JsonObject result) {
        if (result == null || !result.has("item")) {
            return ItemStack.EMPTY;
        }
        String item = result.get("item").getAsString();
        int count = result.has("count") ? result.get("count").getAsInt() : 1;
        Item resolved = resolveItem(item);
        if (resolved == null) {
            Legkora.LOGGER.warn("[Legkora:{}] Rezept-Ergebnis '{}' unbekannt", modId, item);
            return ItemStack.EMPTY;
        }
        return new ItemStack(resolved, Math.max(1, count));
    }

    private static Ingredient ingredientOf(String spec) {
        if (spec == null || spec.isBlank()) {
            return null;
        }
        Item resolved = resolveItem(spec);
        return resolved == null ? null : Ingredient.of(resolved);
    }

    private static Item resolveItem(String spec) {
        String s = spec.trim();
        if (!s.contains(":")) {
            Item pooled = LegkoraItemBlockRegistrar.findItem(s);
            if (pooled != null) return pooled;
            s = "minecraft:" + s;
        } else {
            String ns = s.substring(0, s.indexOf(':'));
            String path = s.substring(s.indexOf(':') + 1);
            Item pooled = LegkoraItemBlockRegistrar.getItem(ns, path);
            if (pooled != null) return pooled;
        }
        try {
            return BuiltInRegistries.ITEM.getValue(Identifier.parse(s));
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- Injektion (experimentell) ----------

    /**
     * MC 26.4: Der RecipeManager hält die Rezepte in einem {@code RecipeMap}-Objekt
     * (Feld „recipes") mit {@code byType}-Multimap und {@code byKey}-Map. Beide werden
     * ergänzt - Crafting fragt über {@code byType} ab.
     */
    private static boolean inject(RecipeManager manager, RecipeHolder<?> holder) {
        try {
            Field recipesF = RecipeManager.class.getDeclaredField("recipes");
            recipesF.setAccessible(true);
            Object mapObj = recipesF.get(manager);
            if (!(mapObj instanceof RecipeMap)) {
                logInjectionFailure("recipes ist kein RecipeMap");
                return false;
            }
            // MC 26.4: RecipeMap enthält ImmutableMultimap/ImmutableMap - anlegen geht
            // nicht. Deshalb: veränderliche Kopien erzeugen, alten Inhalt übernehmen,
            // Rezept ergänzen und Felder zurückschreiben.
            Field byTypeF = RecipeMap.class.getDeclaredField("byType");
            byTypeF.setAccessible(true);
            Object byTypeObj = byTypeF.get(mapObj);
            if (!(byTypeObj instanceof com.google.common.collect.Multimap<?, ?> byTypeOld)) {
                logInjectionFailure("RecipeMap.byType ist keine Multimap");
                return false;
            }
            com.google.common.collect.LinkedListMultimap<Object, Object> byType =
                    com.google.common.collect.LinkedListMultimap.create();
            byType.putAll((com.google.common.collect.Multimap) byTypeOld);

            Field byKeyF = RecipeMap.class.getDeclaredField("byKey");
            byKeyF.setAccessible(true);
            Object byKeyObj = byKeyF.get(mapObj);
            if (!(byKeyObj instanceof Map<?, ?> byKeyOld)) {
                logInjectionFailure("RecipeMap.byKey ist keine Map");
                return false;
            }
            Map<Object, Object> byKey = new java.util.HashMap<>(byKeyOld);

            byType.put(net.minecraft.world.item.crafting.RecipeType.CRAFTING, holder);
            byKey.put(holder.id(), holder);
            byTypeF.set(mapObj, byType);
            byKeyF.set(mapObj, byKey);
            return true;
        } catch (Throwable t) {
            logInjectionFailure(t.getClass().getSimpleName() + ": " + t.getMessage());
            return false;
        }
    }

    private static void logInjectionFailure(String reason) {
        if (!injectionFailedLogged) {
            injectionFailedLogged = true;
            Legkora.LOGGER.warn("[Legkora] Rezept-Injektion nicht möglich ({}). " +
                    "Rezepte aus .legkora-Dateien sind in dieser Version deaktiviert.", reason);
        }
    }

    private static String sanitize(String id) {
        return id == null ? "" : id.toLowerCase().replaceAll("[^a-z0-9_]", "_");
    }
}
