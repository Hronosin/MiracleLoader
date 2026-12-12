package net.fabricmc.fabric.api.networking.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/** Miracle Embroidery's stand-in for Fabric API's: players coming into the world and leaving it. */
public final class ServerPlayConnectionEvents {

    /** A player's connection is starting: the time to register its own receivers. */
    public static final Event<Init> INIT = EventFactory.createArrayBacked(Init.class,
            callbacks -> (handler, server) -> {
                for (Init c : callbacks) {
                    c.onPlayInit(handler, server);
                }
            });

    /** A player is in the world, ready for payloads. */
    public static final Event<Join> JOIN = EventFactory.createArrayBacked(Join.class,
            callbacks -> (handler, sender, server) -> {
                for (Join c : callbacks) {
                    c.onPlayReady(handler, sender, server);
                }
            });

    /** A player's connection is gone. */
    public static final Event<Disconnect> DISCONNECT = EventFactory.createArrayBacked(Disconnect.class,
            callbacks -> (handler, server) -> {
                for (Disconnect c : callbacks) {
                    c.onPlayDisconnect(handler, server);
                }
            });

    private ServerPlayConnectionEvents() {
    }

    @FunctionalInterface
    public interface Init {
        void onPlayInit(ServerGamePacketListenerImpl handler, MinecraftServer server);
    }

    @FunctionalInterface
    public interface Join {
        void onPlayReady(ServerGamePacketListenerImpl handler, PacketSender sender, MinecraftServer server);
    }

    @FunctionalInterface
    public interface Disconnect {
        void onPlayDisconnect(ServerGamePacketListenerImpl handler, MinecraftServer server);
    }
}
