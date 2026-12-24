package fr.arcadia.arcadiapatchcreate.mixin;

import fr.arcadia.arcadiapatchcreate.bridge.FastDespawnBridge;
import fr.arcadia.arcadiapatchcreate.runtime.PatchModule;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gives an item its own despawn deadline. The deadline is a plain field: an ordinary item costs one
 * comparison per tick, and nothing is added to its saved data.
 */
@Mixin(ItemEntity.class)
public abstract class MixinItemEntityFastDespawn implements FastDespawnBridge {

    @Unique
    private static final String arcadiaPatchCreate$DEADLINE_KEY = "ArcadiaPatchCreateFastDespawnDeadline";

    @Unique
    private long arcadiaPatchCreate$despawnDeadline = NONE;

    @Override
    public long arcadiaPatchCreate$getDespawnDeadline() {
        return arcadiaPatchCreate$despawnDeadline;
    }

    @Override
    public void arcadiaPatchCreate$setDespawnDeadline(long deadline) {
        arcadiaPatchCreate$despawnDeadline = deadline;
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void arcadiaPatchCreate$discardAtDeadline(CallbackInfo ci) {
        if (arcadiaPatchCreate$despawnDeadline == NONE || !PatchModule.CREATE_DROPS.isEffective()) {
            return;
        }
        ItemEntity self = (ItemEntity) (Object) this;
        if (!self.level().isClientSide && self.level().getGameTime() >= arcadiaPatchCreate$despawnDeadline) {
            self.discard();
        }
    }

    /**
     * Two marked stacks keep the earliest deadline. A stack that absorbs an ordinary item becomes
     * ordinary: a player's item must never inherit the short lifetime of the pile it fell on.
     */
    @Inject(method = "tryToMerge", at = @At("TAIL"))
    private void arcadiaPatchCreate$mergeDeadlines(ItemEntity other, CallbackInfo ci) {
        ItemEntity self = (ItemEntity) (Object) this;
        if (self.level().isClientSide || self.isRemoved() == other.isRemoved()) {
            return;
        }
        FastDespawnBridge otherItem = (FastDespawnBridge) other;
        long mine = arcadiaPatchCreate$despawnDeadline;
        long theirs = otherItem.arcadiaPatchCreate$getDespawnDeadline();
        long merged = mine == NONE || theirs == NONE ? NONE : Math.min(mine, theirs);
        if (self.isRemoved()) {
            otherItem.arcadiaPatchCreate$setDespawnDeadline(merged);
        } else {
            arcadiaPatchCreate$despawnDeadline = merged;
        }
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void arcadiaPatchCreate$saveDeadline(CompoundTag tag, CallbackInfo ci) {
        if (arcadiaPatchCreate$despawnDeadline != NONE) {
            tag.putLong(arcadiaPatchCreate$DEADLINE_KEY, arcadiaPatchCreate$despawnDeadline);
        }
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void arcadiaPatchCreate$loadDeadline(CompoundTag tag, CallbackInfo ci) {
        arcadiaPatchCreate$despawnDeadline = tag.contains(arcadiaPatchCreate$DEADLINE_KEY, Tag.TAG_LONG)
            ? tag.getLong(arcadiaPatchCreate$DEADLINE_KEY)
            : NONE;
    }
}
