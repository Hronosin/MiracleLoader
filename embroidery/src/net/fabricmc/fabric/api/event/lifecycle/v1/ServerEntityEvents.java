package net.fabricmc.fabric.api.event.lifecycle.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Miracle Embroidery's stand-in for Fabric API's: entities coming into a server level and leaving it. */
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
}
