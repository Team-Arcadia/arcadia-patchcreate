package fr.arcadia.arcadiapatchcreate.runtime;

import fr.arcadia.arcadiapatchcreate.ArcadiaPatchCreate;
import fr.arcadia.arcadiapatchcreate.bootstrap.MixinStatus;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.server.MinecraftServer;

/** Global switches, throttle and counters. Per-module state lives in {@link PatchModule}. */
public final class PatchRuntime {

    public enum ThrottleMode {
        OFF,
        STATIC,
        ADAPTIVE
    }

    /** A forgotten simulation would keep slowing gauges down, so it ends by itself. */
    private static final long SIMULATION_NANOS = 10L * 60L * 1_000_000_000L;

    private static volatile boolean masterPatchEnabled = true;

    private static volatile ThrottleMode globalThrottleMode = ThrottleMode.OFF;
    private static volatile int globalStaticInterval = 2;
    private static volatile int createPhysicalItemsDespawnTicks = 1_200;

    private record Simulation(double mspt, long startedAt) {
    }

    private static volatile Simulation simulation;

    // The interval is asked once per gauge per tick but can only change between ticks.
    private static int intervalTick = Integer.MIN_VALUE;
    private static int intervalValue = 1;

    // Statistics only. They are written by the server thread and read for display, so plain
    // fields are enough: an atomic increment per machine per tick would cost more than it is worth.
    private static long beltSkips;
    private static long fluidSkips;
    private static long fluidMapCompactions;
    private static long factoryGaugeSkips;
    private static long factoryGaugeForcedRuns;
    private static long heatJsCacheHits;
    private static long heatJsCacheMisses;
    private static long heatJsCacheInvalidations;
    private static long itemDrainCaptures;
    private static long itemDrainReuses;
    private static long itemDrainFallbacks;
    private static long spoutLookups;
    private static long spoutIndexBuilds;
    private static long hosePulleySearches;
    private static long hosePulleyReplayedValidations;
    private static long capabilityGuardCatches;
    private static long capabilityGuardRecoveries;
    private static long redstoneLinkSkips;
    private static long redstoneLinkNotifications;
    private static long crafterSignalReuses;
    private static long crafterSignalReads;
    private static long crafterSignalInvalidations;
    private static long stressGaugeCatches;
    private static long createFoodSkips;
    private static long createFoodRecipeSkips;
    private static long createFoodIndexBuilds;
    private static long createPhysicalItemMarks;

    private PatchRuntime() {
    }

    // --- Switches ---

    public static boolean isMasterPatchEnabled() {
        return masterPatchEnabled;
    }

    public static void setMasterPatchEnabled(boolean enabled) {
        masterPatchEnabled = enabled;
        settingsChanged();
    }

    public static void setModuleEnabled(PatchModule module, boolean enabled) {
        module.setConfigured(enabled);
        settingsChanged();
    }

    private static void settingsChanged() {
        refreshEffective();
        PatchConfigStore.saveFromRuntime();
    }

    private static void refreshEffective() {
        for (PatchModule module : PatchModule.values()) {
            module.refreshEffective(masterPatchEnabled);
        }
        intervalTick = Integer.MIN_VALUE;
    }

    /**
     * Checks that every compatible patch was really accepted by Mixin.
     *
     * @return the names of the missing patches, empty when everything is in place
     */
    public static Set<String> verifyPatches() {
        Set<String> missing = MixinStatus.loadTargetsAndFindMissing();
        for (PatchModule module : PatchModule.values()) {
            module.markVerified();
        }
        refreshEffective();
        for (PatchModule module : PatchModule.values()) {
            if (module.availability() == PatchModule.Availability.INCOMPATIBLE) {
                ArcadiaPatchCreate.LOGGER.warn(
                    "[ArcadiaPatchCreate] {} is off: this version of its target is unknown, the original code runs instead.",
                    module.title().english()
                );
            }
        }
        if (missing.isEmpty()) {
            ArcadiaPatchCreate.LOGGER.info(
                "[ArcadiaPatchCreate] All {} compatible patches are applied.", MixinStatus.expectedCount());
        } else {
            ArcadiaPatchCreate.LOGGER.error(
                "[ArcadiaPatchCreate] Rejected by Mixin and NOT running, Create's original logic is used instead: {}",
                missing
            );
        }
        return missing;
    }

    // --- Create Drops delay ---

