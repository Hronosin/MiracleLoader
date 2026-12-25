package net.fabricmc.fabric.api.networking.v1;

import io.github.hronosin.miracle.embroidery.Wire;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientCommonPacketListener;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import java.util.Set;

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

    public static PlayPayloadHandler<?> unregisterGlobalReceiver(Identifier id) {
        return (PlayPayloadHandler<?>) Wire.SERVER_HANDLERS.remove(id);
    }

    public static Set<Identifier> getGlobalReceivers() {
        return Set.copyOf(Wire.SERVER_HANDLERS.keySet());
    }

    /** Handles {@code type}'s payloads from one player, until they leave. */
    public static <T extends CustomPacketPayload> boolean registerReceiver(ServerGamePacketListenerImpl handler,
                                                                          CustomPacketPayload.Type<T> type, PlayPayloadHandler<T> receiver) {
        return Wire.receiver(Wire.PLAY_TO_SERVER, Wire.serverHere(handler), type, receiver);
    }

    public static PlayPayloadHandler<?> unregisterReceiver(ServerGamePacketListenerImpl handler, Identifier id) {
        return (PlayPayloadHandler<?>) Wire.serverHere(handler).remove(id);
    }

    /** The ids the server receives from this player: the player's own receivers and the global ones. */
    public static Set<Identifier> getReceived(ServerGamePacketListenerImpl handler) {
        Set<Identifier> out = new java.util.HashSet<>(Wire.SERVER_HANDLERS.keySet());
        out.addAll(Wire.serverHere(handler).keySet());
        return out;
    }

    public static Set<Identifier> getReceived(ServerPlayer player) {
        return getReceived(player.connection);
    }

    public static Set<Identifier> getSendable(ServerGamePacketListenerImpl handler) {
        return Set.copyOf(Wire.playerHears(handler));
    }

    public static PacketSender getSender(ServerGamePacketListenerImpl handler) {
        return Wire.sender(handler);
    }

    /** The ids the player's client said it listens to. */
    public static Set<Identifier> getSendable(ServerPlayer player) {
        return Set.copyOf(Wire.playerHears(player.connection));
    }

    public static boolean canSend(ServerPlayer player, Identifier id) {
        return Wire.playerHears(player.connection).contains(id);
    }

    public static boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type) {
        return canSend(player, type.id());
    }

    public static boolean canSend(ServerGamePacketListenerImpl handler, Identifier id) {
        return Wire.playerHears(handler).contains(id);
    }

    public static boolean canSend(ServerGamePacketListenerImpl handler, CustomPacketPayload.Type<?> type) {
        return canSend(handler, type.id());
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

        /** The player's connection's context. */
        default net.fabricmc.fabric.api.networking.v1.context.PacketContext packetContext() {
            return io.github.hronosin.miracle.embroidery.Contexts.of(player().connection);
        }
    }

    @FunctionalInterface
    public interface PlayPayloadHandler<T extends CustomPacketPayload> {
        void receive(T payload, Context context);
    }
}
