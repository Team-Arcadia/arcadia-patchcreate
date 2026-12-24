package fr.arcadia.arcadiapatchcreate.runtime;

import fr.arcadia.arcadiapatchcreate.bridge.FastDespawnBridge;
import java.util.Iterator;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Explosion;

/**
 * Recognises items thrown on the ground by a Create machine.
 *
 * <p>A Create class somewhere in the call stack is not enough: a crusher that kills a player is also
 * in the stack when the inventory falls. Anything dropped by a living entity, by a player action or
 * by an explosion therefore keeps its normal lifetime.
 */
public final class CreatePhysicalItemSupport {

    private static final String CREATE_PACKAGE_PREFIX = "com.simibubi.create.";
    private static final int MAX_FRAMES = 96;
    private static final StackWalker STACK_WALKER =
        StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);

    private CreatePhysicalItemSupport() {
    }

    public static void markIfEjectedByMachine(Entity entity) {
        if (!PatchModule.CREATE_DROPS.isEffective()
            || !(entity instanceof ItemEntity)
            || !(entity instanceof FastDespawnBridge item)
            || !isEjectedByMachine()) {
            return;
        }
        item.arcadiaPatchCreate$setDespawnDeadline(
            entity.level().getGameTime() + PatchRuntime.getCreatePhysicalItemsDespawnTicks());
        PatchRuntime.incrementCreatePhysicalItemMarks();
    }

    private static boolean isEjectedByMachine() {
        return STACK_WALKER.walk(frames -> {
            boolean createFound = false;
            Iterator<StackWalker.StackFrame> iterator = frames.limit(MAX_FRAMES).iterator();
            while (iterator.hasNext()) {
                Class<?> owner = iterator.next().getDeclaringClass();
                if (LivingEntity.class.isAssignableFrom(owner)
                    || owner == ServerPlayerGameMode.class
                    || owner == ServerGamePacketListenerImpl.class
                    || owner == Explosion.class) {
                    return false;
                }
                createFound |= owner.getName().startsWith(CREATE_PACKAGE_PREFIX);
            }
            return createFound;
        });
    }
}
