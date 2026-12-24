package fr.arcadia.arcadiapatchcreate.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fr.arcadia.arcadiapatchcreate.runtime.SpoutRecipeIndex;
import java.util.Optional;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

@Pseudo
@Mixin(targets = "com.simibubi.create.content.fluids.spout.FillingBySpout", remap = false)
public abstract class MixinFillingBySpout {

    @WrapOperation(
        method = "canItemBeFilled",
        at = @At(
            value = "INVOKE",
            target = "Lcom/simibubi/create/AllRecipeTypes;find(Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;)Ljava/util/Optional;"
        ),
        require = 0,
        remap = false
    )
    private static Optional<?> arcadiaPatchCreate$findInIndex(
        @Coerce Object recipeType,
        RecipeInput input,
        Level level,
        Operation<Optional<?>> original
    ) {
        Optional<?> found = SpoutRecipeIndex.find(recipeType, input, level);
        return found != null ? found : original.call(recipeType, input, level);
    }
}
