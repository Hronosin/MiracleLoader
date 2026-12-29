package net.fabricmc.fabric.api.networking.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;

/** Miracle Embroidery's stand-in for Fabric API's: a client logging in to this server. */
public final class ServerLoginConnectionEvents {

    /** The login is starting: the time to register this connection's own receivers. */
    public static final Event<Init> INIT = EventFactory.createArrayBacked(Init.class,
            callbacks -> (listener, server) -> {
                for (Init c : callbacks) {
                    c.onLoginInit(listener, server);
                }
            });

    /** The client is who it says: ask it what's needed before it's let in. */
    public static final Event<QueryStart> QUERY_START = EventFactory.createArrayBacked(QueryStart.class,
            callbacks -> (listener, server, sender, synchronizer) -> {
                for (QueryStart c : callbacks) {
                    c.onLoginStart(listener, server, sender, synchronizer);
                }
            });

    /** It left before it was let in. The connection is gone: nothing can be sent. */
    public static final Event<Disconnect> DISCONNECT = EventFactory.createArrayBacked(Disconnect.class,
            callbacks -> (listener, server) -> {
                for (Disconnect c : callbacks) {
                    c.onLoginDisconnect(listener, server);
                }
            });

    private ServerLoginConnectionEvents() {
    }

    @FunctionalInterface
    public interface Init {
        void onLoginInit(ServerLoginPacketListenerImpl listener, MinecraftServer server);
    }

    @FunctionalInterface
    public interface QueryStart {
        void onLoginStart(ServerLoginPacketListenerImpl listener, MinecraftServer server,
                          LoginPacketSender sender, ServerLoginNetworking.LoginSynchronizer synchronizer);
    }

    @FunctionalInterface
    public interface Disconnect {
        void onLoginDisconnect(ServerLoginPacketListenerImpl listener, MinecraftServer server);
    }
}
