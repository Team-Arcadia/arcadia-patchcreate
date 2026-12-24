package fr.arcadia.arcadiapatchcreate.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import fr.arcadia.arcadiapatchcreate.ArcadiaPatchCreate;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

/**
 * Discards a contraption whose saved data cannot be read, instead of failing the load.
 *
 * <p>Create's own method runs untouched. Only its failure is handled, so whatever a future version
 * reads here is still read.
 */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.contraptions.AbstractContraptionEntity", remap = false)
public abstract class MixinAbstractContraptionEntity {

    @Unique
    private static final AtomicLong arcadiaPatchCreate$UNREADABLE = new AtomicLong();

    @WrapMethod(method = "readAdditional", require = 0, remap = false)
    private void arcadiaPatchCreate$readAdditionalSafely(
        CompoundTag compound,
        boolean spawnData,
        Operation<Void> original
    ) {
        try {
            original.call(compound, spawnData);
        } catch (RuntimeException | LinkageError | StackOverflowError error) {
            long failures = arcadiaPatchCreate$UNREADABLE.incrementAndGet();
            Entity self = (Entity) (Object) this;
            if (failures <= 3 || failures % 128L == 0L) {
                ArcadiaPatchCreate.LOGGER.warn(
                    "[ArcadiaPatchCreate] Discarding an unreadable Create contraption at {}. type={} failures={}",
                    self.blockPosition(),
                    compound.getCompound("Contraption").getString("Type"),
                    failures,
                    error
                );
            }
            self.discard();
        }
    }
}
