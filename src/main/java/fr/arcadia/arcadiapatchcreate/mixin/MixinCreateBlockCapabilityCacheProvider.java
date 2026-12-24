package fr.arcadia.arcadiapatchcreate.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import fr.arcadia.arcadiapatchcreate.bridge.StaleProviderBridge;
import fr.arcadia.arcadiapatchcreate.runtime.CapabilityCacheGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

/**
 * Turns a fatal capability cache access into a missing capability. See {@link CapabilityCacheGuard}.
 *
 * <p>The provider remembers the failure, so the exception is paid once and the pipe can rebuild its
 * source.
 */
@Pseudo
@Mixin(targets = "com.simibubi.create.foundation.ICapabilityProvider$BlockCapabilityCacheProvider", remap = false)
public abstract class MixinCreateBlockCapabilityCacheProvider implements StaleProviderBridge {

    @Unique
    private volatile boolean arcadiaPatchCreate$stale;

    @Override
    public boolean arcadiaPatchCreate$isStale() {
        return arcadiaPatchCreate$stale;
    }

    @WrapMethod(method = "getCapability", require = 0, remap = false)
    private Object arcadiaPatchCreate$guardInvalidCache(Operation<Object> original) {
        if (arcadiaPatchCreate$stale) {
            return null;
        }
        try {
            return original.call();
        } catch (IllegalStateException exception) {
            if (!CapabilityCacheGuard.isStaleCacheAccess(exception)) {
                throw exception;
            }
            arcadiaPatchCreate$stale = true;
            return null;
        }
    }
}
