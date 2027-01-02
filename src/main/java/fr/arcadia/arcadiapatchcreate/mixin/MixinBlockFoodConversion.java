package fr.arcadia.arcadiapatchcreate.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import fr.arcadia.arcadiapatchcreate.runtime.PatchModule;
import fr.arcadia.arcadiapatchcreate.runtime.PatchRuntime;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Create: Food tries to convert the block under every click, deployers included. It searches all the
 * crafting recipes, and only then checks that the block can be converted at all.
 *
 * <p>The same check is made first here. It reads the block, its tags and its item, so it cannot fail
 * nor change anything, and a refused block ends in the same answer either way.
 */
@Pseudo
@Mixin(targets = "dev.averageanime.block.type.display.BlockFoodConversion", remap = false)
public abstract class MixinBlockFoodConversion {

    @Shadow(remap = false)
    private static boolean isEligible(BlockState state, ItemStack placedStack, boolean sliceable) {
        throw new AssertionError();
    }

    @Inject(
        method = "tryTransform",
        at = @At(
            value = "INVOKE",
            target = "Ldev/averageanime/block/type/display/FoodConversion;resolve(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;I)Ldev/averageanime/block/type/display/FoodConversion$Outcome;"
        ),
        cancellable = true,
        require = 0,
        remap = false
    )
    private static void arcadiaPatchCreate$checkBlockFirst(
        Player player,
        Level level,
        InteractionHand hand,
        BlockPos pos,
        CallbackInfoReturnable<Boolean> cir,
        @Local BlockState state,
        @Local(ordinal = 1) ItemStack placedStack,
        @Local boolean sliceable
    ) {
        if (PatchModule.CREATE_FOOD.isEffective() && !isEligible(state, placedStack, sliceable)) {
            PatchRuntime.incrementCreateFoodSkips();
            cir.setReturnValue(false);
        }
    }
}
