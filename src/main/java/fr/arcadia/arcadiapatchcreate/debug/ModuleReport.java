package fr.arcadia.arcadiapatchcreate.debug;

import fr.arcadia.arcadiapatchcreate.runtime.FluidSearchVerifier;
import fr.arcadia.arcadiapatchcreate.runtime.PatchModule;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime.ThrottleMode;
import fr.arcadia.arcadiapatchcreate.runtime.Text;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** The wording shared by the panel and the commands, so both always tell the same thing. */
public final class ModuleReport {

    /** What a module is doing right now, in one word and one colour. */
    public record State(Text label, ChatFormatting color) {
    }

    private ModuleReport() {
    }

    public static State state(PatchModule module) {
        if (module.isStopped()) {
            return new State(Text.of("STOPPED after an error", "COUPÉ après une erreur"), ChatFormatting.RED);
        }
        if (module.availability() == PatchModule.Availability.INCOMPATIBLE) {
            return new State(Text.of("NOT RUNNING (unknown version)", "NE TOURNE PAS (version inconnue)"),
                ChatFormatting.RED);
        }
        if (module.applied() == PatchModule.Applied.FAILED) {
            return new State(Text.of("NOT RUNNING (patch rejected)", "NE TOURNE PAS (patch refusé)"),
                ChatFormatting.RED);
        }
        if (module.availability() != PatchModule.Availability.AVAILABLE) {
            return new State(module.availability().label(), ChatFormatting.DARK_GRAY);
        }
        if (!module.isConfigured()) {
            return new State(Text.of("OFF", "OFF"), ChatFormatting.GRAY);
        }
        if (!PatchRuntime.isMasterPatchEnabled()) {
            return new State(Text.of("OFF (master switch)", "OFF (interrupteur général)"), ChatFormatting.GRAY);
        }
        if (module == PatchModule.FACTORY_GAUGE && PatchRuntime.getGlobalThrottleMode() == ThrottleMode.OFF) {
            return new State(Text.of("IDLE (throttle is OFF)", "EN ATTENTE (throttle OFF)"), ChatFormatting.YELLOW);
        }
        return new State(Text.of("ON", "ON"), ChatFormatting.GREEN);
    }

    /** Switch, compatibility and application, then the counters. */
    public static List<String> details(PatchModule module, boolean french) {
        List<String> lines = new ArrayList<>();
        lines.add((french ? "Réglage : " : "Configured: ") + onOff(module.isConfigured()));
        lines.add((french ? "Compatible : " : "Available: ") + module.availability().label().get(french));
        lines.add((french ? "Appliqué : " : "Applied: ") + module.applied().label().get(french));
        if (module == PatchModule.CREATE_DROPS) {
            lines.add((french ? "Délai : " : "Delay: ") + dropsDelay());
        }
        if (module == PatchModule.HOSE_PULLEY && FluidSearchVerifier.ENABLED) {
            lines.add((french ? "Autocontrôle : " : "Self-check: ") + FluidSearchVerifier.describe());
        }
        for (PatchModule.Counter counter : module.counters()) {
            lines.add(counter.label().get(french) + (french ? " : " : ": ")
                + Text.compact(counter.value().getAsLong()));
        }
        return lines;
    }

    public static String dropsDelay() {
        return PatchRuntime.getCreatePhysicalItemsDespawnTicks() / 20 + "s";
    }

    public static String onOff(boolean enabled) {
        return enabled ? "ON" : "OFF";
    }

    public static String simulation(boolean french) {
        Double simulated = PatchRuntime.getSimulatedMspt();
        return simulated == null
            ? "OFF"
            : String.format(Locale.ROOT, "%.0f ms (%s %ds)", simulated,
                french ? "encore" : "ends in", PatchRuntime.getSimulationSecondsLeft());
    }

    public static String measuredMspt(MinecraftServer server) {
        return String.format(Locale.ROOT, "%.2f ms", PatchRuntime.getMeasuredMspt(server));
    }

    /** Every module and its state on one line, for the server log. */
    public static String summary() {
        return Arrays.stream(PatchModule.values())
            .map(module -> module.title().english() + " = " + state(module).label().english())
            .collect(Collectors.joining(", "));
    }

    /** One line per module, for {@code status}. */
    public static void sendSummary(CommandSourceStack source) {
        boolean french = prefersFrench(source);
        sendHeader(source, french);
        for (PatchModule module : PatchModule.values()) {
            sendState(source, module, french);
        }
    }

    /** Every setting and counter, for {@code debug dump} and the panel. */
    public static void sendFull(CommandSourceStack source) {
        boolean french = prefersFrench(source);
        sendHeader(source, french);
        for (PatchModule module : PatchModule.values()) {
            sendModule(source, module);
        }
    }

    public static void sendModule(CommandSourceStack source, PatchModule module) {
        boolean french = prefersFrench(source);
        sendState(source, module, french);
        send(source, Component.literal("  " + String.join("  |  ", details(module, french)))
            .withStyle(ChatFormatting.GRAY));
    }

    public static void sendThrottle(CommandSourceStack source) {
        boolean french = prefersFrench(source);
        send(source, Component.literal("Throttle: " + PatchRuntime.describeGlobalThrottleMode()
            + (french ? "  |  intervalle : " : "  |  interval: ")
            + PatchRuntime.resolveGlobalInterval(source.getServer())
            + "  |  MSPT: " + measuredMspt(source.getServer())
            + (french ? "  |  simulation : " : "  |  simulated: ") + simulation(french)));
    }

    private static void sendHeader(CommandSourceStack source, boolean french) {
        send(source, Component.literal("Arcadia Patch Create").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
        send(source, Component.literal((french ? "Interrupteur général : " : "Master switch: ")
            + onOff(PatchRuntime.isMasterPatchEnabled())));
        sendThrottle(source);
    }

    private static void sendState(CommandSourceStack source, PatchModule module, boolean french) {
        State state = state(module);
        send(source, Component.literal(module.title().get(french) + " (" + module.commandName() + "): ")
            .append(Component.literal(state.label().get(french)).withStyle(state.color())));
    }

    /** Reading a status concerns nobody else, so it is never broadcast to the other operators. */
    private static void send(CommandSourceStack source, Component line) {
        source.sendSuccess(() -> line, false);
    }

    public static boolean prefersFrench(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        return player != null && Text.prefersFrench(player);
    }
}
