package fr.arcadia.arcadiapatchcreate.diagnostic;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;

/**
 * Times one block entity, and every loaded block of the same type, over a short window.
 *
 * <p>Measuring the target alone would say nothing: 118 us means one thing for a lone reactor
 * controller and another for a crafter whose 542 peers sit at 1 us. So the same window also times
 * the peers, and the report compares the target against their median.
 *
 * <p>The hot path stays a single static boolean read. When no analysis runs, every block entity
 * pays that check and nothing more - far cheaper than instrumenting the whole world permanently.
 * A single tick is meaningless, so the probe averages over {@link #SAMPLE_TICKS}.
 */
public final class DiagnosticProbe {

    /** Roughly five seconds, enough for the averages to settle. */
    public static final int SAMPLE_TICKS = 100;

    /** Beyond this, timing every peer would cost more than the problem being diagnosed. */
    private static final int MAX_PEERS = 512;

    private static volatile boolean active;

    private static Level level;
    private static BlockPos pos;
    private static BlockEntityType<?> type;

    private static long targetNanos;
    private static int targetSamples;

    private static final Map<BlockEntity, long[]> PEERS = new IdentityHashMap<>();

    private static long enteredAt;
    private static int depth;
    private static Object measuring;

    private DiagnosticProbe() {
    }

    /** Hot path: one static read per block entity per tick. */
    public static boolean isActive() {
        return active;
    }

    public static synchronized void start(Level targetLevel, BlockPos targetPos, BlockEntityType<?> targetType) {
        level = targetLevel;
        pos = targetPos.immutable();
        type = targetType;
        targetNanos = 0L;
        targetSamples = 0;
        PEERS.clear();
        depth = 0;
        measuring = null;
        active = true;
    }

    public static synchronized void stop() {
        active = false;
        level = null;
        pos = null;
        type = null;
        // The keys are live block entities: keeping them would pin their level in memory.
        PEERS.clear();
        depth = 0;
        measuring = null;
    }

    public static void enter(BlockEntity ticking) {
        if (!active || depth != 0 || ticking.getType() != type) {
            return;
        }
        if (!isTarget(ticking) && PEERS.size() >= MAX_PEERS && !PEERS.containsKey(ticking)) {
            return;
        }
        depth = 1;
        measuring = ticking;
        enteredAt = System.nanoTime();
    }

    public static void exit(BlockEntity ticking) {
        if (!active || depth != 1 || ticking != measuring) {
            return;
        }
        long elapsed = System.nanoTime() - enteredAt;
        depth = 0;
        measuring = null;

        if (isTarget(ticking)) {
            targetNanos += elapsed;
            targetSamples++;
            return;
        }
        long[] slot = PEERS.computeIfAbsent(ticking, key -> new long[2]);
        slot[0] += elapsed;
        slot[1]++;
    }

    /** The same coordinates exist in every dimension, so the level is part of the identity. */
    private static boolean isTarget(BlockEntity ticking) {
        return ticking.getLevel() == level && pos.equals(ticking.getBlockPos());
    }

    public static int samples() {
        return targetSamples;
    }

    /** Average microseconds per tick for the analysed block, or -1 when it never ticked. */
    public static double averageMicros() {
        int taken = targetSamples;
        return taken == 0 ? -1.0D : (targetNanos / (double) taken) / 1000.0D;
    }

    public static int peerCount() {
        return PEERS.size();
    }

    /** Median cost of the loaded blocks of the same type, in microseconds. */
    public static synchronized double peerMedianMicros() {
        List<Double> costs = new ArrayList<>(PEERS.size());
        for (long[] slot : PEERS.values()) {
            if (slot[1] > 0L) {
                costs.add((slot[0] / (double) slot[1]) / 1000.0D);
            }
        }
        if (costs.isEmpty()) {
            return -1.0D;
        }
        costs.sort(Double::compareTo);
        return costs.get(costs.size() / 2);
    }
}
