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
    }

    @FunctionalInterface
    public interface PlayPayloadHandler<T extends CustomPacketPayload> {
        void receive(T payload, Context context);
    }
}
