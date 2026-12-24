package fr.arcadia.arcadiapatchcreate.mixin;

import com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBehaviour;
import fr.arcadia.arcadiapatchcreate.runtime.PatchModule;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Spaces out the stock check of gauges that are satisfied and drive nothing. The throttle is read
 * first, so a gauge pays almost nothing while the server is healthy.
 */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.logistics.factoryBoard.FactoryPanelBehaviour", remap = false)
public abstract class MixinFactoryPanelBehaviour {

    @Shadow
    private int lastReportedUnloadedLinks;

    @Shadow
    private int timer;

    @Unique
    private int arcadiaPatchCreate$skippedTicks;

    @Inject(method = "tickStorageMonitor", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void arcadiaPatchCreate$throttleStableGauge(CallbackInfo ci) {
        if (!PatchModule.FACTORY_GAUGE.isEffective()) {
            return;
        }
        FactoryPanelBehaviour gauge = (FactoryPanelBehaviour) (Object) this;
        Level level = gauge.getWorld();
        if (level == null || level.isClientSide) {
            return;
        }
        int interval = PatchRuntime.resolveGlobalInterval(level.getServer());
        if (interval <= 1) {
            arcadiaPatchCreate$skippedTicks = 0;
            return;
        }
        if (!arcadiaPatchCreate$isStable(gauge)) {
            arcadiaPatchCreate$skippedTicks = 0;
            return;
        }
        if (arcadiaPatchCreate$skippedTicks + 1 < interval) {
            arcadiaPatchCreate$skippedTicks++;
            PatchRuntime.incrementFactoryGaugeSkips();
            ci.cancel();
            return;
        }
        arcadiaPatchCreate$skippedTicks = 0;
        PatchRuntime.incrementFactoryGaugeForcedRuns();
    }

    @Unique
    private boolean arcadiaPatchCreate$isStable(FactoryPanelBehaviour gauge) {
        return gauge.satisfied
            && gauge.promisedSatisfied
            && !gauge.waitingForNetwork
            && !gauge.redstonePowered
            && !gauge.forceClearPromises
            && lastReportedUnloadedLinks == 0
            && timer > 1
            && gauge.targetedBy.isEmpty()
            && gauge.targetedByLinks.isEmpty()
            && gauge.isActive()
            && !gauge.panelBE().restocker
            && !gauge.getFilter().isEmpty();
    }
}
