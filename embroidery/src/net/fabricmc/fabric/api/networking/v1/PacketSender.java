package net.fabricmc.fabric.api.networking.v1;

import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Miracle Embroidery's stand-in for Fabric API's: who to send to, on the other end of a connection. */
public interface PacketSender {

    /** The packet that carries {@code payload} this way. */
    Packet<?> createPacket(CustomPacketPayload payload);

    default void sendPacket(Packet<?> packet) {
        sendPacket(packet, null);
    }

    default void sendPacket(CustomPacketPayload payload) {
        sendPacket(createPacket(payload));
    }

    /** Sends {@code packet}; {@code callback} (may be null) hears when it's gone. */
    void sendPacket(Packet<?> packet, ChannelFutureListener callback);

    default void sendPacket(CustomPacketPayload payload, ChannelFutureListener callback) {
        sendPacket(createPacket(payload), callback);
    }

    void disconnect(Component reason);
}
