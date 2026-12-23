package net.fabricmc.fabric.api.event.lifecycle.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Miracle Embroidery's stand-in for Fabric API's: entities coming into a server level and leaving it, and what they wear. */
public final class ServerEntityEvents {

    /** An entity is now in a level: spawned, loaded with its chunk, or arrived. */
    public static final Event<Load> ENTITY_LOAD = EventFactory.createArrayBacked(Load.class,
            callbacks -> (entity, level) -> {
                for (Load c : callbacks) {
                    c.onLoad(entity, level);
                }
            });

    /** An entity leaves a level: removed, unloaded with its chunk, or gone elsewhere. */
    public static final Event<Unload> ENTITY_UNLOAD = EventFactory.createArrayBacked(Unload.class,
            callbacks -> (entity, level) -> {
                for (Unload c : callbacks) {
                    c.onUnload(entity, level);
                }
            });

    /**
     * Whether an entity may come into a level at all ({@code loadedFromDisk}: with a chunk, rather
     * than spawned): the first listener to say no keeps it out.
     */
    public static final Event<AllowLoad> ALLOW_LOAD = EventFactory.createArrayBacked(AllowLoad.class,
            callbacks -> (entity, level, reason, loadedFromDisk) -> {
                for (AllowLoad c : callbacks) {
                    if (!c.onAllowLoad(entity, level, reason, loadedFromDisk)) {
                        return false;
                    }
                }
                return true;
            });

    /** A living entity's equipment in a slot changed, as the server notices it (once a tick). */
    public static final Event<EquipmentChange> EQUIPMENT_CHANGE = EventFactory.createArrayBacked(EquipmentChange.class,
            callbacks -> (entity, slot, previous, current) -> {
                for (EquipmentChange c : callbacks) {
                    c.onChange(entity, slot, previous, current);
                }
            });

    private ServerEntityEvents() {
    }

    @FunctionalInterface
    public interface Load {
        void onLoad(Entity entity, ServerLevel level);
    }

    @FunctionalInterface
    public interface Unload {
        void onUnload(Entity entity, ServerLevel level);
    }

    @FunctionalInterface
    public interface AllowLoad {
        boolean onAllowLoad(Entity entity, ServerLevel level, net.minecraft.world.entity.EntitySpawnReason spawnReason, boolean loadedFromDisk);
    }

    @FunctionalInterface
    public interface EquipmentChange {
        void onChange(net.minecraft.world.entity.LivingEntity livingEntity, net.minecraft.world.entity.EquipmentSlot equipmentSlot,
                net.minecraft.world.item.ItemStack previousStack, net.minecraft.world.item.ItemStack currentStack);
    }
}
