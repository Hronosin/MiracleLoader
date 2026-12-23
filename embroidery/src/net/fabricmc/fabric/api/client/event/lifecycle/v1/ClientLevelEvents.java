package net.fabricmc.fabric.api.client.event.lifecycle.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

/** Miracle Embroidery's stand-in for Fabric API's: the client's level changing. */
public final class ClientLevelEvents {

    /** The client has a new level (joining, another dimension), its renderers told of it. */
    public static final Event<AfterClientLevelChange> AFTER_CLIENT_LEVEL_CHANGE = EventFactory.create(AfterClientLevelChange.class);

    private ClientLevelEvents() {
    }

    @FunctionalInterface
    public interface AfterClientLevelChange {
        void afterLevelChange(Minecraft client, ClientLevel level);
    }
}
