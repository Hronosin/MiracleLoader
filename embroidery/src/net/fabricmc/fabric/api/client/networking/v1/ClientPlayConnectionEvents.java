package net.fabricmc.fabric.api.client.networking.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;

/** Miracle Embroidery's stand-in for Fabric API's: the client coming into a world and leaving it. */
public final class ClientPlayConnectionEvents {

    /** The connection to a world is starting: the time to register this connection's own receivers. */
    public static final Event<Init> INIT = EventFactory.createArrayBacked(Init.class,
            callbacks -> (handler, client) -> {
                for (Init c : callbacks) {
                    c.onPlayInit(handler, client);
                }
            });

    /** In a world, ready for payloads. */
    public static final Event<Join> JOIN = EventFactory.createArrayBacked(Join.class,
            callbacks -> (handler, sender, client) -> {
                for (Join c : callbacks) {
                    c.onPlayReady(handler, sender, client);
                }
            });

    /** The connection to the world is gone. */
    public static final Event<Disconnect> DISCONNECT = EventFactory.createArrayBacked(Disconnect.class,
            callbacks -> (handler, client) -> {
                for (Disconnect c : callbacks) {
                    c.onPlayDisconnect(handler, client);
                }
            });

    private ClientPlayConnectionEvents() {
    }

    @FunctionalInterface
    public interface Init {
        void onPlayInit(ClientPacketListener handler, Minecraft client);
    }

    @FunctionalInterface
    public interface Join {
        void onPlayReady(ClientPacketListener handler, PacketSender sender, Minecraft client);
    }

    @FunctionalInterface
    public interface Disconnect {
        void onPlayDisconnect(ClientPacketListener handler, Minecraft client);
    }
}
