package fr.arcadia.arcadiapatchcreate.runtime;

import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.fluids.transfer.FillingRecipe;
import fr.arcadia.arcadiapatchcreate.ArcadiaPatchCreate;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;

/**
 * Filling recipes grouped by the items they can accept, in their original order.
 *
 * <p>An item waiting under a spout that cannot fill it is asked about on every tick, and Create
 * scans every filling recipe each time. The index only leaves out recipes whose plain ingredient
 * cannot contain the item. The remaining ones are still tested, so no answer is ever stored.
 *
 * <p>Server thread only.
 */
public final class SpoutRecipeIndex {

    private static RecipeManager indexedManager;
    private static Object indexedRecipes;
    private static Map<Item, List<RecipeHolder<FillingRecipe>>> byItem = Map.of();
    /** Recipes that must be tested against every item. */
    private static List<RecipeHolder<FillingRecipe>> unindexable = List.of();
    private static boolean failed;

    private SpoutRecipeIndex() {
    }

    /** Tags decide what an ingredient contains, so a tag reload always drops the index. */
    public static void invalidate() {
        indexedManager = null;
        indexedRecipes = null;
        byItem = Map.of();
        unindexable = List.of();
        failed = false;
    }

    /** The first matching recipe, or null when Create must do the lookup itself. */
    public static Optional<?> find(Object recipeType, RecipeInput input, Level level) {
        if (!PatchModule.SPOUT.isEffective()
            || recipeType != AllRecipeTypes.FILLING
            || !(input instanceof SingleRecipeInput single)
            || single.isEmpty()
            || !(level instanceof ServerLevel server)
            || !server.getServer().isSameThread()) {
            return null;
        }
        RecipeManager manager = level.getRecipeManager();
        if ((manager != indexedManager || manager.getRecipes() != indexedRecipes) && !failed) {
            rebuild(manager);
        }
        if (failed) {
            PatchRuntime.incrementSpoutFallbacks();
            return null;
        }
        PatchRuntime.incrementSpoutLookups();
        for (RecipeHolder<FillingRecipe> holder : byItem.getOrDefault(single.item().getItem(), unindexable)) {
            if (holder.value().matches(single, level)) {
                return Optional.of(holder);
            }
        }
        return Optional.empty();
    }

    private static void rebuild(RecipeManager manager) {
        try {
            Object recipes = manager.getRecipes();
            if (recipes != manager.getRecipes()) {
                // Another mod builds a new view on every call: the index would be rebuilt each tick.
                throw new IllegalStateException("the recipe view is not stable");
            }
            RecipeType<FillingRecipe> type = AllRecipeTypes.FILLING.getType();
            Map<Item, List<RecipeHolder<FillingRecipe>>> index = new IdentityHashMap<>();
            List<RecipeHolder<FillingRecipe>> always = new ArrayList<>();
            for (RecipeHolder<FillingRecipe> holder : manager.getAllRecipesFor(type)) {
                Set<Item> items = acceptedItems(holder.value());
                if (items == null) {
                    index.values().forEach(list -> list.add(holder));
                    always.add(holder);
                } else {
                    // A new item starts with the earlier unindexable recipes, which keeps the order.
                    items.forEach(item -> index.computeIfAbsent(item, key -> new ArrayList<>(always)).add(holder));
                }
            }
            byItem = index;
            unindexable = always;
            indexedManager = manager;
            indexedRecipes = recipes;
            PatchRuntime.incrementSpoutIndexBuilds();
        } catch (RuntimeException | LinkageError exception) {
            invalidate();
            failed = true;
            ArcadiaPatchCreate.LOGGER.warn(
                "[ArcadiaPatchCreate] Spout index unavailable until the next reload, using Create's lookup.", exception);
        }
    }

    /** The items a recipe can accept, or null when only the recipe itself can tell. */
    private static Set<Item> acceptedItems(FillingRecipe recipe) {
        if (recipe.getClass() != FillingRecipe.class || recipe.getIngredients().isEmpty()) {
            return null;
        }
        Ingredient ingredient = recipe.getIngredients().getFirst();
        if (ingredient.getClass() != Ingredient.class || ingredient.isCustom()) {
            return null;
        }
        Set<Item> items = new LinkedHashSet<>();
        for (ItemStack stack : ingredient.getItems()) {
            items.add(stack.getItem());
        }
        return items;
    }
}
