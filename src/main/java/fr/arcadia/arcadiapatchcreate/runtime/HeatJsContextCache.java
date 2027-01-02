package fr.arcadia.arcadiapatchcreate.runtime;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;

public final class HeatJsContextCache {

    private static final String CONTEXT_CLASS_NAME = "com.xiaohunao.create_heat_js.common.HeatRecipeContext";
    private static final Object SNAPSHOT_LOCK = new Object();
    // RecipeManager keeps Object identity semantics in 1.21.1. Weak keys avoid
    // retaining complete recipe graphs across integrated/dedicated server cycles.
    private static final Map<RecipeManager, Snapshot> SNAPSHOTS = new WeakHashMap<>();

    private static volatile MethodHandle contextConstructor;

    private HeatJsContextCache() {
    }

    public static Object createContext(Level level, Recipe<?> recipe) {
        if (!PatchModule.HEAT_JS.isEffective() || level == null || recipe == null) {
            return null;
        }

        Metadata metadata;
        try {
            Snapshot snapshot = snapshotFor(level.getRecipeManager());
            metadata = snapshot.byIdentity().get(recipe);
        } catch (RuntimeException | LinkageError exception) {
            PatchModule.HEAT_JS.stop("could not list the recipes", exception);
            return null;
        }

        if (metadata == null) {
            PatchRuntime.incrementHeatJsCacheMisses();
            return null;
        }

        ResourceLocation recipeTypeId = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
        try {
            Object context = contextConstructor().invokeExact(metadata.recipeId(), recipeTypeId);
            PatchRuntime.incrementHeatJsCacheHits();
            return context;
        } catch (VirtualMachineError fatal) {
            throw fatal;
        } catch (Throwable throwable) {
            if (throwable instanceof Error error && !(error instanceof LinkageError)) {
                throw error;
            }
            if (throwable instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            PatchModule.HEAT_JS.stop("could not create a recipe context", throwable);
            return null;
        }
    }

    /** Publishes the post-reload snapshot before machines resume ticking. */
    public static void refresh(RecipeManager manager) {
        boolean removed;
        synchronized (SNAPSHOT_LOCK) {
            removed = SNAPSHOTS.remove(manager) != null;
        }
        if (removed) {
            PatchRuntime.incrementHeatJsCacheInvalidations();
        }

        if (!PatchModule.HEAT_JS.isEffective()) {
            return;
        }
        Snapshot snapshot;
        try {
            snapshot = buildSnapshot(manager);
        } catch (RuntimeException | LinkageError exception) {
            PatchModule.HEAT_JS.stop("could not list the recipes", exception);
            return;
        }
        synchronized (SNAPSHOT_LOCK) {
            SNAPSHOTS.put(manager, snapshot);
        }
    }

    public static void clear() {
        synchronized (SNAPSHOT_LOCK) {
            SNAPSHOTS.clear();
        }
    }

    private static Snapshot snapshotFor(RecipeManager manager) {
        synchronized (SNAPSHOT_LOCK) {
            Snapshot existing = SNAPSHOTS.get(manager);
            if (existing != null) {
                return existing;
            }

            Snapshot snapshot = buildSnapshot(manager);
            SNAPSHOTS.put(manager, snapshot);
            return snapshot;
        }
    }

    private static Snapshot buildSnapshot(RecipeManager manager) {
        IdentityHashMap<Recipe<?>, Metadata> metadata = new IdentityHashMap<>();
        for (RecipeHolder<?> holder : manager.getRecipes()) {
            metadata.putIfAbsent(holder.value(), new Metadata(holder.id()));
        }
        return new Snapshot(Collections.unmodifiableMap(metadata));
    }

    private static MethodHandle contextConstructor() throws ReflectiveOperationException {
        MethodHandle constructor = contextConstructor;
        if (constructor == null) {
            Class<?> contextClass = Class.forName(
                CONTEXT_CLASS_NAME,
                false,
                HeatJsContextCache.class.getClassLoader()
            );
            constructor = MethodHandles.publicLookup().findConstructor(
                contextClass,
                MethodType.methodType(void.class, ResourceLocation.class, ResourceLocation.class)
            ).asType(MethodType.methodType(Object.class, ResourceLocation.class, ResourceLocation.class));
            contextConstructor = constructor;
        }
        return constructor;
    }

    private record Metadata(ResourceLocation recipeId) {
    }

    private record Snapshot(Map<Recipe<?>, Metadata> byIdentity) {
    }
}
