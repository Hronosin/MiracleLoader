package net.fabricmc.fabric.api.networking.v1;

import io.github.hronosin.miracle.embroidery.Doorbell;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;

import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Future;

/** Miracle Embroidery's stand-in for Fabric API's: what a server asks a client that's logging in, and its answers. */
public final class ServerLoginNetworking {

    private ServerLoginNetworking() {
    }

    /** Hears every client's answers on {@code channelName}; false if something already does. */
    public static boolean registerGlobalReceiver(Identifier channelName, LoginQueryResponseHandler channelHandler) {
        return Doorbell.SERVER.register(channelName, channelHandler);
    }

    /** What heard {@code channelName}, no longer; null if nothing did. */
    public static LoginQueryResponseHandler unregisterGlobalReceiver(Identifier channelName) {
        return Doorbell.SERVER.unregister(channelName);
    }

    public static Set<Identifier> getGlobalReceivers() {
        return Doorbell.SERVER.channels();
    }

    /** The same, for one client's login. */
    public static boolean registerReceiver(ServerLoginPacketListenerImpl packetListener, Identifier channelName,
                                           LoginQueryResponseHandler responseHandler) {
        return Doorbell.host(Objects.requireNonNull(packetListener, "Packet listener cannot be null")).register(channelName, responseHandler);
    }

    public static LoginQueryResponseHandler unregisterReceiver(ServerLoginPacketListenerImpl packetListener, Identifier channelName) {
        return Doorbell.host(Objects.requireNonNull(packetListener, "Packet listener cannot be null")).unregister(channelName);
    }

    public static MinecraftServer getServer(ServerLoginPacketListenerImpl listener) {
        return Doorbell.host(Objects.requireNonNull(listener, "Packet listener cannot be null")).server();
    }

    public static LoginPacketSender getSender(ServerLoginPacketListenerImpl listener) {
        return Doorbell.host(Objects.requireNonNull(listener, "Packet listener cannot be null"));
    }

    @FunctionalInterface
    public interface LoginQueryResponseHandler {
        /**
         * The client's answer, on the network's thread. {@code understood}: whether it knew the
         * channel; if not, {@code buf} is empty.
         */
        void receive(MinecraftServer server, ServerLoginPacketListenerImpl listener, boolean understood, FriendlyByteBuf buf,
                     LoginSynchronizer synchronizer, PacketSender responseSender);
    }

    /** Holds the login back: the client isn't let in until every future given is done. */
    @FunctionalInterface
    public interface LoginSynchronizer {
        void waitFor(Future<?> future);
    }
}
