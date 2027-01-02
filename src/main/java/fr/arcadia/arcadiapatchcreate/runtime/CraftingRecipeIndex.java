package fr.arcadia.arcadiapatchcreate.runtime;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;

/**
 * Crafting recipes grouped by the items that one of their ingredients accepts.
 *
 * <p>Create: Food asks for a crafting recipe on every click on a food block, and the whole list is
 * searched to find nothing most of the time. The index only says when no recipe matches: it leaves
 * out those whose indexed ingredient accepts none of the items, and tests all the others. As soon
 * as one matches, the original search runs and makes the choice. No answer is ever stored.
 *
 * <p>Server thread only.
 */
public final class CraftingRecipeIndex {

    private static RecipeManager indexedManager;
    private static Object indexedRecipes;
    private static Map<Item, List<RecipeHolder<CraftingRecipe>>> byItem = Map.of();
    /** Recipes that must be tested against every input. */
    private static List<RecipeHolder<CraftingRecipe>> unindexable = List.of();

    private CraftingRecipeIndex() {
    }

    /** Tags decide what an ingredient contains, so a tag reload always drops the index. */
    public static void invalidate() {
        indexedManager = null;
        indexedRecipes = null;
        byItem = Map.of();
        unindexable = List.of();
    }

    /** True when no crafting recipe matches, false when the original search must run. */
    public static boolean matchesNothing(RecipeManager manager, RecipeInput input, Level level) {
        if (!PatchModule.CREATE_FOOD_RECIPES.isEffective()
            || !(input instanceof CraftingInput crafting)
            || !(level instanceof ServerLevel server)
            || !server.getServer().isSameThread()) {
            return false;
        }
        if (manager != indexedManager || manager.getRecipes() != indexedRecipes) {
            try {
                rebuild(manager);
            } catch (RuntimeException | LinkageError exception) {
                invalidate();
                PatchModule.CREATE_FOOD_RECIPES.stop("could not index the crafting recipes", exception);
                return false;
            }
        }
        try {
            if (anyCandidateMatches(crafting, level)) {
                return false;
            }
        } catch (RuntimeException exception) {
            // A broken recipe of another mod: the original search decides whether it gets that far.
            return false;
        }
        PatchRuntime.incrementCreateFoodRecipeSkips();
        return true;
    }

    private static boolean anyCandidateMatches(CraftingInput input, Level level) {
        if (anyMatches(unindexable, input, level)) {
            return true;
        }
        Item previous = null;
        for (int slot = 0; slot < input.size(); slot++) {
            Item item = input.getItem(slot).getItem();
            // Several servings of the same food follow each other.
            if (item != previous && anyMatches(byItem.getOrDefault(item, List.of()), input, level)) {
                return true;
            }
            previous = item;
        }
        return false;
    }

    private static boolean anyMatches(List<RecipeHolder<CraftingRecipe>> recipes, CraftingInput input, Level level) {
        for (RecipeHolder<CraftingRecipe> holder : recipes) {
            if (holder.value().matches(input, level)) {
                return true;
            }
        }
        return false;
    }

    private static void rebuild(RecipeManager manager) {
        Object recipes = manager.getRecipes();
        if (recipes != manager.getRecipes()) {
            // Another mod builds a new view on every call: the index would be rebuilt on each click.
            throw new IllegalStateException("the recipe view is not stable");
        }
        Map<Item, List<RecipeHolder<CraftingRecipe>>> index = new IdentityHashMap<>();
        List<RecipeHolder<CraftingRecipe>> always = new ArrayList<>();
        for (RecipeHolder<CraftingRecipe> holder : manager.getAllRecipesFor(RecipeType.CRAFTING)) {
            Set<Item> items = itemsOfOneIngredient(holder.value());
            if (items == null) {
                always.add(holder);
            } else {
                items.forEach(item -> index.computeIfAbsent(item, key -> new ArrayList<>()).add(holder));
            }
        }
        byItem = index;
        unindexable = always;
        indexedManager = manager;
        indexedRecipes = recipes;
        PatchRuntime.incrementCreateFoodIndexBuilds();
    }

    /**
     * The items of the most selective ingredient, or null when only the recipe itself can tell.
     * Both vanilla classes need every ingredient to be present, so one is enough to rule them out.
     */
    private static Set<Item> itemsOfOneIngredient(CraftingRecipe recipe) {
        if (recipe.getClass() != ShapedRecipe.class && recipe.getClass() != ShapelessRecipe.class) {
            return null;
        }
        Set<Item> fewest = null;
        for (Ingredient ingredient : recipe.getIngredients()) {
            // A shaped recipe keeps its blank cells.
            Set<Item> items = ingredient.isEmpty() ? null : SpoutRecipeIndex.acceptedItems(ingredient);
            if (items != null && (fewest == null || items.size() < fewest.size())) {
                fewest = items;
            }
        }
        return fewest;
    }
}
