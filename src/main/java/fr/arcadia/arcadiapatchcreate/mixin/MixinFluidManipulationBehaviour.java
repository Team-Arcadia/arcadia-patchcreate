package fr.arcadia.arcadiapatchcreate.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.simibubi.create.content.fluids.transfer.FluidManipulationBehaviour;
import com.simibubi.create.content.fluids.transfer.FluidManipulationBehaviour.BlockPosEntry;
import com.simibubi.create.content.fluids.transfer.FluidManipulationBehaviour.ChunkNotLoadedException;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.fluid.FluidHelper;
import fr.arcadia.arcadiapatchcreate.bridge.FluidSearchBridge;
import fr.arcadia.arcadiapatchcreate.runtime.FluidSearchVerifier;
import fr.arcadia.arcadiapatchcreate.runtime.FluidSearchWindow;
import fr.arcadia.arcadiapatchcreate.runtime.FluidValidationRecord;
import fr.arcadia.arcadiapatchcreate.runtime.PatchModule;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime;
import it.unimi.dsi.fastutil.booleans.BooleanArrayList;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import net.createmod.catnip.data.Iterate;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Runs the hose pulley's fluid search without its two expensive habits.
 *
 * <p>Create's {@code search} visits up to 1024 queued positions per tick. For each one it calls
 * {@code frontier.remove(0)} on an {@code ArrayList} that holds thousands of entries on a large
 * body, moving the whole list every time, and it resolves the chunk from scratch for the position
 * and for each of its neighbours, twice. On a body over the infinite threshold that search comes
 * back every few hundred ticks for as long as the pulley works.
 *
 * <p>The search below visits the same positions in the same order, with the same per-tick budget,
 * and leaves the frontier, the visited set and the callback in the state Create's would. Only the
 * bookkeeping changes: the consumed head of the frontier is dropped once at the end, and chunks
 * are looked up once each through a {@link FluidSearchWindow}.
 */
@Mixin(value = FluidManipulationBehaviour.class, remap = false)
public abstract class MixinFluidManipulationBehaviour extends BlockEntityBehaviour implements FluidSearchBridge {

    @Unique
    private static final int SEARCHED_PER_TICK = 1024;

    @Shadow
    BlockPos rootPos;

    @Shadow
    boolean infinite;

    @Unique
    @Nullable
    private FluidValidationRecord arcadiaPatchCreate$record;

    private MixinFluidManipulationBehaviour(SmartBlockEntity be) {
        super(be);
    }

    @Shadow
    protected abstract int maxRange();

    @Shadow
    protected abstract int maxBlocks();

    @Shadow
    protected abstract boolean canDrainInfinitely(Fluid fluid);

    @Override
    public void arcadiaPatchCreate$record(@Nullable FluidValidationRecord record) {
        arcadiaPatchCreate$record = record;
    }

    @Override
    public void arcadiaPatchCreate$markInfinite() {
        infinite = true;
    }

    @WrapMethod(method = "search", require = 0)
    private Fluid arcadiaPatchCreate$search(
        Fluid fluid,
        List<BlockPosEntry> frontier,
        Set<BlockPos> visited,
        BiConsumer<BlockPos, Integer> add,
        boolean searchDownward,
        Operation<Fluid> original
    ) throws ChunkNotLoadedException {
        if (!PatchModule.HOSE_PULLEY.isEffective() || !(getWorld() instanceof ServerLevel level)) {
            return original.call(fluid, frontier, visited, add, searchDownward);
        }
        PatchRuntime.incrementHosePulleySearches();
        if (FluidSearchVerifier.ENABLED) {
            return arcadiaPatchCreate$searchBothWays(level, fluid, frontier, visited, add, searchDownward, original);
        }
        return arcadiaPatchCreate$searchFast(level, fluid, frontier, visited, add, searchDownward);
    }

    /**
     * Orders the draining and filling queues as Create does, without the three vectors it builds
     * per comparison. Block centres are half-integers, so the distances it compares are exactly
     * the integer ones computed here.
     */
    @WrapMethod(method = "comparePositions", require = 0)
    private int arcadiaPatchCreate$comparePositions(BlockPosEntry e1, BlockPosEntry e2, Operation<Integer> original) {
        BlockPos root = rootPos;
        if (!PatchModule.HOSE_PULLEY.isEffective() || root == null) {
            return original.call(e1, e2);
        }

        int order = arcadiaPatchCreate$order(root, e1, e2);
        if (FluidSearchVerifier.ENABLED) {
            FluidSearchVerifier.orderCompared(getPos(), order == original.call(e1, e2));
        }
        return order;
    }

    @Unique
    private static int arcadiaPatchCreate$order(BlockPos root, BlockPosEntry e1, BlockPosEntry e2) {
        BlockPos pos1 = e1.pos();
        BlockPos pos2 = e2.pos();
        if (pos1.getY() != pos2.getY()) {
            return Integer.compare(pos2.getY(), pos1.getY());
        }
        int compareDistance = Integer.compare(e2.distance(), e1.distance());
        if (compareDistance != 0) {
            return compareDistance;
        }
        return Double.compare(pos2.distSqr(root), pos1.distSqr(root));
    }

