package fr.arcadia.arcadiapatchcreate.mixin;

import com.simibubi.create.foundation.ICapabilityProvider;
import fr.arcadia.arcadiapatchcreate.bridge.StaleProviderBridge;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Drops a stale provider so that Create builds a new one, bound to the pipe that exists now. */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.fluids.FlowSource$FluidHandler", remap = false)
public abstract class MixinFluidHandlerSource {

    @Shadow
    ICapabilityProvider<IFluidHandler> fluidHandlerCache;

    @Inject(method = "manageSource", at = @At("HEAD"), require = 0, remap = false)
    private void arcadiaPatchCreate$dropStaleProvider(CallbackInfo ci) {
        if (fluidHandlerCache instanceof StaleProviderBridge provider && provider.arcadiaPatchCreate$isStale()) {
            fluidHandlerCache = null;
            PatchRuntime.incrementCapabilityGuardRecoveries();
        }
    }
}