    public static int getCreatePhysicalItemsDespawnTicks() {
        return createPhysicalItemsDespawnTicks;
    }

    public static void setCreatePhysicalItemsDespawnTicks(int ticks) {
        createPhysicalItemsDespawnTicks = clampDespawnTicks(ticks);
        PatchConfigStore.saveFromRuntime();
    }

    // --- Global throttle ---

    public static ThrottleMode getGlobalThrottleMode() {
        return globalThrottleMode;
    }

    public static int getGlobalStaticInterval() {
        return globalStaticInterval;
    }

    public static void setGlobalThrottleMode(ThrottleMode mode) {
        globalThrottleMode = mode;
        settingsChanged();
    }

    public static void setGlobalStaticThrottle(int interval) {
        globalStaticInterval = clampInterval(interval);
        globalThrottleMode = ThrottleMode.STATIC;
        settingsChanged();
    }

    public static int resolveGlobalInterval(MinecraftServer server) {
        if (!masterPatchEnabled || globalThrottleMode == ThrottleMode.OFF || server == null) {
            return 1;
        }
        int tick = server.getTickCount();
        if (tick != intervalTick) {
            intervalValue = computeInterval(server);
            intervalTick = tick;
        }
        return intervalValue;
    }

    private static int computeInterval(MinecraftServer server) {
        if (globalThrottleMode == ThrottleMode.STATIC) {
            return globalStaticInterval;
        }
        Double simulated = getSimulatedMspt();
        double mspt = simulated != null ? simulated : getMeasuredMspt(server);
        if (mspt >= 55.0D) return 5;
        if (mspt >= 45.0D) return 3;
        if (mspt >= 35.0D) return 2;
        return 1;
    }

    public static String describeGlobalThrottleMode() {
        String mode = globalThrottleMode.name().toLowerCase(Locale.ROOT);
        return globalThrottleMode == ThrottleMode.STATIC ? mode + "(" + globalStaticInterval + ")" : mode;
    }

    // --- MSPT ---

    /** The real server tick time, never the simulated one. */
    public static double getMeasuredMspt(MinecraftServer server) {
        return server == null ? 0.0D : server.getAverageTickTimeNanos() / 1_000_000.0D;
    }

    /** The simulated value, or null when no simulation is running. */
    public static Double getSimulatedMspt() {
        Simulation current = simulation;
        if (current == null) {
            return null;
        }
        if (System.nanoTime() - current.startedAt() >= SIMULATION_NANOS) {
            simulation = null;
            return null;
        }
        return current.mspt();
    }

    public static long getSimulationSecondsLeft() {
        Simulation current = simulation;
        return current == null
            ? 0L
            : Math.max(0L, (SIMULATION_NANOS - (System.nanoTime() - current.startedAt())) / 1_000_000_000L);
    }

    public static void setSimulatedMspt(double mspt) {
        simulation = new Simulation(mspt, System.nanoTime());
        intervalTick = Integer.MIN_VALUE;
    }

    public static void clearSimulatedMspt() {
        simulation = null;
        intervalTick = Integer.MIN_VALUE;
    }

    // --- Startup restore ---

    static void applyPersistedState(
        boolean masterEnabled,
        Map<PatchModule, Boolean> modules,
        ThrottleMode throttleMode,
        int staticInterval,
        int createDropsTicks
    ) {
        masterPatchEnabled = masterEnabled;
        modules.forEach(PatchModule::setConfigured);
        globalThrottleMode = throttleMode;
        globalStaticInterval = clampInterval(staticInterval);
        createPhysicalItemsDespawnTicks = clampDespawnTicks(createDropsTicks);
        refreshEffective();
    }

    private static int clampInterval(int interval) {
        return Math.max(1, Math.min(5, interval));
    }

    private static int clampDespawnTicks(int ticks) {
        return Math.max(100, Math.min(12_000, ticks));
    }

    // --- Counters ---

    public static long incrementBeltSkips() {
        return ++beltSkips;
    }

    public static long getBeltSkips() {
        return beltSkips;
    }

    public static long incrementFluidSkips() {
        return ++fluidSkips;
    }

    public static long getFluidSkips() {
        return fluidSkips;
    }

    public static long incrementFluidMapCompactions() {
        return ++fluidMapCompactions;
    }

    public static long getFluidMapCompactions() {
        return fluidMapCompactions;
    }

    public static long incrementFactoryGaugeSkips() {
        return ++factoryGaugeSkips;
    }

