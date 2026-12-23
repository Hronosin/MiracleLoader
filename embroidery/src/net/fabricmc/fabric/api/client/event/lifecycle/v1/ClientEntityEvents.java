package net.fabricmc.fabric.api.client.event.lifecycle.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

/** Miracle Embroidery's stand-in for Fabric API's: entities coming into the client's level and leaving it. */
public final class ClientEntityEvents {

    /** An entity is now in the client's level. */
    public static final Event<Load> ENTITY_LOAD = EventFactory.create(Load.class);

    /** An entity leaves the client's level: removed, out of sight, or the level itself going (joining, respawning, leaving). */
    public static final Event<Unload> ENTITY_UNLOAD = EventFactory.create(Unload.class);

    private ClientEntityEvents() {
    }

    @FunctionalInterface
    public interface Load {
        void onLoad(Entity entity, ClientLevel level);
    }

    @FunctionalInterface
    public interface Unload {
        void onUnload(Entity entity, ClientLevel level);
    }
}
