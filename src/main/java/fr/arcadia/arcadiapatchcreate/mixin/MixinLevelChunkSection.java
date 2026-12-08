package fr.arcadia.arcadiapatchcreate.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import fr.arcadia.arcadiapatchcreate.bridge.FluidChangeCounter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Counts the block changes that replace a fluid, per chunk section.
 *
 * <p>Every block written to a loaded chunk ends up here, whichever way it was placed, so an
 * unchanged count means that no fluid appeared, vanished or changed level in the section. Changes
 * that leave the fluid alone, such as kelp growing, are not counted.
 */
@Mixin(LevelChunkSection.class)
public abstract class MixinLevelChunkSection implements FluidChangeCounter {

    // Chunk generation writes sections from worker threads, one thread per section at a time.
    @Unique
    private int arcadiaPatchCreate$fluidChanges;

    @ModifyReturnValue(
        method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)"
            + "Lnet/minecraft/world/level/block/state/BlockState;",
        at = @At("RETURN"),
        require = 0
    )
    private BlockState arcadiaPatchCreate$countFluidChange(
        BlockState previous,
        int x,
        int y,
        int z,
        BlockState state,
        boolean useLocks
    ) {
        if (previous.getFluidState() != state.getFluidState()) {
            arcadiaPatchCreate$fluidChanges++;
        }
        return previous;
    }

    @Override
    public int arcadiaPatchCreate$fluidChanges() {
        return arcadiaPatchCreate$fluidChanges;
    }
}
