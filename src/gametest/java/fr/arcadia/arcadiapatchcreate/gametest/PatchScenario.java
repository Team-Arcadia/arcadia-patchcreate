package fr.arcadia.arcadiapatchcreate.gametest;

import fr.arcadia.arcadiapatchcreate.runtime.PatchModule;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Runs the same machine twice at the same place, patch on then patch off, and requires the whole
 * area to be identical on every tick: block states, saved block entity data and items on the ground.
 */
final class PatchScenario {

    /** Rolled at random by Create for display only. */
    private static final String DISPLAY_ONLY = "(Angle:\\d+|(Prev)?Offset:[-0-9.Ef]+)";

    private final GameTestHelper helper;
    private final PatchModule module;
    private final int ticks;
    private final Runnable build;
    private IntConsumer eachTick = tick -> { };
    private BooleanSupplier worked = () -> true;

    PatchScenario(GameTestHelper helper, PatchModule module, int ticks, Runnable build) {
        this.helper = helper;
        this.module = module;
        this.ticks = ticks;
        this.build = build;
    }

    /** Runs before the snapshot of each tick, starting at 0. */
    PatchScenario onTick(IntConsumer action) {
        eachTick = action;
        return this;
    }

    /** Must hold at the end of both runs, so that a machine that never started cannot pass. */
    PatchScenario mustHaveWorked(BooleanSupplier condition) {
        worked = condition;
        return this;
    }

    void run() {
        resetSettings();
        List<String> patched = new ArrayList<>();
        List<String> original = new ArrayList<>();
        long[] counter = new long[1];
        int[] tick = {-1};
        helper.onEachTick(() -> {
            int now = ++tick[0];
            if (now > 2 * ticks + 1) {
                return;
            }
            boolean firstRun = now <= ticks;
            int local = firstRun ? now : now - ticks - 1;
            // Create rolls some delays at random: both runs must get the same rolls.
            helper.getLevel().getRandom().setSeed(local);
            if (local == 0) {
                clear(helper);
                PatchRuntime.setModuleEnabled(module, firstRun);
                counter[0] = activity();
                build.run();
            }
            if (local < ticks) {
                eachTick.accept(local);
                (firstRun ? patched : original).add(snapshot(helper));
                return;
            }
            String run = firstRun ? "patch on" : "patch off";
            helper.assertTrue(worked.getAsBoolean(), run + ": the machine did not do its job: " + snapshot(helper));
            helper.assertTrue(firstRun == activity() > counter[0],
                run + ": unexpected patch activity " + (activity() - counter[0]));
            if (!firstRun) {
                compare(patched, original);
                clear(helper);
                resetSettings();
                helper.succeed();
            }
        });
    }

    private long activity() {
        return module.counters().getFirst().value().getAsLong();
    }

    private void compare(List<String> patched, List<String> original) {
        helper.assertTrue(new HashSet<>(original).size() > 1, "nothing ever changed");
        for (int tick = 0; tick < ticks; tick++) {
            if (!patched.get(tick).equals(original.get(tick))) {
                helper.fail("tick " + tick + " differs\n on: " + patched.get(tick) + "\noff: " + original.get(tick));
            }
        }
    }

    static void resetSettings() {
        PatchRuntime.setMasterPatchEnabled(true);
        PatchRuntime.setGlobalThrottleMode(PatchRuntime.ThrottleMode.OFF);
        PatchRuntime.clearSimulatedMspt();
        for (PatchModule module : PatchModule.values()) {
            PatchRuntime.setModuleEnabled(module, module.isEnabledByDefault());
        }
    }

    static void clear(GameTestHelper helper) {
        helper.forEveryBlockInStructure(pos -> {
            if (!helper.getBlockState(pos).isAir()) {
                helper.setBlock(pos, Blocks.AIR);
            }
        });
        helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(8))
            .forEach(ItemEntity::discard);
    }

    static String snapshot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        StringBuilder text = new StringBuilder();
        helper.forEveryBlockInStructure(relative -> {
            BlockPos pos = helper.absolutePos(relative);
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                return;
            }
            text.append(relative.toShortString()).append(' ').append(state);
            BlockEntity entity = level.getBlockEntity(pos);
            if (entity != null) {
                text.append(entity.saveWithoutMetadata(level.registryAccess()));
            }
            text.append('\n');
        });
        level.getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(4)).stream()
            .map(item -> "ground " + item.getItem())
            .sorted()
            .forEach(line -> text.append(line).append('\n'));
        return text.toString().replaceAll(DISPLAY_ONLY, "_");
    }
}
