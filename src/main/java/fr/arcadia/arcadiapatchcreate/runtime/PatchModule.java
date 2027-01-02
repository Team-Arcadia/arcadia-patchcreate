package fr.arcadia.arcadiapatchcreate.runtime;

import fr.arcadia.arcadiapatchcreate.ArcadiaPatchCreate;
import fr.arcadia.arcadiapatchcreate.bootstrap.ArcadiaMixinPlugin;
import fr.arcadia.arcadiapatchcreate.bootstrap.MixinStatus;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * One switchable patch: its names, its state and its counters. The panel, the commands, the debug
 * dump and the saved configuration are all generated from this list.
 *
 * <p>{@link #isEffective()} is read from hot paths, so it is a single precomputed flag that only
 * changes when a switch moves.
 */
public enum PatchModule {

    BELT("belt", "belt", true, Text.of("Belt", "Convoyeurs"),
        Text.of("Skips the tick of belts carrying nothing", "Saute le tick des convoyeurs vides"),
        List.of("MixinBeltInventory"),
        "com.simibubi.create.content.kinetics.belt.transport.BeltInventory",
        ArcadiaMixinPlugin::isBeltTargetCompatible,
        List.of(new Counter("skips", Text.of("Skips", "Ticks sautés"), PatchRuntime::getBeltSkips))),

    FLUID("fluid", "fluid", true, Text.of("Fluid Pipes", "Tuyaux"),
        Text.of("Skips pipes with no pressure and no flow", "Saute les tuyaux sans pression ni flux"),
        List.of("MixinBlockEntityBehaviourBridge", "MixinFluidTransportBehaviourBridge",
            "MixinPipeConnectionBridge", "MixinFluidTransportBehaviour"),
        "com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour",
        ArcadiaMixinPlugin::isFluidTargetCompatible,
        List.of(
            new Counter("skips", Text.of("Skips", "Ticks sautés"), PatchRuntime::getFluidSkips),
            new Counter("compactions", Text.of("EnumMap swaps", "Tables compactées"), PatchRuntime::getFluidMapCompactions))),

    ITEM_DRAIN("itemDrain", "itemDrain", true, Text.of("Item Drain", "Vidangeur"),
        Text.of("Reuses the recipe found just before", "Réutilise la recette trouvée juste avant"),
        List.of("MixinGenericItemEmptying", "MixinItemDrainBlockEntity"),
        "com.simibubi.create.content.fluids.transfer.GenericItemEmptying",
        ArcadiaMixinPlugin::isItemDrainTargetCompatible,
        List.of(
            new Counter("reuses", Text.of("Reuses", "Réutilisations"), PatchRuntime::getItemDrainReuses),
            new Counter("captures", Text.of("Captures", "Captures"), PatchRuntime::getItemDrainCaptures),
            new Counter("fallbacks", Text.of("Fallbacks", "Retours à Create"), PatchRuntime::getItemDrainFallbacks))),

    SPOUT("spout", "spout", true, Text.of("Spout", "Bec verseur"),
        Text.of("Only tests the recipes that accept the item", "Ne teste que les recettes acceptant l'objet"),
        List.of("MixinFillingBySpout"),
        "com.simibubi.create.content.fluids.spout.FillingBySpout",
        ArcadiaMixinPlugin::isSpoutTargetCompatible,
        List.of(
            new Counter("lookups", Text.of("Indexed lookups", "Recherches indexées"), PatchRuntime::getSpoutLookups),
            new Counter("rebuilds", Text.of("Index rebuilds", "Index reconstruits"), PatchRuntime::getSpoutIndexBuilds))),

    HOSE_PULLEY("hosePulley", "hosePulley", true, Text.of("Hose Pulley", "Poulies à tuyau"),
        Text.of("Searches faster, skips checks of a still lake", "Cherche plus vite, ne revérifie pas un lac immobile"),
        List.of("MixinFluidManipulationBehaviour", "MixinFluidDrainingBehaviour",
            "MixinFluidFillingBehaviour", "MixinLevelChunkSection"),
        "com.simibubi.create.content.fluids.transfer.FluidManipulationBehaviour",
        ArcadiaMixinPlugin::isHosePulleyTargetCompatible,
        List.of(
            new Counter("searches", Text.of("Fast searches", "Recherches rapides"), PatchRuntime::getHosePulleySearches),
            new Counter("skippedChecks", Text.of("Skipped checks", "Contrôles évités"), PatchRuntime::getHosePulleyReplayedValidations))),

    CRAFTER("crafter", "crafterSignal", true, Text.of("Crafter Signal", "Signal des crafters"),
        Text.of("Remembers redstone until a neighbour changes", "Mémorise la redstone jusqu'au prochain changement"),
        List.of("MixinMechanicalCrafterBlock", "MixinMechanicalCrafterBlockEntity"),
        "com.simibubi.create.content.kinetics.crafter.MechanicalCrafterBlock",
        ArcadiaMixinPlugin::isCrafterSignalTargetCompatible,
        List.of(
            new Counter("reuses", Text.of("Cached reads", "Lectures évitées"), PatchRuntime::getCrafterSignalReuses),
            new Counter("reads", Text.of("World reads", "Lectures du monde"), PatchRuntime::getCrafterSignalReads),
            new Counter("invalidations", Text.of("Invalidations", "Invalidations"), PatchRuntime::getCrafterSignalInvalidations))),

    FACTORY_GAUGE("factoryGauge", "factoryGauge", true, Text.of("Factory Gauge", "Jauges d'usine"),
        Text.of("Spaces out stable gauges, using the throttle", "Espace les jauges stables selon le throttle"),
        List.of("MixinFactoryPanelBehaviour"),
        "com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBehaviour",
        ArcadiaMixinPlugin::isFactoryGaugeTargetCompatible,
        List.of(
            new Counter("skips", Text.of("Skips", "Ticks sautés"), PatchRuntime::getFactoryGaugeSkips),
            new Counter("forced", Text.of("Forced runs", "Passages forcés"), PatchRuntime::getFactoryGaugeForcedRuns))),

    HEAT_JS("heatJs", "heatJs", true, Text.of("CreateHeatJS", "CreateHeatJS"),
        Text.of("Remembers which recipe owns which id", "Mémorise l'identifiant de chaque recette"),
        List.of("MixinHeatRecipeContext", "MixinRecipeManager"),
        "com.xiaohunao.create_heat_js.common.HeatRecipeContext",
        ArcadiaMixinPlugin::isHeatJsTargetCompatible,
        List.of(
            new Counter("hits", Text.of("Cache hits", "Lectures évitées"), PatchRuntime::getHeatJsCacheHits),
            new Counter("misses", Text.of("Cache misses", "Recettes inconnues"), PatchRuntime::getHeatJsCacheMisses),
            new Counter("invalidations", Text.of("Invalidations", "Invalidations"), PatchRuntime::getHeatJsCacheInvalidations))),

    REDSTONE_LINK("redstoneLink", "redstoneLink", true, Text.of("Redstone Link", "Liaisons redstone"),
        Text.of("Notifies neighbours only on a real change", "Prévient les voisins seulement si l'état change"),
        List.of("MixinRedstoneLinkBlock", "MixinRedstoneLinkBlockEntityBridge"),
        "com.simibubi.create.content.redstone.link.RedstoneLinkBlock",
        ArcadiaMixinPlugin::isRedstoneLinkTargetCompatible,
        List.of(
            new Counter("skipped", Text.of("Skipped", "Évitées"), PatchRuntime::getRedstoneLinkSkips),
            new Counter("sent", Text.of("Sent", "Envoyées"), PatchRuntime::getRedstoneLinkNotifications))),

    CAPABILITY_GUARD("capabilityGuard", "capabilityGuard", true, Text.of("Capability Guard", "Anti-crash fluides"),
        Text.of("Prevents a server crash in fluid networks", "Évite un crash serveur dans les réseaux de fluides"),
        List.of("MixinCreateBlockCapabilityCacheProvider"),
        "com.simibubi.create.foundation.ICapabilityProvider$BlockCapabilityCacheProvider",
        ArcadiaMixinPlugin::isCapabilityGuardTargetCompatible,
        List.of(
            new Counter("crashesPrevented", Text.of("Crashes prevented", "Crashs évités"), PatchRuntime::getCapabilityGuardCatches),
            new Counter("recoveries", Text.of("Sources rebuilt", "Sources reconstruites"), PatchRuntime::getCapabilityGuardRecoveries))),

    STRESS_GAUGE("stressGauge", "stressGauge", true, Text.of("Stress Gauge", "Stressomètres"),
        Text.of("Prevents a server crash in kinetic networks", "Évite un crash serveur dans les réseaux cinétiques"),
        List.of("MixinStressGaugeBlockEntity"),
        "com.simibubi.create.content.kinetics.gauge.StressGaugeBlockEntity",
        ArcadiaMixinPlugin::isStressGaugeTargetCompatible,
        List.of(new Counter("crashesPrevented", Text.of("Crashes prevented", "Crashs évités"),
            PatchRuntime::getStressGaugeCatches))),

    CREATE_FOOD("createFood", "createFood", true, Text.of("Create: Food", "Create: Food"),
        Text.of("No recipe search on blocks that never convert", "Pas de recherche sur un bloc non transformable"),
        List.of("MixinBlockFoodConversion"),
        "dev.averageanime.block.type.display.BlockFoodConversion",
        ArcadiaMixinPlugin::isCreateFoodTargetCompatible,
        List.of(new Counter("skippedSearches", Text.of("Skipped searches", "Recherches évitées"),
            PatchRuntime::getCreateFoodSkips))),

    CREATE_FOOD_RECIPES("createFoodRecipes", "createFoodRecipes", true,
        Text.of("Create: Food Recipes", "Recettes Create: Food"),
        Text.of("Finds sooner that no recipe fits a food block", "Voit plus vite qu'aucune recette ne convient"),
        List.of("MixinFoodConversion"),
        "dev.averageanime.block.type.display.FoodConversion",
        ArcadiaMixinPlugin::isCreateFoodRecipesTargetCompatible,
        List.of(
            new Counter("skippedSearches", Text.of("Skipped searches", "Recherches évitées"),
                PatchRuntime::getCreateFoodRecipeSkips),
            new Counter("indexBuilds", Text.of("Index builds", "Index construits"),
                PatchRuntime::getCreateFoodIndexBuilds))),

    CREATE_DROPS("createDrops", "createDrops", false, Text.of("Create Drops", "Objets éjectés"),
        Text.of("Machine output on the ground despawns sooner", "Les objets éjectés au sol disparaissent plus tôt"),
        List.of("MixinItemEntityFastDespawn"),
        "net.minecraft.world.entity.item.ItemEntity",
        () -> true,
        List.of(new Counter("marked", Text.of("Marked items", "Objets marqués"), PatchRuntime::getCreatePhysicalItemMarks)));

    public enum Availability {
        AVAILABLE(Text.of("YES", "OUI")),
        ADDON_ABSENT(Text.of("Addon not installed", "Addon non installé")),
        INCOMPATIBLE(Text.of("NO - unknown version", "NON - version inconnue")),
        DEDICATED_SERVER_ONLY(Text.of("Dedicated server only", "Serveur dédié uniquement"));

        private final Text label;

        Availability(Text label) {
            this.label = label;
        }

        public Text label() {
            return label;
        }
    }

    public enum Applied {
        APPLIED(Text.of("YES", "OUI")),
        PENDING(Text.of("Not loaded yet", "Pas encore chargé")),
        FAILED(Text.of("NO - patch rejected", "NON - patch refusé")),
        NOT_APPLICABLE(Text.of("-", "-"));

        private final Text label;

        Applied(Text label) {
            this.label = label;
        }

        public Text label() {
            return label;
        }
    }

    public record Counter(String key, Text label, LongSupplier value) {
    }

    private final String commandName;
    private final String configName;
    private final boolean enabledByDefault;
    private final Text title;
    private final Text summary;
    private final List<String> mixins;
    private final Availability availability;
    private final List<Counter> counters;

    private volatile boolean configured;
    private volatile boolean verified;
    private volatile boolean stopped;
    private volatile boolean effective;

    PatchModule(
        String commandName,
        String configName,
        boolean enabledByDefault,
        Text title,
        Text summary,
        List<String> mixins,
        String target,
        BooleanSupplier compatible,
        List<Counter> counters
    ) {
        this.commandName = commandName;
        this.configName = configName;
        this.enabledByDefault = enabledByDefault;
        this.title = title;
        this.summary = summary;
        this.mixins = mixins;
        this.counters = counters;
        this.configured = enabledByDefault;
        this.availability = resolveAvailability(target, compatible);
    }

    private static Availability resolveAvailability(String mainTarget, BooleanSupplier compatible) {
        // Every switchable patch lives in the "server" section of the mixin configuration, which
        // Mixin ignores on a game client, integrated server included.
        if (!FMLEnvironment.dist.isDedicatedServer()) {
            return Availability.DEDICATED_SERVER_ONLY;
        }
        if (compatible.getAsBoolean()) {
            return Availability.AVAILABLE;
        }
        return ArcadiaMixinPlugin.isPresent(mainTarget) ? Availability.INCOMPATIBLE : Availability.ADDON_ABSENT;
    }

    /** True when the patch is really running. */
    public boolean isEffective() {
        return effective;
    }

    /** True when the switch is on, whether or not the patch can run. */
    public boolean isConfigured() {
        return configured;
    }

    void setConfigured(boolean enabled) {
        configured = enabled;
    }

    public Availability availability() {
        return availability;
    }

    public Applied applied() {
        if (availability != Availability.AVAILABLE) {
            return Applied.NOT_APPLICABLE;
        }
        if (mixins.stream().anyMatch(MixinStatus::isFailed)) {
            return Applied.FAILED;
        }
        if (mixins.stream().allMatch(MixinStatus::isApplied)) {
            return Applied.APPLIED;
        }
        return verified ? Applied.FAILED : Applied.PENDING;
    }

    /** True when the patch should run on this server but cannot. An absent addon is not a fault. */
    public boolean isFaulty() {
        return stopped || availability == Availability.INCOMPATIBLE || applied() == Applied.FAILED;
    }

    /** True when the patch failed while the game was running. */
    public boolean isStopped() {
        return stopped;
    }

    /**
     * Turns the patch off until the next restart, because its own code failed. The caller then
     * hands the work over to the original code. An error raised by the original code must go up
     * instead of coming here.
     */
    public synchronized void stop(String problem, Throwable cause) {
        if (stopped) {
            return;
        }
        stopped = true;
        effective = false;
        ArcadiaPatchCreate.LOGGER.error(
            "[ArcadiaPatchCreate] {} stopped until the next restart, the original code runs instead: {}.",
            title.english(),
            problem,
            cause
        );
    }

    synchronized void refreshEffective(boolean master) {
        effective = master
            && configured
            && !stopped
            && availability == Availability.AVAILABLE
            && applied() != Applied.FAILED;
    }

    /** Once every patched class is loaded, a patch still pending was silently dropped. */
    void markVerified() {
        verified = true;
    }

    public String commandName() {
        return commandName;
    }

    String configKey() {
        return configName + ".enabled";
    }

    public boolean isEnabledByDefault() {
        return enabledByDefault;
    }

    public Text title() {
        return title;
    }

    public Text summary() {
        return summary;
    }

    public List<Counter> counters() {
        return counters;
    }
}
