package fr.arcadia.arcadiapatchcreate.runtime;

import fr.arcadia.arcadiapatchcreate.ArcadiaPatchCreate;

/**
 * Keeps a dead capability cache from taking the whole server down.
 *
 * <p>NeoForge closes a cache for good when its owner is gone, and then throws on every access. Create
 * binds that cache to the pipe that built it, but hands the flow source over when the pipe changes
 * type, and its own {@code invalid} flag is not raised in that case. The next fluid network tick
 * crashes the server: it happened twice in one night in
 * {@code FluidNetwork.tick -> PipeConnection.manageFlows -> FluidTransportBehaviour.tick}.
 *
 * <p>Only that exact failure is absorbed, and only when it really comes from
 * {@code BlockCapabilityCache}. The provider is then marked stale: the network forgets it and the
 * pipe builds a new one, so the transfer resumes instead of staying silently blocked.
 */
public final class CapabilityCacheGuard {

    private static final String INVALID_CACHE_MESSAGE =
        "Do not call getCapability on an invalid cache or from the invalidation listener!";
    private static final String CACHE_CLASS =
        "net.neoforged.neoforge.capabilities.BlockCapabilityCache";

    private CapabilityCacheGuard() {
    }

    /**
     * @return true when this exception is the known stale-cache case and can safely be turned into
     *         a null capability; false when it must be rethrown.
     */
    public static boolean isStaleCacheAccess(IllegalStateException exception) {
        if (!PatchModule.CAPABILITY_GUARD.isEffective()) {
            return false;
        }
        if (!INVALID_CACHE_MESSAGE.equals(exception.getMessage())) {
            return false;
        }
        // Match the origin too: the message alone could in principle come from elsewhere.
        StackTraceElement[] trace = exception.getStackTrace();
        if (trace.length == 0 || !CACHE_CLASS.equals(trace[0].getClassName())) {
            return false;
        }

        long caught = PatchRuntime.incrementCapabilityGuardCatches();
        if (caught <= 3 || caught % 1_024 == 0) {
            ArcadiaPatchCreate.LOGGER.warn(
                "[ArcadiaPatchCreate] Prevented a Create crash on an invalidated capability cache "
                    + "({} so far). The fluid source will be rebuilt.",
                caught
            );
        }
        return true;
    }
}
