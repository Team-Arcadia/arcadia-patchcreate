package fr.arcadia.arcadiapatchcreate.debug;

import fr.arcadia.arcadiapatchcreate.ArcadiaPatchCreate;
import fr.arcadia.arcadiapatchcreate.runtime.PatchModule;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.server.MinecraftServer;

/**
 * Release check, run by {@code gradlew runSelfCheck}: a compatible patch that is not applied fails
 * the build. Mixin only prints a warning in that case, which is how a dead patch once shipped.
 */
public final class SelfCheck {

    private SelfCheck() {
    }

    public static boolean isRequested() {
        return Boolean.getBoolean("arcadia_patch_create.selfCheck");
    }

    public static void finish(MinecraftServer server, Set<String> missing) {
        List<String> problems = new ArrayList<>(missing);
        for (PatchModule module : PatchModule.values()) {
            ArcadiaPatchCreate.LOGGER.info("[SelfCheck] {} availability={} applied={}",
                module.commandName(), module.availability(), module.applied());
            if (module.isFaulty()) {
                problems.add(module.commandName());
            }
        }
        if (problems.isEmpty()) {
            ArcadiaPatchCreate.LOGGER.info("[SelfCheck] PASS");
            server.halt(false);
        } else {
            ArcadiaPatchCreate.LOGGER.error("[SelfCheck] FAIL {}", problems);
            Runtime.getRuntime().halt(1);
        }
    }
}
