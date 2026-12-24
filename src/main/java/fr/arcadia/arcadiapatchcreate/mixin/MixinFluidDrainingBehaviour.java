package fr.arcadia.arcadiapatchcreate.mixin;

import com.simibubi.create.content.fluids.transfer.FluidDrainingBehaviour;
import com.simibubi.create.content.fluids.transfer.FluidManipulationBehaviour;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import fr.arcadia.arcadiapatchcreate.bridge.FluidSearchBridge;
import fr.arcadia.arcadiapatchcreate.runtime.FluidSearchVerifier;
import fr.arcadia.arcadiapatchcreate.runtime.FluidValidationRecord;
import fr.arcadia.arcadiapatchcreate.runtime.PatchModule;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Spares a pulley that drains a bottomless body the search that confirms it is still bottomless.
 *
 * <p>While it drains, the pulley walks the body again every 320 ticks or so, up to the block
 * threshold, only to conclude that nothing changed. The first such check is recorded with every
 * chunk section it read. As long as none of those sections saw a fluid change, the next check
 * waits the same number of ticks and ends the way Create's does, without reading a block. Any
 * fluid placed, removed or flowing in those sections, a chunk leaving, or a config change sends
 * the pulley back to a real search.
 */
@Mixin(value = FluidDrainingBehaviour.class, remap = false)
public abstract class MixinFluidDrainingBehaviour extends FluidManipulationBehaviour {

    @Shadow
    Fluid fluid;

    @Shadow
    List<BlockPosEntry> validationFrontier;

    /** The last check that found the body over the threshold, valid while what it read is unchanged. */
    @Unique
    @Nullable
    private FluidValidationRecord arcadiaPatchCreate$lastCheck;

    @Unique
    @Nullable
    private FluidValidationRecord arcadiaPatchCreate$recording;

    @Unique
    private int arcadiaPatchCreate$replayTicks;

    /** Verification only: how long the running check would have been replayed for. */
    @Unique
    private int arcadiaPatchCreate$predictedTicks;

    @Unique
    private boolean arcadiaPatchCreate$searching;

    private MixinFluidDrainingBehaviour(SmartBlockEntity be) {
        super(be);
    }

    @Inject(method = "revalidate", at = @At("TAIL"), require = 0)
    private void arcadiaPatchCreate$startCheck(BlockPos root, CallbackInfo ci) {
        FluidValidationRecord last = arcadiaPatchCreate$lastCheck;
        arcadiaPatchCreate$forget();
        boolean known = arcadiaPatchCreate$stillHolds(last, root);
        if (known && !FluidSearchVerifier.ENABLED) {
            arcadiaPatchCreate$lastCheck = last;
            arcadiaPatchCreate$replayTicks = last.ticks();
        } else if (PatchModule.HOSE_PULLEY.isEffective() && isInfinite()) {
            arcadiaPatchCreate$predictedTicks = known ? last.ticks() : 0;
            arcadiaPatchCreate$recording = new FluidValidationRecord(root, fluid, maxBlocks(), maxRange());
        }
    }

    @Inject(method = "continueValidation", at = @At("HEAD"), cancellable = true, require = 0)
    private void arcadiaPatchCreate$replayCheck(CallbackInfo ci) {
        if (arcadiaPatchCreate$replayTicks > 0) {
            FluidValidationRecord last = arcadiaPatchCreate$lastCheck;
            if (arcadiaPatchCreate$stillHolds(last, last.root())) {
                if (--arcadiaPatchCreate$replayTicks == 0) {
                    validationFrontier.clear();
                    setLongValidationTimer();
                    PatchRuntime.incrementHosePulleyReplayedValidations();
                }
                ci.cancel();
                return;
            }
            // The body changed under a replayed check. The frontier still holds only the root,
            // so Create's search starts here from its first block.
            arcadiaPatchCreate$forget();
        }

        arcadiaPatchCreate$searching = true;
        FluidValidationRecord recording = arcadiaPatchCreate$recording;
        if (recording != null) {
            recording.tick();
            ((FluidSearchBridge) this).arcadiaPatchCreate$record(recording);
        }
    }

    @Inject(method = "continueValidation", at = @At("RETURN"), require = 0)
    private void arcadiaPatchCreate$keepCheck(CallbackInfo ci) {
        arcadiaPatchCreate$searching = false;
        ((FluidSearchBridge) this).arcadiaPatchCreate$record(null);
        FluidValidationRecord recording = arcadiaPatchCreate$recording;
        if (recording == null || !validationFrontier.isEmpty()) {
            return;
        }

        // Create ends a check with the frontier empty and the pulley still infinite only when
        // the search reached the block threshold.
        boolean overThreshold = isInfinite() && recording.isComplete();
        if (arcadiaPatchCreate$predictedTicks > 0) {
            FluidSearchVerifier.validationCompared(getPos(),
                overThreshold && recording.ticks() == arcadiaPatchCreate$predictedTicks);
        }
        arcadiaPatchCreate$forget();
        if (overThreshold) {
            arcadiaPatchCreate$lastCheck = recording.sealed();
        }
    }

    @Inject(method = {"reset", "softReset"}, at = @At("HEAD"), require = 0)
    private void arcadiaPatchCreate$forgetOnReset(CallbackInfo ci) {
        // A reset from inside the search is the end of a check, handled when it returns.
        if (!arcadiaPatchCreate$searching) {
            arcadiaPatchCreate$forget();
        }
    }

    @Unique
    private boolean arcadiaPatchCreate$stillHolds(@Nullable FluidValidationRecord check, BlockPos root) {
        return check != null && PatchModule.HOSE_PULLEY.isEffective() && isInfinite()
            && getWorld() instanceof ServerLevel level && check.covers(root, fluid, maxBlocks(), maxRange())
            && canDrainInfinitely(fluid) && check.isUnchanged(level);
    }

    @Unique
    private void arcadiaPatchCreate$forget() {
        arcadiaPatchCreate$lastCheck = null;
        arcadiaPatchCreate$recording = null;
        arcadiaPatchCreate$replayTicks = 0;
        arcadiaPatchCreate$predictedTicks = 0;
    }
}
