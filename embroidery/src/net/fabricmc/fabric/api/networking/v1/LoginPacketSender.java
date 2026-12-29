package net.fabricmc.fabric.api.networking.v1;

import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.Identifier;

import java.util.Objects;

/** Miracle Embroidery's stand-in for Fabric API's: a server asking a client that's logging in, by channel; it can't be sent payloads yet. */
public interface LoginPacketSender extends PacketSender {

    /** The query packet that asks {@code channelName} with {@code buf}. */
    Packet<?> createPacket(Identifier channelName, FriendlyByteBuf buf);

    default void sendPacket(Identifier channel, FriendlyByteBuf buf) {
        sendPacket(createPacket(Objects.requireNonNull(channel, "Channel cannot be null"),
                Objects.requireNonNull(buf, "Payload cannot be null")));
    }

    default void sendPacket(Identifier channel, FriendlyByteBuf buf, ChannelFutureListener callback) {
        sendPacket(createPacket(Objects.requireNonNull(channel, "Channel cannot be null"),
                Objects.requireNonNull(buf, "Payload cannot be null")), callback);
    }
}
