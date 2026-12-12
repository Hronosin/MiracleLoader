package net.fabricmc.fabric.api.client.event.lifecycle.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.Minecraft;

/** Miracle Embroidery's stand-in for Fabric API's: the client started, and stopping. */
public final class ClientLifecycleEvents {

    /** When the client's loop is about to start: the game's thread is known. */
    public static final Event<ClientStarted> CLIENT_STARTED = EventFactory.createArrayBacked(ClientStarted.class,
            callbacks -> client -> {
                for (ClientStarted c : callbacks) {
                    c.onClientStarted(client);
                }
            });

    /** When the client is closing, before its level and resources go. */
    public static final Event<ClientStopping> CLIENT_STOPPING = EventFactory.createArrayBacked(ClientStopping.class,
            callbacks -> client -> {
                for (ClientStopping c : callbacks) {
                    c.onClientStopping(client);
                }
            });

    private ClientLifecycleEvents() {
    }

    @FunctionalInterface
    public interface ClientStarted {
        void onClientStarted(Minecraft client);
    }

    @FunctionalInterface
    public interface ClientStopping {
        void onClientStopping(Minecraft client);
    }
}
