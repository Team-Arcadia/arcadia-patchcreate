package fr.arcadia.arcadiapatchcreate.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.simibubi.create.content.kinetics.KineticNetwork;
import fr.arcadia.arcadiapatchcreate.ArcadiaPatchCreate;
import fr.arcadia.arcadiapatchcreate.runtime.PatchModule;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A Stressometer reached by a rotation that belongs to no network yet has no network either, and
 * Create asks for its size anyway: the server crashes while it spreads the rotation.
 *
 * <p>Such a gauge counts zero members. It gets the real figures as soon as it joins a network.
 */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.kinetics.gauge.StressGaugeBlockEntity", remap = false)
public abstract class MixinStressGaugeBlockEntity {

    @WrapOperation(
        method = "onSpeedChanged",
        at = @At(
            value = "INVOKE",
            target = "Lcom/simibubi/create/content/kinetics/KineticNetwork;getSize()I"
        ),
        require = 0,
        remap = false
    )
    private int arcadiaPatchCreate$sizeWithoutNetwork(KineticNetwork network, Operation<Integer> original) {
        if (network != null || !PatchModule.STRESS_GAUGE.isEffective()) {
            return original.call(network);
        }
        long caught = PatchRuntime.incrementStressGaugeCatches();
        if (caught <= 3 || caught % 1_024 == 0) {
            ArcadiaPatchCreate.LOGGER.warn(
                "[ArcadiaPatchCreate] Prevented a Create crash on a Stressometer without a network ({} so far).",
                caught
            );
        }
        return 0;
    }
}
