package io.github.hronosin.miracle.embroidery;

import io.netty.channel.ChannelFutureListener;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fabric's networking, on the game's own custom payloads: a registered payload travels as the
 * game's {@code custom_payload} packet with its id, so it's the same on the wire as under Fabric.
 * When a world starts, each side says which ids it listens to ({@code minecraft:register}, as
 * Fabric and Bukkit's servers do). Handlers run on the receiving side's main thread.
 */
public final class Wire {

    public static final Loom<RegistryFriendlyByteBuf> PLAY_TO_SERVER = new Loom<>("serverboundPlay");
    public static final Loom<RegistryFriendlyByteBuf> PLAY_TO_CLIENT = new Loom<>("clientboundPlay");
    public static final Loom<FriendlyByteBuf> CONFIG_TO_SERVER = new Loom<>("serverboundConfiguration");
    public static final Loom<FriendlyByteBuf> CONFIG_TO_CLIENT = new Loom<>("clientboundConfiguration");
    public static final Map<Identifier, Object> SERVER_HANDLERS = new ConcurrentHashMap<>();
    public static final Map<Identifier, Object> CLIENT_HANDLERS = new ConcurrentHashMap<>();

    private static final Identifier REGISTER = Identifier.withDefaultNamespace("register");
    private static final CustomPacketPayload.Type<Register> REGISTER_TYPE = new CustomPacketPayload.Type<>(REGISTER);
    private static final StreamCodec<FriendlyByteBuf, Register> REGISTER_CODEC = new StreamCodec<>() {
        @Override
        public Register decode(FriendlyByteBuf buf) {
            byte[] bytes = new byte[buf.readableBytes()];
            buf.readBytes(bytes);
            List<String> ids = new ArrayList<>();
            for (String s : new String(bytes, StandardCharsets.US_ASCII).split("\0")) {
                if (!s.isEmpty()) {
                    ids.add(s);
                }
            }
            return new Register(ids);
        }

        @Override
        public void encode(FriendlyByteBuf buf, Register r) {
            buf.writeBytes(String.join("\0", r.ids()).getBytes(StandardCharsets.US_ASCII));
        }
    };

    private Wire() {
    }

    /** The ids a side listens to, as Fabric's and Bukkit's {@code minecraft:register} says them. */
    record Register(List<String> ids) implements CustomPacketPayload {
        @Override
        public Type<? extends CustomPacketPayload> type() {
            return REGISTER_TYPE;
        }
    }

    /** One direction's and phase's payloads. */
    public static final class Loom<B extends FriendlyByteBuf> implements PayloadTypeRegistry<B> {
        private final String name;
        final Map<Identifier, CustomPacketPayload.TypeAndCodec<? super B, ?>> types = new ConcurrentHashMap<>();

        Loom(String name) {
            this.name = name;
        }

        @Override
        @SuppressWarnings({"unchecked", "rawtypes"})
        public <T extends CustomPacketPayload> CustomPacketPayload.TypeAndCodec<? super B, T> register(CustomPacketPayload.Type<T> type,
                                                                                                      StreamCodec<? super B, T> codec) {
            CustomPacketPayload.TypeAndCodec<? super B, T> tc = new CustomPacketPayload.TypeAndCodec(type, codec);
            if (types.putIfAbsent(type.id(), tc) != null) {
                throw new IllegalArgumentException("Packet type " + type + " is already registered in " + name + "!");
            }
            return tc;
        }
    }

    // --- registration -------------------------------------------------------------------------

    public static boolean receiver(Loom<?> loom, Map<Identifier, Object> handlers, CustomPacketPayload.Type<?> type, Object handler) {
        if (!loom.types.containsKey(type.id())) {
            throw new IllegalArgumentException("Cannot register handler as no payload type has been registered with name \""
                    + type.id() + "\" for " + loom.name);
        }
        return handlers.putIfAbsent(type.id(), handler) == null;
    }

    // --- the hooks' side ------------------------------------------------------------------------

    /** The codec for a payload id, ours or a mod's, else null (the game's own answer stands). */
    static Object codec(Object id) {
        if (REGISTER.equals(id)) {
            return REGISTER_CODEC;
        }
        for (Loom<?> l : List.of(PLAY_TO_CLIENT, PLAY_TO_SERVER, CONFIG_TO_CLIENT, CONFIG_TO_SERVER)) {
            var tc = l.types.get((Identifier) id);
            if (tc != null) {
                return tc.codec();
            }
        }
        return null;
    }

    /** A payload a player sent: true when it was a mod's (handled on the server thread) or ours. */
    @SuppressWarnings("unchecked")
    static boolean receivedOnServer(Object listener, Object packet) {
        ServerGamePacketListenerImpl l = (ServerGamePacketListenerImpl) listener;
        CustomPacketPayload payload = ((ServerboundCustomPayloadPacket) packet).payload();
        Identifier id = payload.type().id();
        if (id.equals(REGISTER)) {
            return true;
        }
        var handler = (ServerPlayNetworking.PlayPayloadHandler<CustomPacketPayload>) SERVER_HANDLERS.get(id);
        if (handler == null) {
            return false;
        }
        MinecraftServer server = l.player.level().getServer();
        ServerContext context = new ServerContext(server, l.player, sender(l));
        server.execute(() -> handler.receive(payload, context));
        return true;
    }

    record ServerContext(MinecraftServer server, ServerPlayer player, PacketSender responseSender)
            implements ServerPlayNetworking.Context {
    }

    /** A player is in the world: the mods hear it, and the client hears what the server listens to. */
    static void joined(Object player) {
        ServerPlayer p = (ServerPlayer) player;
        PacketSender sender = sender(p.connection);
        if (!SERVER_HANDLERS.isEmpty()) {
            sender.sendPacket(new Register(ids(SERVER_HANDLERS)));
        }
        ServerPlayConnectionEvents.JOIN.invoker().onPlayReady(p.connection, sender, p.level().getServer());
    }

    static void left(Object listener) {
        ServerGamePacketListenerImpl l = (ServerGamePacketListenerImpl) listener;
        ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(l, l.player.level().getServer());
    }

    private static List<String> ids(Map<Identifier, Object> handlers) {
        List<String> out = new ArrayList<>();
        handlers.keySet().forEach(i -> out.add(i.toString()));
        Collections.sort(out);
        return out;
    }

    /** Whoever is on the other end of a server or client connection. */
    public static PacketSender sender(Object listener) {
        if (listener instanceof ServerGamePacketListenerImpl l) {
            return new PacketSender() {
                @Override
                public Packet<?> createPacket(CustomPacketPayload payload) {
                    return new ClientboundCustomPayloadPacket(payload);
                }

                @Override
                public void sendPacket(Packet<?> packet, ChannelFutureListener callback) {
                    l.send(packet, callback);
                }

                @Override
                public void disconnect(Component reason) {
                    l.disconnect(reason);
                }
            };
        }
        return Client.sender(listener);
    }

    /** The client's half: loaded only on a client. */
    static final class Client {
        private static final Set<Object> GONE = Collections.newSetFromMap(new WeakHashMap<>());

        private Client() {
        }

        static PacketSender sender(Object listener) {
            ClientPacketListener l = (ClientPacketListener) listener;
            return new PacketSender() {
                @Override
                public Packet<?> createPacket(CustomPacketPayload payload) {
                    return new ServerboundCustomPayloadPacket(payload);
                }

                @Override
                public void sendPacket(Packet<?> packet, ChannelFutureListener callback) {
                    if (callback == null) {
                        l.send(packet);
                    } else {
                        l.getConnection().send(packet, callback);
                    }
                }

                @Override
                public void disconnect(Component reason) {
                    l.getConnection().disconnect(reason);
                }
            };
        }

        /** A payload the server sent: true when it was a mod's (handled on the client thread) or ours. */
        @SuppressWarnings("unchecked")
        static boolean received(Object listener, Object payloadObject) {
            CustomPacketPayload payload = (CustomPacketPayload) payloadObject;
            Identifier id = payload.type().id();
            if (id.equals(REGISTER)) {
                return true;
            }
            var handler = (ClientPlayNetworking.PlayPayloadHandler<CustomPacketPayload>) CLIENT_HANDLERS.get(id);
            if (handler == null) {
                return false;
            }
            Minecraft mc = Minecraft.getInstance();
            PacketSender sender = sender(listener);
            mc.execute(() -> {
                LocalPlayer player = mc.player;
                handler.receive(payload, new ClientContext(mc, player, sender));
            });
            return true;
        }

        record ClientContext(Minecraft client, LocalPlayer player, PacketSender responseSender)
                implements ClientPlayNetworking.Context {
        }

        static void joined(Object listener) {
            ClientPacketListener l = (ClientPacketListener) listener;
            PacketSender sender = sender(l);
            if (!CLIENT_HANDLERS.isEmpty()) {
                sender.sendPacket(new Register(ids(CLIENT_HANDLERS)));
            }
            ClientPlayConnectionEvents.JOIN.invoker().onPlayReady(l, sender, Minecraft.getInstance());
        }

        static void left(Object listener) {
            synchronized (GONE) {
                if (!GONE.add(listener)) {
                    return;
                }
            }
            ClientPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect((ClientPacketListener) listener, Minecraft.getInstance());
        }
    }
}
