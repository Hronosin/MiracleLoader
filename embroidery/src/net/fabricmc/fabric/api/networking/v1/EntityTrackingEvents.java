package net.fabricmc.fabric.api.networking.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/** Miracle Embroidery's stand-in for Fabric API's: a player starting, or stopping, to track an entity. */
public final class EntityTrackingEvents {

    /** A player starts tracking an entity: its spawn packet has just been sent to them. */
    public static final Event<StartTracking> START_TRACKING = EventFactory.create(StartTracking.class);

    /** A player stops tracking an entity: before its removal packet is sent to them. */
    public static final Event<StopTracking> STOP_TRACKING = EventFactory.create(StopTracking.class);

    private EntityTrackingEvents() {
    }

    @FunctionalInterface
    public interface StartTracking {
        void onStartTracking(Entity trackedEntity, ServerPlayer player);
    }

    @FunctionalInterface
    public interface StopTracking {
        void onStopTracking(Entity trackedEntity, ServerPlayer player);
    }
}
