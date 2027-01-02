package fr.arcadia.arcadiapatchcreate.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fr.arcadia.arcadiapatchcreate.runtime.CraftingRecipeIndex;
import java.util.List;
import java.util.Optional;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Both searches only ask for crafting recipes, which the index covers. */
@Pseudo
@Mixin(targets = "dev.averageanime.block.type.display.FoodConversion", remap = false)
public abstract class MixinFoodConversion {

    @WrapOperation(
        method = "craftPair",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/item/crafting/RecipeManager;getRecipeFor(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;)Ljava/util/Optional;"
        ),
        require = 0,
        remap = false
    )
    private static Optional<?> arcadiaPatchCreate$skipHopelessPair(
        RecipeManager manager,
        RecipeType<?> type,
        RecipeInput input,
        Level level,
        Operation<Optional<?>> original
    ) {
        return CraftingRecipeIndex.matchesNothing(manager, input, level)
            ? Optional.empty()
            : original.call(manager, type, input, level);
    }

    @WrapOperation(
        method = "craftSeveral",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/item/crafting/RecipeManager;getRecipesFor(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;)Ljava/util/List;"
        ),
        require = 0,
        remap = false
    )
    private static List<?> arcadiaPatchCreate$skipHopelessServings(
        RecipeManager manager,
        RecipeType<?> type,
        RecipeInput input,
        Level level,
        Operation<List<?>> original
    ) {
        return CraftingRecipeIndex.matchesNothing(manager, input, level)
            ? List.of()
            : original.call(manager, type, input, level);
    }
}
