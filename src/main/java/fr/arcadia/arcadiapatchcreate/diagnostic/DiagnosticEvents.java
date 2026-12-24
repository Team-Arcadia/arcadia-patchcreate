package fr.arcadia.arcadiapatchcreate.diagnostic;

import fr.arcadia.arcadiapatchcreate.runtime.Text;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Wires the diagnostic tool: command, interaction handling and the analysis countdown. */
public final class DiagnosticEvents {

    private DiagnosticEvents() {
    }

    public static void register(IEventBus modEventBus) {
        NeoForge.EVENT_BUS.addListener(DiagnosticEvents::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(DiagnosticEvents::onLeftClickBlock);
        NeoForge.EVENT_BUS.addListener(DiagnosticEvents::onServerTick);
        NeoForge.EVENT_BUS.addListener(DiagnosticPermissions::register);
        // Probed on server start, not during mod loading: LuckPerms is not ready before that.
        NeoForge.EVENT_BUS.addListener(
            (net.neoforged.neoforge.event.server.ServerStartedEvent event) -> LuckPermsLookup.probeAtStartup()
        );
    }

    private static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
            // Separate from /arcadiapatchcreate on purpose: that tree is operator-only, this one
            // is open to whoever holds the LuckPerms node.
            //
            // No requires() filter here on purpose. Brigadier sends the command tree to the client
            // when it connects and evaluates requires() at that moment, so a player already online
            // when a permission is granted keeps the old tree and the command stays invisible to
            // them. Checking on execution instead means the grant takes effect immediately, and a
            // player without the node gets a clear refusal rather than a command that does not exist.
            Commands.literal("arcadiadiag")
                .executes(DiagnosticEvents::giveTool)
        );
    }

    private static int giveTool(com.mojang.brigadier.context.CommandContext<CommandSourceStack> context) {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null) {
            context.getSource().sendFailure(Component.literal("Only players can use this command."));
            return 0;
        }
        if (!DiagnosticPermissions.canDiagnose(player)) {
            context.getSource().sendFailure(text(player,
                "Missing permission: " + String.join("  or  ", DiagnosticPermissions.NODES),
                "Permission requise : " + String.join("  ou  ", DiagnosticPermissions.NODES)));
            return 0;
        }
        if (!FMLEnvironment.dist.isDedicatedServer()) {
            context.getSource().sendFailure(text(player,
                "The analysis only works on a dedicated server.",
                "L'analyse ne fonctionne que sur un serveur dédié."));
            return 0;
        }
        if (!player.getInventory().add(DiagnosticTool.create(player))) {
            player.sendSystemMessage(text(player, "Your inventory is full.", "Ton inventaire est plein.")
                .withStyle(ChatFormatting.RED));
            return 0;
        }
        player.sendSystemMessage(text(player,
            "Diagnostic tool received. Left-click a machine to analyse it.",
            "Outil de diagnostic reçu. Clic gauche sur une machine pour l'analyser.")
            .withStyle(ChatFormatting.AQUA));
        return 1;
    }

    /**
     * A left click normally breaks the block. The event is cancelled before anything else so the
     * tool can never destroy what it is asked to inspect.
     */
    private static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getLevel().isClientSide
            || !(event.getEntity() instanceof ServerPlayer player)
            || !DiagnosticTool.isTool(event.getItemStack())) {
            return;
        }

        event.setCanceled(true);
        event.setUseBlock(net.neoforged.neoforge.common.util.TriState.FALSE);
        event.setUseItem(net.neoforged.neoforge.common.util.TriState.FALSE);

        // One click also sends an abort and, on some blocks, a stop: only the press counts.
        if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START
            || player.getCooldowns().isOnCooldown(event.getItemStack().getItem())
            || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!DiagnosticPermissions.canDiagnose(player)) {
            player.sendSystemMessage(text(player,
                "You do not have permission to use this tool.",
                "Tu n'as pas la permission d'utiliser cet outil.").withStyle(ChatFormatting.RED));
            return;
        }

        player.getCooldowns().addCooldown(event.getItemStack().getItem(), DiagnosticTool.cooldownTicks());
        DiagnosticTool.begin(player, level, event.getPos());
    }

    private static MutableComponent text(ServerPlayer player, String english, String french) {
        return Component.literal(Text.of(english, french).get(Text.prefersFrench(player)));
    }

    private static void onServerTick(ServerTickEvent.Post event) {
        if (DiagnosticTool.isBusy()) {
            DiagnosticTool.tick();
        }
    }
}