    public static long getFactoryGaugeSkips() {
        return factoryGaugeSkips;
    }

    public static long incrementFactoryGaugeForcedRuns() {
        return ++factoryGaugeForcedRuns;
    }

    public static long getFactoryGaugeForcedRuns() {
        return factoryGaugeForcedRuns;
    }

    public static long incrementHeatJsCacheHits() {
        return ++heatJsCacheHits;
    }

    public static long getHeatJsCacheHits() {
        return heatJsCacheHits;
    }

    public static long incrementHeatJsCacheMisses() {
        return ++heatJsCacheMisses;
    }

    public static long getHeatJsCacheMisses() {
        return heatJsCacheMisses;
    }

    public static long incrementHeatJsCacheInvalidations() {
        return ++heatJsCacheInvalidations;
    }

    public static long getHeatJsCacheInvalidations() {
        return heatJsCacheInvalidations;
    }

    public static long incrementItemDrainCaptures() {
        return ++itemDrainCaptures;
    }

    public static long getItemDrainCaptures() {
        return itemDrainCaptures;
    }

    public static long incrementItemDrainReuses() {
        return ++itemDrainReuses;
    }

    public static long getItemDrainReuses() {
        return itemDrainReuses;
    }

    public static long incrementItemDrainFallbacks() {
        return ++itemDrainFallbacks;
    }

    public static long getItemDrainFallbacks() {
        return itemDrainFallbacks;
    }

    public static long incrementSpoutLookups() {
        return ++spoutLookups;
    }

    public static long getSpoutLookups() {
        return spoutLookups;
    }

    public static long incrementSpoutIndexBuilds() {
        return ++spoutIndexBuilds;
    }

    public static long getSpoutIndexBuilds() {
        return spoutIndexBuilds;
    }

    public static void incrementHosePulleySearches() {
        hosePulleySearches++;
    }

    public static long getHosePulleySearches() {
        return hosePulleySearches;
    }

    public static void incrementHosePulleyReplayedValidations() {
        hosePulleyReplayedValidations++;
    }

    public static long getHosePulleyReplayedValidations() {
        return hosePulleyReplayedValidations;
    }

    public static long incrementCapabilityGuardCatches() {
        return ++capabilityGuardCatches;
    }

    public static long getCapabilityGuardCatches() {
        return capabilityGuardCatches;
    }

    public static long incrementCapabilityGuardRecoveries() {
        return ++capabilityGuardRecoveries;
    }

    public static long getCapabilityGuardRecoveries() {
        return capabilityGuardRecoveries;
    }

    public static long incrementRedstoneLinkSkips() {
        return ++redstoneLinkSkips;
    }

    public static long getRedstoneLinkSkips() {
        return redstoneLinkSkips;
    }

    public static long incrementRedstoneLinkNotifications() {
        return ++redstoneLinkNotifications;
    }

    public static long getRedstoneLinkNotifications() {
        return redstoneLinkNotifications;
    }

    public static long incrementCrafterSignalReuses() {
        return ++crafterSignalReuses;
    }

    public static long getCrafterSignalReuses() {
        return crafterSignalReuses;
    }

    public static long incrementCrafterSignalReads() {
        return ++crafterSignalReads;
    }

    public static long getCrafterSignalReads() {
        return crafterSignalReads;
    }

    public static long incrementCrafterSignalInvalidations() {
        return ++crafterSignalInvalidations;
    }

    public static long getCrafterSignalInvalidations() {
        return crafterSignalInvalidations;
    }

    public static long incrementStressGaugeCatches() {
        return ++stressGaugeCatches;
    }

    public static long getStressGaugeCatches() {
        return stressGaugeCatches;
    }

    public static void incrementCreateFoodSkips() {
        createFoodSkips++;
    }

    public static long getCreateFoodSkips() {
        return createFoodSkips;
    }

    public static void incrementCreateFoodRecipeSkips() {
        createFoodRecipeSkips++;
    }

    public static long getCreateFoodRecipeSkips() {
        return createFoodRecipeSkips;
    }

    public static void incrementCreateFoodIndexBuilds() {
        createFoodIndexBuilds++;
    }

    public static long getCreateFoodIndexBuilds() {
        return createFoodIndexBuilds;
    }

    public static long incrementCreatePhysicalItemMarks() {
        return ++createPhysicalItemMarks;
    }

    public static long getCreatePhysicalItemMarks() {
        return createPhysicalItemMarks;
    }
}
