package fr.arcadia.arcadiapatchcreate.mixin;

import com.simibubi.create.content.fluids.transfer.FluidFillingBehaviour;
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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The filling counterpart of {@link MixinFluidDrainingBehaviour}: a pulley pouring into a body
 * over the block threshold repeats the same infinity check for as long as it works, and skips it
 * here while none of the chunk sections the last one read saw a fluid change.
 */
@Mixin(value = FluidFillingBehaviour.class, remap = false)
public abstract class MixinFluidFillingBehaviour extends FluidManipulationBehaviour {

    @Shadow
    List<BlockPosEntry> infinityCheckFrontier;

    /** Root of an infinity check that {@code tryDeposit} queued and that has not ticked yet. */
    @Unique
    @Nullable
    private BlockPos arcadiaPatchCreate$queuedRoot;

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

    private MixinFluidFillingBehaviour(SmartBlockEntity be) {
        super(be);
    }

    // The second softReset of tryDeposit follows the lines that queue a new infinity check.
    @Inject(
        method = "tryDeposit",
        at = @At(
            value = "INVOKE",
            target = "Lcom/simibubi/create/content/fluids/transfer/FluidFillingBehaviour;"
                + "softReset(Lnet/minecraft/core/BlockPos;)V",
            ordinal = 1
        ),
        require = 0
    )
    private void arcadiaPatchCreate$queueCheck(
        Fluid fluid,
        BlockPos root,
        boolean simulate,
        CallbackInfoReturnable<Boolean> cir
    ) {
        FluidValidationRecord last = arcadiaPatchCreate$lastCheck;
        arcadiaPatchCreate$forget();
        arcadiaPatchCreate$lastCheck = last;
        arcadiaPatchCreate$queuedRoot = root;
    }

    @Inject(method = "continueValidation", at = @At("HEAD"), cancellable = true, require = 0)
    private void arcadiaPatchCreate$replayCheck(Fluid fluid, CallbackInfo ci) {
        BlockPos root = arcadiaPatchCreate$queuedRoot;
        if (root != null) {
            FluidValidationRecord last = arcadiaPatchCreate$lastCheck;
            arcadiaPatchCreate$forget();
            boolean known = arcadiaPatchCreate$stillHolds(last, root, fluid);
            if (known && !FluidSearchVerifier.ENABLED) {
                arcadiaPatchCreate$lastCheck = last;
                arcadiaPatchCreate$replayTicks = last.ticks();
            } else if (PatchModule.HOSE_PULLEY.isEffective()) {
                arcadiaPatchCreate$predictedTicks = known ? last.ticks() : 0;
                arcadiaPatchCreate$recording = new FluidValidationRecord(root, fluid, maxBlocks(), maxRange());
            }
        }

        if (arcadiaPatchCreate$replayTicks > 0) {
            FluidValidationRecord last = arcadiaPatchCreate$lastCheck;
            if (arcadiaPatchCreate$stillHolds(last, last.root(), fluid)) {
                if (--arcadiaPatchCreate$replayTicks == 0) {
                    arcadiaPatchCreate$endOverThreshold();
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
    private void arcadiaPatchCreate$keepCheck(Fluid fluid, CallbackInfo ci) {
        arcadiaPatchCreate$searching = false;
        ((FluidSearchBridge) this).arcadiaPatchCreate$record(null);
        FluidValidationRecord recording = arcadiaPatchCreate$recording;
        if (recording == null || !infinityCheckFrontier.isEmpty()) {
            return;
        }

        // Create ends a check with the frontier empty and the pulley infinite only when the
        // search reached the block threshold.
        boolean overThreshold = isInfinite() && recording.isComplete() && maxBlocks() != -1 && !fillInfinite();
        if (arcadiaPatchCreate$predictedTicks > 0) {
            FluidSearchVerifier.validationCompared(getPos(),
                overThreshold && recording.ticks() == arcadiaPatchCreate$predictedTicks);
        }
        arcadiaPatchCreate$forget();
        if (overThreshold) {
            arcadiaPatchCreate$lastCheck = recording.sealed();
        }
    }

    @Inject(method = "reset", at = @At("HEAD"), require = 0)
    private void arcadiaPatchCreate$forgetOnReset(CallbackInfo ci) {
        // A reset from inside the check is part of its ending, handled where the check ends.
        if (!arcadiaPatchCreate$searching) {
            arcadiaPatchCreate$forget();
        }
    }

    /** What Create's {@code continueValidation} does when its search reaches the block threshold. */
    @Unique
    private void arcadiaPatchCreate$endOverThreshold() {
        if (!isInfinite()) {
            arcadiaPatchCreate$searching = true;
            reset();
            arcadiaPatchCreate$searching = false;
            ((FluidSearchBridge) this).arcadiaPatchCreate$markInfinite();
            blockEntity.sendData();
        }
        infinityCheckFrontier.clear();
        setLongValidationTimer();
    }

    @Unique
    private boolean arcadiaPatchCreate$stillHolds(@Nullable FluidValidationRecord check, BlockPos root, Fluid fluid) {
        return check != null && PatchModule.HOSE_PULLEY.isEffective() && maxBlocks() != -1 && !fillInfinite()
            && getWorld() instanceof ServerLevel level && check.covers(root, fluid, maxBlocks(), maxRange())
            && check.isUnchanged(level);
    }

    @Unique
    private void arcadiaPatchCreate$forget() {
        arcadiaPatchCreate$queuedRoot = null;
        arcadiaPatchCreate$lastCheck = null;
        arcadiaPatchCreate$recording = null;
        arcadiaPatchCreate$replayTicks = 0;
        arcadiaPatchCreate$predictedTicks = 0;
    }
}