    @Unique
    private Fluid arcadiaPatchCreate$searchFast(
        ServerLevel level,
        Fluid fluid,
        List<BlockPosEntry> frontier,
        Set<BlockPos> visited,
        BiConsumer<BlockPos, Integer> add,
        boolean searchDownward
    ) throws ChunkNotLoadedException {
        FluidSearchWindow world = new FluidSearchWindow(level, arcadiaPatchCreate$record);
        int maxBlocks = maxBlocks();
        int maxRange = maxRange();
        int maxRangeSq = maxRange * maxRange;
        int next = 0;

        try {
            for (int i = 0; i < SEARCHED_PER_TICK && next < frontier.size()
                && (visited.size() <= maxBlocks || !canDrainInfinitely(fluid)); i++) {
                BlockPosEntry entry = frontier.get(next++);
                BlockPos currentPos = entry.pos();
                if (!visited.add(currentPos)) {
                    continue;
                }

                if (!world.isLoaded(currentPos)) {
                    throw new ChunkNotLoadedException();
                }

                FluidState fluidState = world.getFluidState(currentPos);
                if (fluidState.isEmpty()) {
                    continue;
                }

                Fluid currentFluid = FluidHelper.convertToStill(fluidState.getType());
                if (fluid == null) {
                    fluid = currentFluid;
                }
                if (!currentFluid.isSame(fluid)) {
                    continue;
                }

                // The filling behaviour's callback appends to the frontier being walked.
                add.accept(currentPos, entry.distance());

                for (Direction side : Iterate.directions) {
                    if (!searchDownward && side == Direction.DOWN) {
                        continue;
                    }

                    BlockPos offsetPos = currentPos.relative(side);
                    if (!world.isLoaded(offsetPos)) {
                        throw new ChunkNotLoadedException();
                    }
                    if (visited.contains(offsetPos)) {
                        continue;
                    }
                    if (offsetPos.distSqr(rootPos) > maxRangeSq) {
                        continue;
                    }

                    FluidState nextFluidState = world.getFluidState(offsetPos);
                    if (nextFluidState.isEmpty()) {
                        continue;
                    }
                    Fluid nextFluid = nextFluidState.getType();
                    if (nextFluid == FluidHelper.convertToFlowing(nextFluid) && side == Direction.UP
                        && !VecHelper.onSameAxis(rootPos, offsetPos, Axis.Y)) {
                        continue;
                    }

                    frontier.add(new BlockPosEntry(offsetPos, entry.distance() + 1));
                }
            }
        } finally {
            frontier.subList(0, next).clear();
        }

        return fluid;
    }

    /**
     * Create's search on the real collections, then the patched one on copies taken beforehand,
     * and a comparison of everything either of them leaves behind.
     */
    @Unique
    private Fluid arcadiaPatchCreate$searchBothWays(
        ServerLevel level,
        Fluid fluid,
        List<BlockPosEntry> frontier,
        Set<BlockPos> visited,
        BiConsumer<BlockPos, Integer> add,
        boolean searchDownward,
        Operation<Fluid> original
    ) throws ChunkNotLoadedException {
        List<BlockPosEntry> fastFrontier = new ArrayList<>(frontier);
        Set<BlockPos> fastVisited = new HashSet<>(visited);

        List<BlockPosEntry> accepted = new ArrayList<>();
        BooleanArrayList requeued = new BooleanArrayList();
        BiConsumer<BlockPos, Integer> watchedAdd = (pos, distance) -> {
            int queued = frontier.size();
            add.accept(pos, distance);
            accepted.add(new BlockPosEntry(pos, distance));
            requeued.add(frontier.size() > queued);
        };
        Fluid found = null;
        boolean unloaded = false;
        try {
            found = original.call(fluid, frontier, visited, watchedAdd, searchDownward);
        } catch (Exception exception) {
            // Operation.call does not declare the checked exception Create's search throws.
            if (!(exception instanceof ChunkNotLoadedException)) {
                throw exception;
            }
            unloaded = true;
        }

        List<BlockPosEntry> fastAccepted = new ArrayList<>();
        BiConsumer<BlockPos, Integer> mirroredAdd = (pos, distance) -> {
            int index = fastAccepted.size();
            if (index < requeued.size() && requeued.getBoolean(index)) {
                fastFrontier.add(new BlockPosEntry(pos, distance));
            }
            fastAccepted.add(new BlockPosEntry(pos, distance));
        };
        Fluid fastFound = null;
        boolean fastUnloaded = false;
        try {
            fastFound = arcadiaPatchCreate$searchFast(level, fluid, fastFrontier, fastVisited, mirroredAdd,
                searchDownward);
        } catch (ChunkNotLoadedException exception) {
            fastUnloaded = true;
        }

        FluidSearchVerifier.searchCompared(getPos(), unloaded == fastUnloaded && found == fastFound
            && frontier.equals(fastFrontier) && visited.equals(fastVisited) && accepted.equals(fastAccepted));
        if (unloaded) {
            throw new ChunkNotLoadedException();
        }
        return found;
    }
}
