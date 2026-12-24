package fr.arcadia.arcadiapatchcreate.mixin;

import com.simibubi.create.foundation.ICapabilityProvider;
import fr.arcadia.arcadiapatchcreate.bridge.StaleProviderBridge;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A network keeps its first source for life: forget a stale one so the next tick asks again. */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.fluids.FluidNetwork", remap = false)
public abstract class MixinFluidNetwork {

    @Shadow
    ICapabilityProvider<IFluidHandler> source;

    @Inject(method = "tick", at = @At("HEAD"), require = 0, remap = false)
    private void arcadiaPatchCreate$forgetStaleSource(CallbackInfo ci) {
        if (source instanceof StaleProviderBridge provider && provider.arcadiaPatchCreate$isStale()) {
            source = null;
        }
    }
}
