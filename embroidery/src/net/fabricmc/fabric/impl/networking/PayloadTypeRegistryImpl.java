package net.fabricmc.fabric.impl.networking;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Miracle Embroidery's stand-in for Fabric API's (an inside class, which some mods reach for
 * anyway): one direction's and phase's payloads, each with its codec.
 */
public class PayloadTypeRegistryImpl<B extends FriendlyByteBuf> implements PayloadTypeRegistry<B> {

    public static final PayloadTypeRegistryImpl<FriendlyByteBuf> SERVERBOUND_CONFIGURATION = new PayloadTypeRegistryImpl<>("serverboundConfiguration");
    public static final PayloadTypeRegistryImpl<FriendlyByteBuf> CLIENTBOUND_CONFIGURATION = new PayloadTypeRegistryImpl<>("clientboundConfiguration");
    public static final PayloadTypeRegistryImpl<RegistryFriendlyByteBuf> SERVERBOUND_PLAY = new PayloadTypeRegistryImpl<>("serverboundPlay");
    public static final PayloadTypeRegistryImpl<RegistryFriendlyByteBuf> CLIENTBOUND_PLAY = new PayloadTypeRegistryImpl<>("clientboundPlay");

    private final String name;
    private final Map<Identifier, CustomPacketPayload.TypeAndCodec<B, ? extends CustomPacketPayload>> types = new ConcurrentHashMap<>();

    private PayloadTypeRegistryImpl(String name) {
        this.name = name;
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public <T extends CustomPacketPayload> CustomPacketPayload.TypeAndCodec<? super B, T> register(CustomPacketPayload.Type<T> type,
                                                                                                  StreamCodec<? super B, T> codec) {
        CustomPacketPayload.TypeAndCodec tc = new CustomPacketPayload.TypeAndCodec(type, codec);
        if (types.putIfAbsent(type.id(), tc) != null) {
            throw new IllegalArgumentException("Packet type " + type + " is already registered in " + name + "!");
        }
        return tc;
    }

    /** The payload registered under {@code id}, or null. */
    public CustomPacketPayload.TypeAndCodec<B, ? extends CustomPacketPayload> get(Identifier id) {
        return types.get(id);
    }

    public CustomPacketPayload.TypeAndCodec<B, ? extends CustomPacketPayload> get(Identifier id, boolean ignoredLarge) {
        return get(id);
    }

    /** Which registry this is, for messages. */
    public String name() {
        return name;
    }
}
