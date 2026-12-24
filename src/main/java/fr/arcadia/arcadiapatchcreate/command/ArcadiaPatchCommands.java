package fr.arcadia.arcadiapatchcreate.command;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import fr.arcadia.arcadiapatchcreate.debug.ModuleReport;
import fr.arcadia.arcadiapatchcreate.menu.ArcadiaPatchAdminMenu;
import fr.arcadia.arcadiapatchcreate.runtime.PatchModule;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime.ThrottleMode;
import java.util.function.Consumer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** {@code /arcadiapatchcreate}. One branch is generated per {@link PatchModule}. */
public final class ArcadiaPatchCommands {

    private ArcadiaPatchCommands() {
    }

    public static void register(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("arcadiapatchcreate")
            .requires(source -> source.hasPermission(2))
            .then(Commands.literal("panel").executes(ArcadiaPatchCommands::openPanel))
            .then(reads("status", ModuleReport::sendSummary))
            .then(Commands.literal("debug").then(reads("dump", ModuleReport::sendFull)))
            .then(master())
            .then(throttle());
        for (PatchModule module : PatchModule.values()) {
            root.then(module(module));
        }
        event.getDispatcher().register(root);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> master() {
        return Commands.literal("master")
            .then(reads("status", ModuleReport::sendSummary))
            .then(Commands.literal("enabled")
                .then(Commands.argument("value", BoolArgumentType.bool())
                    .executes(context -> {
                        PatchRuntime.setMasterPatchEnabled(BoolArgumentType.getBool(context, "value"));
                        return changed(context, "Master switch: "
                            + ModuleReport.onOff(PatchRuntime.isMasterPatchEnabled()));
                    })));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> module(PatchModule module) {
        LiteralArgumentBuilder<CommandSourceStack> branch = Commands.literal(module.commandName())
            .then(reads("status", source -> ModuleReport.sendModule(source, module)))
            .then(Commands.literal("enabled")
                .then(Commands.argument("value", BoolArgumentType.bool())
                    .executes(context -> {
                        PatchRuntime.setModuleEnabled(module, BoolArgumentType.getBool(context, "value"));
                        return changed(context, stateOf(context, module));
                    })));
        if (module == PatchModule.CREATE_DROPS) {
            // Only the delay changes: the module stays off until someone turns it on.
            branch.then(Commands.literal("seconds")
                .then(Commands.argument("value", IntegerArgumentType.integer(5, 600))
                    .executes(context -> {
                        PatchRuntime.setCreatePhysicalItemsDespawnTicks(
                            IntegerArgumentType.getInteger(context, "value") * 20);
                        return changed(context, "Create Drops delay: " + ModuleReport.dropsDelay()
                            + " | " + stateOf(context, module));
                    })));
        }
        return branch;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> throttle() {
        return Commands.literal("throttle")
            .then(reads("status", ModuleReport::sendThrottle))
            .then(Commands.literal("mode")
                .then(Commands.literal("off").executes(context -> setMode(context, ThrottleMode.OFF)))
                .then(Commands.literal("adaptive").executes(context -> setMode(context, ThrottleMode.ADAPTIVE)))
                .then(Commands.literal("static")
                    .then(Commands.argument("interval", IntegerArgumentType.integer(1, 5))
                        .executes(context -> {
                            PatchRuntime.setGlobalStaticThrottle(IntegerArgumentType.getInteger(context, "interval"));
                            return changed(context, "Throttle: " + PatchRuntime.describeGlobalThrottleMode());
                        }))))
            .then(Commands.literal("simulateMspt")
                .then(Commands.argument("value", DoubleArgumentType.doubleArg(0.0D, 200.0D))
                    .executes(context -> {
                        PatchRuntime.setSimulatedMspt(DoubleArgumentType.getDouble(context, "value"));
                        return changed(context, "Simulated MSPT: " + ModuleReport.simulation(false));
                    })))
            .then(Commands.literal("clearSimulatedMspt")
                .executes(context -> {
                    PatchRuntime.clearSimulatedMspt();
                    return changed(context, "Simulated MSPT: OFF");
                }));
    }

    private static int setMode(CommandContext<CommandSourceStack> context, ThrottleMode mode) {
        PatchRuntime.setGlobalThrottleMode(mode);
        return changed(context, "Throttle: " + PatchRuntime.describeGlobalThrottleMode());
    }

    private static int openPanel(CommandContext<CommandSourceStack> context) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null) {
            context.getSource().sendFailure(Component.literal("Only players can open the panel."));
            return 0;
        }
        player.openMenu(new SimpleMenuProvider(
            (containerId, inventory, ignored) -> new ArcadiaPatchAdminMenu(containerId, inventory),
            Component.literal("Arcadia Patch Create")
        ));
        return 1;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> reads(String name, Consumer<CommandSourceStack> report) {
        return Commands.literal(name).executes(context -> {
            report.accept(context.getSource());
            return 1;
        });
    }

    private static String stateOf(CommandContext<CommandSourceStack> context, PatchModule module) {
        boolean french = ModuleReport.prefersFrench(context.getSource());
        return module.title().get(french) + ": " + ModuleReport.state(module).label().get(french);
    }

    /** A setting affects the whole server, so the other operators are told. */
    private static int changed(CommandContext<CommandSourceStack> context, String message) {
        context.getSource().sendSuccess(() -> Component.literal(message), true);
        return 1;
    }
}
