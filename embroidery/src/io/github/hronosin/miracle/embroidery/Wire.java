package io.github.hronosin.miracle.embroidery;

import io.netty.channel.ChannelFutureListener;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.impl.networking.PayloadTypeRegistryImpl;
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

    public static final PayloadTypeRegistryImpl<RegistryFriendlyByteBuf> PLAY_TO_SERVER = PayloadTypeRegistryImpl.SERVERBOUND_PLAY;
    public static final PayloadTypeRegistryImpl<RegistryFriendlyByteBuf> PLAY_TO_CLIENT = PayloadTypeRegistryImpl.CLIENTBOUND_PLAY;
    public static final PayloadTypeRegistryImpl<FriendlyByteBuf> CONFIG_TO_SERVER = PayloadTypeRegistryImpl.SERVERBOUND_CONFIGURATION;
    public static final PayloadTypeRegistryImpl<FriendlyByteBuf> CONFIG_TO_CLIENT = PayloadTypeRegistryImpl.CLIENTBOUND_CONFIGURATION;
    public static final Map<Identifier, Object> SERVER_HANDLERS = new ConcurrentHashMap<>();
    public static final Map<Identifier, Object> CLIENT_HANDLERS = new ConcurrentHashMap<>();
    /** This connection's own handlers ({@code registerReceiver}): the client's, gone with the connection. */
    public static final Map<Identifier, Object> CLIENT_HERE = new ConcurrentHashMap<>();
    /** Each player's own handlers, and what each side listens to (its {@code minecraft:register}). */
    private static final Map<Object, Map<Identifier, Object>> SERVER_HERE = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Set<Identifier>> PLAYER_HEARS = Collections.synchronizedMap(new WeakHashMap<>());
    public static final Set<Identifier> SERVER_HEARS = ConcurrentHashMap.newKeySet();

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

    // --- registration -------------------------------------------------------------------------

    public static boolean receiver(PayloadTypeRegistryImpl<?> loom, Map<Identifier, Object> handlers, CustomPacketPayload.Type<?> type, Object handler) {
        if (loom.get(type.id()) == null) {
            throw new IllegalArgumentException("Cannot register handler as no payload type has been registered with name \""
                    + type.id() + "\" for " + loom.name());
        }
        return handlers.putIfAbsent(type.id(), handler) == null;
    }

    /** A player's own handlers ({@code ServerPlayNetworking.registerReceiver}). */
    public static Map<Identifier, Object> serverHere(Object listener) {
        return SERVER_HERE.computeIfAbsent(listener, k -> new ConcurrentHashMap<>());
    }

    /** What a player's client listens to, as it said. */
    public static Set<Identifier> playerHears(Object listener) {
        return PLAYER_HEARS.getOrDefault(listener, Set.of());
    }

    // --- the hooks' side ------------------------------------------------------------------------

    /** The codec for a payload id, ours or a mod's, else null (the game's own answer stands). */
    static Object codec(Object id) {
        if (REGISTER.equals(id)) {
            return REGISTER_CODEC;
        }
        for (PayloadTypeRegistryImpl<?> l : List.of(PLAY_TO_CLIENT, PLAY_TO_SERVER, CONFIG_TO_CLIENT, CONFIG_TO_SERVER)) {
            var tc = l.get((Identifier) id);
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
            PLAYER_HEARS.put(l, heard((Register) payload));
            return true;
        }
        Object own = SERVER_HERE.getOrDefault(l, Map.of()).get(id);
        var handler = (ServerPlayNetworking.PlayPayloadHandler<CustomPacketPayload>) (own != null ? own : SERVER_HANDLERS.get(id));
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

    /** ServerGamePacketListenerImpl's constructor, at its return: the play connection is made (Fabric's INIT there). */
    static void init(Object listener, Object server) {
        ServerPlayConnectionEvents.INIT.invoker().onPlayInit((ServerGamePacketListenerImpl) listener, (net.minecraft.server.MinecraftServer) server);
    }

    /**
     * PlayerList.placeNewPlayer, before it makes the abilities packet (Fabric's JOIN there): the
     * login packet sent, the player not yet in the list nor the level, so what a listener sets of
     * the player still goes out with the rest. Then the channels this side hears.
     */
    static void joined(Object player) {
        ServerPlayer p = (ServerPlayer) player;
        PacketSender sender = sender(p.connection);
        ServerPlayConnectionEvents.JOIN.invoker().onPlayReady(p.connection, sender, p.level().getServer());
        if (!SERVER_HANDLERS.isEmpty()) {
            sender.sendPacket(new Register(ids(SERVER_HANDLERS)));
        }
    }

    static void left(Object listener) {
        ServerGamePacketListenerImpl l = (ServerGamePacketListenerImpl) listener;
        ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(l, l.player.level().getServer());
        SERVER_HERE.remove(l);
        PLAYER_HEARS.remove(l);
    }

    /** The ids a {@code minecraft:register} names, those that read as ids. */
    private static Set<Identifier> heard(Register r) {
        Set<Identifier> out = ConcurrentHashMap.newKeySet();
        for (String s : r.ids()) {
            Identifier i = Identifier.tryParse(s);
            if (i != null) {
                out.add(i);
            }
        }
        return out;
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
                SERVER_HEARS.addAll(heard((Register) payload));
                return true;
            }
            Object own = CLIENT_HERE.get(id);
            var handler = (ClientPlayNetworking.PlayPayloadHandler<CustomPacketPayload>) (own != null ? own : CLIENT_HANDLERS.get(id));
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

        /** ClientPacketListener's constructor, at its return (Fabric's INIT there). */
        static void init(Object listener) {
            ClientPlayConnectionEvents.INIT.invoker().onPlayInit((ClientPacketListener) listener, Minecraft.getInstance());
        }

        /** ClientPacketListener.handleLogin, at its return: JOIN, then the channels this side hears (Fabric's order). */
        static void joined(Object listener) {
            ClientPacketListener l = (ClientPacketListener) listener;
            PacketSender sender = sender(l);
            ClientPlayConnectionEvents.JOIN.invoker().onPlayReady(l, sender, Minecraft.getInstance());
            if (!CLIENT_HANDLERS.isEmpty()) {
                sender.sendPacket(new Register(ids(CLIENT_HANDLERS)));
            }
        }

        static void left(Object listener) {
            synchronized (GONE) {
                if (!GONE.add(listener)) {
                    return;
                }
            }
            ClientPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect((ClientPacketListener) listener, Minecraft.getInstance());
            CLIENT_HERE.clear();
            SERVER_HEARS.clear();
        }
    }
}
