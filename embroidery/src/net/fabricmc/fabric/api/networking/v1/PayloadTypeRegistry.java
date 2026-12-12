package net.fabricmc.fabric.api.networking.v1;

import io.github.hronosin.miracle.embroidery.Wire;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the payloads a mod sends, by direction and
 * phase, each with its codec. A payload is registered once, before anything is sent or received.
 */
public interface PayloadTypeRegistry<B extends FriendlyByteBuf> {

    /** Registers {@code type} with {@code codec}; a second time for one id is refused. */
    <T extends CustomPacketPayload> CustomPacketPayload.TypeAndCodec<? super B, T> register(CustomPacketPayload.Type<T> type,
                                                                                          StreamCodec<? super B, T> codec);

    static PayloadTypeRegistry<FriendlyByteBuf> serverboundConfiguration() {
        return Wire.CONFIG_TO_SERVER;
    }

    static PayloadTypeRegistry<FriendlyByteBuf> clientboundConfiguration() {
        return Wire.CONFIG_TO_CLIENT;
    }

    static PayloadTypeRegistry<RegistryFriendlyByteBuf> serverboundPlay() {
        return Wire.PLAY_TO_SERVER;
    }

    static PayloadTypeRegistry<RegistryFriendlyByteBuf> clientboundPlay() {
        return Wire.PLAY_TO_CLIENT;
    }
}
