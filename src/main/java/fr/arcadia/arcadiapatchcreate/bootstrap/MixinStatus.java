package fr.arcadia.arcadiapatchcreate.bootstrap;

import fr.arcadia.arcadiapatchcreate.ArcadiaPatchCreate;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import org.spongepowered.asm.mixin.extensibility.IMixinConfig;
import org.spongepowered.asm.mixin.extensibility.IMixinErrorHandler;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.throwables.MixinError;

/**
 * Records what Mixin really did with each patch.
 *
 * <p>A matching fingerprint only proves that the target is the expected class. It says nothing about
 * the patch itself: a handler with a wrong signature is rejected with a warning while the class
 * loads normally, and the module then looks healthy without ever running. Both outcomes are
 * recorded here. A failure always wins, because injections applied late can still fail after
 * {@code postApply} was reported.
 */
public final class MixinStatus implements IMixinErrorHandler {

    private static final String PACKAGE = "fr.arcadia.arcadiapatchcreate.mixin.";
    private static final Map<String, String> EXPECTED = new ConcurrentHashMap<>();
    private static final Set<String> APPLIED = ConcurrentHashMap.newKeySet();
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();

    /** Called for each patch whose target passed its compatibility check. */
    static void recordExpected(String mixinClassName, String targetClassName) {
        EXPECTED.put(simpleName(mixinClassName), targetClassName.replace('/', '.'));
    }

    static void recordApplied(String mixinClassName) {
        APPLIED.add(simpleName(mixinClassName));
    }

    public static boolean isApplied(String mixin) {
        return APPLIED.contains(mixin) && !FAILED.contains(mixin);
    }

    public static boolean isFailed(String mixin) {
        return FAILED.contains(mixin);
    }

    /**
     * Loads every patched class, so that each patch has been either applied or rejected.
     *
     * @return the accepted patches that are nevertheless missing, sorted by name
     */
    public static Set<String> loadTargetsAndFindMissing() {
        Set<String> missing = new TreeSet<>();
        EXPECTED.forEach((mixin, target) -> {
            try {
                Class.forName(target, false, MixinStatus.class.getClassLoader());
            } catch (ClassNotFoundException | RuntimeException | LinkageError | MixinError error) {
                ArcadiaPatchCreate.LOGGER.warn("[ArcadiaPatchCreate] Could not load {}.", target, error);
            }
            if (!isApplied(mixin)) {
                missing.add(mixin);
            }
        });
        return missing;
    }

    public static int expectedCount() {
        return EXPECTED.size();
    }

    @Override
    public ErrorAction onPrepareError(IMixinConfig config, Throwable error, IMixinInfo mixin, ErrorAction action) {
        recordFailure(mixin);
        return null;
    }

    @Override
    public ErrorAction onApplyError(String targetClassName, Throwable error, IMixinInfo mixin, ErrorAction action) {
        recordFailure(mixin);
        return null;
    }

    private static void recordFailure(IMixinInfo mixin) {
        if (mixin != null && mixin.getClassName().startsWith(PACKAGE)) {
            FAILED.add(simpleName(mixin.getClassName()));
        }
    }

    private static String simpleName(String className) {
        return className.substring(className.lastIndexOf('.') + 1);
    }
}
