package net.fabricmc.fabric.api.networking.v1;

import io.github.hronosin.miracle.embroidery.Wire;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientCommonPacketListener;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Miracle Embroidery's stand-in for Fabric API's: payloads between the server and players in a
 * world. Handlers run on the server thread.
 */
public final class ServerPlayNetworking {

    private ServerPlayNetworking() {
    }

    /**
     * Handles {@code type}'s payloads from every player. Registered in
     * {@link PayloadTypeRegistry#serverboundPlay()} first, or refused; false when it has a handler already.
     */
    public static <T extends CustomPacketPayload> boolean registerGlobalReceiver(CustomPacketPayload.Type<T> type,
                                                                                PlayPayloadHandler<T> handler) {
        return Wire.receiver(Wire.PLAY_TO_SERVER, Wire.SERVER_HANDLERS, type, handler);
    }

    /** Sends {@code payload} to {@code player}. */
    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        player.connection.send(createClientboundPacket(payload));
    }

    public static <T extends CustomPacketPayload> Packet<ClientCommonPacketListener> createClientboundPacket(T payload) {
        return new ClientboundCustomPayloadPacket(payload);
    }

    public static PacketSender getSender(ServerPlayer player) {
        return Wire.sender(player.connection);
    }

    /** Where a payload came from. */
    public interface Context {
        MinecraftServer server();

        ServerPlayer player();

        PacketSender responseSender();
    }

    @FunctionalInterface
    public interface PlayPayloadHandler<T extends CustomPacketPayload> {
        void receive(T payload, Context context);
    }
}
