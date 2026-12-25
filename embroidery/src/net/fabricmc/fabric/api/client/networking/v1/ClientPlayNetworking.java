package net.fabricmc.fabric.api.client.networking.v1;

import io.github.hronosin.miracle.embroidery.Wire;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerCommonPacketListener;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.HashSet;
import java.util.Set;

/**
 * Miracle Embroidery's stand-in for Fabric API's: payloads between the client and the server of
 * the world it's in. Handlers run on the client thread.
 */
public final class ClientPlayNetworking {

    private ClientPlayNetworking() {
    }

    /**
     * Handles {@code type}'s payloads from any server. Registered in
     * {@link PayloadTypeRegistry#clientboundPlay()} first, or refused; false when it has a handler already.
     */
    public static <T extends CustomPacketPayload> boolean registerGlobalReceiver(CustomPacketPayload.Type<T> type,
                                                                                PlayPayloadHandler<T> handler) {
        return Wire.receiver(Wire.PLAY_TO_CLIENT, Wire.CLIENT_HANDLERS, type, handler);
    }

    public static PlayPayloadHandler<?> unregisterGlobalReceiver(Identifier id) {
        return (PlayPayloadHandler<?>) Wire.CLIENT_HANDLERS.remove(id);
    }

    public static Set<Identifier> getGlobalReceivers() {
        return Set.copyOf(Wire.CLIENT_HANDLERS.keySet());
    }

    /** Handles {@code type}'s payloads on this connection only, until it's gone; outside a world, refused. */
    public static <T extends CustomPacketPayload> boolean registerReceiver(CustomPacketPayload.Type<T> type, PlayPayloadHandler<T> handler) {
        inGame("register a receiver");
        return Wire.receiver(Wire.PLAY_TO_CLIENT, Wire.CLIENT_HERE, type, handler);
    }

    public static PlayPayloadHandler<?> unregisterReceiver(Identifier id) {
        inGame("unregister a receiver");
        return (PlayPayloadHandler<?>) Wire.CLIENT_HERE.remove(id);
    }

    /** The ids this connection receives: its own receivers and the global ones. */
    public static Set<Identifier> getReceived() {
        inGame("get the received channels");
        Set<Identifier> out = new HashSet<>(Wire.CLIENT_HANDLERS.keySet());
        out.addAll(Wire.CLIENT_HERE.keySet());
        return out;
    }

    /** The ids the server said it listens to. */
    public static Set<Identifier> getSendable() {
        inGame("get the sendable channels");
        return Set.copyOf(Wire.SERVER_HEARS);
    }

    public static boolean canSend(Identifier id) {
        return Minecraft.getInstance().getConnection() != null && Wire.SERVER_HEARS.contains(id);
    }

    public static boolean canSend(CustomPacketPayload.Type<?> type) {
        return canSend(type.id());
    }

    private static void inGame(String what) {
        if (Minecraft.getInstance().getConnection() == null) {
            throw new IllegalStateException("Cannot " + what + " while not in game!");
        }
    }

    /** Sends {@code payload} to the server; outside a world, refused. */
    public static void send(CustomPacketPayload payload) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            throw new IllegalStateException("Cannot send packets when not in game!");
        }
        connection.send(createServerboundPacket(payload));
    }

    public static <T extends CustomPacketPayload> Packet<ServerCommonPacketListener> createServerboundPacket(T payload) {
        return new ServerboundCustomPayloadPacket(payload);
    }

    public static PacketSender getSender() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            throw new IllegalStateException("Cannot get the packet sender when not in game!");
        }
        return Wire.sender(connection);
    }

    /** Where a payload came from. */
    public interface Context {
        Minecraft client();

        LocalPlayer player();

        PacketSender responseSender();

        /** The client's connection's context. */
        default net.fabricmc.fabric.api.networking.v1.context.PacketContext packetContext() {
            return io.github.hronosin.miracle.embroidery.Contexts.of(java.util.Objects.requireNonNull(client().getConnection(),
                    "this.client().getConnection() is null!"));
        }
    }

    @FunctionalInterface
    public interface PlayPayloadHandler<T extends CustomPacketPayload> {
        void receive(T payload, Context context);
    }
}
