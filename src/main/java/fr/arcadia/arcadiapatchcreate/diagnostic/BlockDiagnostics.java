package fr.arcadia.arcadiapatchcreate.diagnostic;

import fr.arcadia.arcadiapatchcreate.runtime.Text;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Turns a measurement into a verdict a moderator can act on.
 *
 * <p>The number alone says nothing: a block at 400 us uses under 1% of the tick budget. What matters
 * is whether this block is abnormal <em>for its kind</em> - a crafter at 118 us when its 542 peers
 * sit at 1 us has a reason - and how crowded its chunk is, which is what actually makes a server
 * struggle.
 */
public final class BlockDiagnostics {

    /** A tick is 50 ms; anything under this share of it is noise on its own. */
    private static final double TICK_BUDGET_MICROS = 50_000.0D;
    private static final int CROWDED_CHUNK = 1_000;
    private static final double HEAVY_SHARE_PERCENT = 2.0D;
    private static final double ANOMALY_FACTOR = 10.0D;
    /** Ten times a median of 1 us is still nothing: below this, a gap is not worth a report. */
    private static final double ANOMALY_MIN_MICROS = 100.0D;

    private final ServerPlayer player;
    private final boolean french;

    private BlockDiagnostics(ServerPlayer player) {
        this.player = player;
        this.french = Text.prefersFrench(player);
    }

    public static void report(ServerPlayer player, ServerLevel level, BlockPos pos) {
        new BlockDiagnostics(player).report(level, pos);
    }

    private void report(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) {
            // Reading the block now would load its chunk again just to describe it.
            verdict(ChatFormatting.YELLOW, t("INTERRUPTED", "INTERROMPU"),
                t("The chunk was unloaded during the analysis. Stay nearby and try again.",
                    "Le chunk a été déchargé pendant l'analyse. Reste à proximité et réessaie."));
            return;
        }
        BlockEntity blockEntity = level.getBlockEntity(pos);
        String blockId = BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
        int chunkBlockEntities = level.getChunkAt(pos).getBlockEntities().size();

        line("");
        header(t("Analysis", "Analyse") + " — " + blockId);
        field("Position", pos.getX() + " " + pos.getY() + " " + pos.getZ()
            + "  (chunk " + (pos.getX() >> 4) + ", " + (pos.getZ() >> 4) + ")");

        if (blockEntity == null) {
            field("Machine", t("none — this block does not tick", "aucune — ce bloc ne tick pas"));
            doNotReport(t("A block without a machine uses no server time.",
                "Un bloc sans machine ne consomme aucun temps serveur."));
        } else if (!CreateBlockInspector.isCreateBlockEntity(blockEntity)) {
            field("Machine", blockEntity.getType().builtInRegistryHolder().key().location().toString());
            field(t("Measure", "Mesure"), t("unavailable — this block is not a Create machine",
                "indisponible — ce bloc n'appartient pas à Create"));
            verdict(ChatFormatting.YELLOW, t("OUT OF SCOPE", "HORS PÉRIMÈTRE"),
                t("This mod only analyses Create machines. Report the chunk if needed.",
                    "Ce mod n'analyse que les machines Create. Signale le chunk si besoin."));
        } else if (DiagnosticProbe.samples() == 0) {
            field(t("Measure", "Mesure"), t("the machine did not tick during the analysis",
                "la machine n'a pas tické pendant l'analyse"));
            doNotReport(t("A machine that does not tick costs nothing.",
                "Une machine qui ne tick pas ne coûte rien."));
        } else {
            reportMeasure(blockEntity);
        }
        reportChunk(chunkBlockEntities);
    }

    private void reportMeasure(BlockEntity blockEntity) {
        double micros = DiagnosticProbe.averageMicros();
        double share = micros / TICK_BUDGET_MICROS * 100.0D;
        double peerMedian = DiagnosticProbe.peerMedianMicros();
        int peers = DiagnosticProbe.peerCount();

        field(t("Cost", "Coût"), format(micros) + " µs/tick   =   " + format(share)
            + t(" % of a tick", " % d'un tick"));
        field(t("Samples", "Mesures"), DiagnosticProbe.samples() + " ticks");
        if (peers > 0 && peerMedian >= 0.0D) {
            field(t("Same type", "Son type"), peers + t(" others measured, median ", " autres mesurés, médiane ")
                + format(peerMedian) + " µs");
        }
        CreateBlockInspector.describe(player, blockEntity);

        double ratio = peerMedian > 0.01D ? micros / peerMedian : 1.0D;
        boolean unusual = peers >= 4 && ratio >= ANOMALY_FACTOR;
        if (unusual) {
            field(t("Gap", "Écart"), format(ratio) + t("× the usual cost of its type", "× la normale de son type"));
        }

        if (share >= HEAVY_SHARE_PERCENT) {
            verdict(ChatFormatting.RED, t("REPORT IT", "À REMONTER"),
                t("This machine alone uses more than 2 % of a tick.",
                    "Cette machine dépasse 2 % d'un tick à elle seule."));
        } else if (unusual && micros >= ANOMALY_MIN_MICROS) {
            verdict(ChatFormatting.RED, t("REPORT IT", "À REMONTER"),
                t("This machine costs far more than its peers: there is a cause.",
                    "Cette machine coûte bien plus que ses semblables : il y a une cause."));
        } else if (unusual) {
            doNotReport(t("Above its peers, but far too cheap to be felt.",
                "Au-dessus de ses semblables, mais bien trop légère pour se sentir."));
        } else {
            doNotReport(t("Normal for its type. A working machine is expected to tick.",
                "Normale pour son type. Une machine qui travaille tick, c'est attendu."));
        }
    }

    private void reportChunk(int blockEntities) {
        String label = t("This chunk", "Ce chunk");
        if (blockEntities >= CROWDED_CHUNK) {
            field(label, blockEntities + " machines");
            verdict(ChatFormatting.RED, t("REPORT THE CHUNK", "CHUNK À SIGNALER"),
                t("Density is the real cause of lag, long before isolated spikes.",
                    "La densité est le vrai facteur de lag, bien avant les pics isolés."));
        } else {
            field(label, blockEntities + t(" machines — normal density", " machines — densité normale"));
        }
        line("");
    }

    private void doNotReport(String why) {
        verdict(ChatFormatting.GREEN, t("DO NOT REPORT", "NE PAS REMONTER"), why);
    }

    private String t(String english, String french) {
        return this.french ? french : english;
    }

    private void header(String text) {
        player.sendSystemMessage(Component.literal("── " + text + " ──")
            .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
    }

    private void field(String label, String value) {
        player.sendSystemMessage(Component.literal("  " + label + " : ")
            .withStyle(ChatFormatting.GRAY)
            .append(Component.literal(value).withStyle(ChatFormatting.WHITE)));
    }

    private void verdict(ChatFormatting color, String title, String why) {
        player.sendSystemMessage(Component.literal("  ► " + title)
            .withStyle(color, ChatFormatting.BOLD));
        player.sendSystemMessage(Component.literal("    " + why).withStyle(ChatFormatting.GRAY));
    }

    private void line(String text) {
        player.sendSystemMessage(Component.literal(text));
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
