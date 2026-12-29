package net.fabricmc.fabric.api.client.networking.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;

/** Miracle Embroidery's stand-in for Fabric API's: this client logging in to a server. */
public final class ClientLoginConnectionEvents {

    /** The login is starting: the time to register this connection's own receivers. */
    public static final Event<Init> INIT = EventFactory.createArrayBacked(Init.class,
            callbacks -> (listener, client) -> {
                for (Init c : callbacks) {
                    c.onLoginStart(listener, client);
                }
            });

    /** The server asks its first question. */
    public static final Event<QueryStart> QUERY_START = EventFactory.createArrayBacked(QueryStart.class,
            callbacks -> (listener, client) -> {
                for (QueryStart c : callbacks) {
                    c.onLoginQueryStart(listener, client);
                }
            });

    /** The login ended without getting in. */
    public static final Event<Disconnect> DISCONNECT = EventFactory.createArrayBacked(Disconnect.class,
            callbacks -> (listener, client) -> {
                for (Disconnect c : callbacks) {
                    c.onLoginDisconnect(listener, client);
                }
            });

    private ClientLoginConnectionEvents() {
    }

    @FunctionalInterface
    public interface Init {
        void onLoginStart(ClientHandshakePacketListenerImpl listener, Minecraft client);
    }

    @FunctionalInterface
    public interface QueryStart {
        void onLoginQueryStart(ClientHandshakePacketListenerImpl listener, Minecraft client);
    }

    @FunctionalInterface
    public interface Disconnect {
        void onLoginDisconnect(ClientHandshakePacketListenerImpl listener, Minecraft client);
    }
}
