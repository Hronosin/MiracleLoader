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
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ConfigurationTask;
import net.minecraft.server.network.ServerConfigurationPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Queue;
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

    /** What each connection's other side said it hears once the game starts (Fabric's handshake, {@link Basting}). */
    private static final Map<Connection, Set<Identifier>> PENDING = Collections.synchronizedMap(new WeakHashMap<>());
    /** The configuration channels this server hears and says so ({@code minecraft:register} while configuring). */
    public static final Set<Identifier> SERVER_CONFIG_HEARS = ConcurrentHashMap.newKeySet();
    /** The configuration channels this client hears. */
    public static final Set<Identifier> CLIENT_CONFIG_HEARS = ConcurrentHashMap.newKeySet();

    static {
        for (Set<Identifier> s : List.of(SERVER_CONFIG_HEARS, CLIENT_CONFIG_HEARS)) {
            s.add(Basting.Version.TYPE.id());
            s.add(Basting.Channels.TYPE.id());
        }
    }

    private Wire() {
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
        Object handshake = Basting.codec((Identifier) id);
        if (handshake != null) {
            return handshake;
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
        if (payload instanceof Basting.Register r) {
            heard(PLAYER_HEARS.computeIfAbsent(l, k -> ConcurrentHashMap.newKeySet()), r);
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
        Set<Identifier> pending = PENDING.remove(connection(listener));
        if (pending != null) {
            heard(PLAYER_HEARS.computeIfAbsent(listener, k -> ConcurrentHashMap.newKeySet()), new Basting.Register(true, pending));
        }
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
        Set<Identifier> hears = new java.util.HashSet<>(SERVER_HANDLERS.keySet());
        hears.addAll(SERVER_HERE.getOrDefault(p.connection, Map.of()).keySet());
        if (!hears.isEmpty()) {
            sender.sendPacket(new Basting.Register(true, sorted(hears)));
        }
    }

    static void left(Object listener) {
        ServerGamePacketListenerImpl l = (ServerGamePacketListenerImpl) listener;
        ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(l, l.player.level().getServer());
        SERVER_HERE.remove(l);
        PLAYER_HEARS.remove(l);
    }

    /** What a {@code minecraft:register} adds to what a side hears, or a {@code minecraft:unregister} takes away. */
    static void heard(Set<Identifier> hears, Basting.Register r) {
        if (r.add()) {
            hears.addAll(r.channels());
        } else {
            r.channels().forEach(hears::remove);
        }
    }

    private static List<Identifier> sorted(Collection<Identifier> ids) {
        List<Identifier> out = new ArrayList<>(ids);
        out.sort(Comparator.comparing(Identifier::toString));
        return out;
    }

    private static void announcing() {
        Stitches.ANNOUNCING.forEach(Runnable::run);
    }

    // --- Fabric's handshake while configuring (Basting), on the game's listeners -----------------

    /** The game's fields the handshake reads, found the first time they're needed (the game's classes loaded by then). */
    private static final class Fields {
        static final Field SERVER_CONNECTION = field(net.minecraft.server.network.ServerCommonPacketListenerImpl.class, "connection");
        static final Field TASKS = field(ServerConfigurationPacketListenerImpl.class, "configurationTasks");
    }

    private static final Map<Object, Basting.Host> HOSTS = Collections.synchronizedMap(new WeakHashMap<>());

    static Field field(Class<?> owner, String name) {
        try {
            Field f = owner.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Miracle Embroidery: the game's " + owner.getSimpleName() + " has no " + name, e);
        }
    }

    static Object get(Field f, Object o) {
        try {
            return f.get(o);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A server listener's connection (configuring or playing). */
    static Connection connection(Object serverListener) {
        return (Connection) get(Fields.SERVER_CONNECTION, serverListener);
    }

    /** A configuring client's half of the handshake, kept for its connection, its play channels waiting there. */
    private static Basting.Host host(Object listener) {
        return HOSTS.computeIfAbsent(listener, l -> {
            Basting.Host h = new Basting.Host();
            PENDING.put(connection(l), h.playChannels());
            return h;
        });
    }

    private static Basting.Link link(ServerConfigurationPacketListenerImpl l) {
        return new Basting.Link() {
            @Override
            public void send(CustomPacketPayload payload) {
                l.send(new ClientboundCustomPayloadPacket(payload));
            }

            @Override
            public void ping(int id) {
                l.send(new ClientboundPingPacket(id));
            }

            @Override
            public void restart() {
                l.startConfiguration();
            }
        };
    }

    /**
     * ServerConfigurationPacketListenerImpl.startConfiguration, first thing: true to hold it back
     * until the client answers the channels this server hears; else the handshake's tasks go first.
     */
    static boolean configurationStarting(Object listener) {
        ServerConfigurationPacketListenerImpl l = (ServerConfigurationPacketListenerImpl) listener;
        Basting.Host h = host(l);
        announcing();
        if (h.starting(link(l), SERVER_CONFIG_HEARS)) {
            return true;
        }
        @SuppressWarnings("unchecked")
        Queue<ConfigurationTask> tasks = (Queue<ConfigurationTask>) get(Fields.TASKS, l);
        for (String t : h.tasks()) {
            tasks.add(new Edge(l, h, new ConfigurationTask.Type(t)));
        }
        return false;
    }

    /** One of the handshake's tasks: it says its part, and is done once the client answers. */
    record Edge(ServerConfigurationPacketListenerImpl listener, Basting.Host host, ConfigurationTask.Type type) implements ConfigurationTask {
        @Override
        public void start(java.util.function.Consumer<Packet<?>> send) {
            host.begin(type.id(), link(listener), SERVER_HANDLERS.keySet());
        }

        @Override
        public boolean tick() {
            return host.answered(type.id());
        }
    }

    /** ServerCommonPacketListenerImpl.handlePong: while a configuring client is waited on, a pong is its answer. */
    static void ponged(Object listener) {
        if (listener instanceof ServerConfigurationPacketListenerImpl l) {
            Basting.Host h = HOSTS.get(l);
            if (h != null) {
                h.ponged(link(l));
            }
        }
    }

    /** ServerCommonPacketListenerImpl.handleCustomPayload, while configuring: true when it was the handshake's. */
    static boolean configuring(Object listener, Object packet) {
        if (!(listener instanceof ServerConfigurationPacketListenerImpl l)) {
            return false;
        }
        CustomPacketPayload payload = ((ServerboundCustomPayloadPacket) packet).payload();
        return Basting.codec(payload.type().id()) != null && host(l).received(payload, link(l));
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
            if (payload instanceof Basting.Register r) {
                heard(SERVER_HEARS, r);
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
            SERVER_HEARS.clear();               // what this server said while configuring, and nothing older
            Set<Identifier> pending = PENDING.remove(((ClientPacketListener) listener).getConnection());
            if (pending != null) {
                SERVER_HEARS.addAll(pending);
            }
            ClientPlayConnectionEvents.INIT.invoker().onPlayInit((ClientPacketListener) listener, Minecraft.getInstance());
        }

        /** ClientPacketListener.handleLogin, at its return: JOIN, then the channels this side hears (Fabric's order). */
        static void joined(Object listener) {
            ClientPacketListener l = (ClientPacketListener) listener;
            PacketSender sender = sender(l);
            ClientPlayConnectionEvents.JOIN.invoker().onPlayReady(l, sender, Minecraft.getInstance());
            Set<Identifier> hears = new java.util.HashSet<>(CLIENT_HANDLERS.keySet());
            hears.addAll(CLIENT_HERE.keySet());
            if (!hears.isEmpty()) {
                sender.sendPacket(new Basting.Register(true, sorted(hears)));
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

        // --- Fabric's handshake while configuring, the client's half ----------------------------

        private static final Map<Object, Basting.Guest> GUESTS = Collections.synchronizedMap(new WeakHashMap<>());
        private static Field connectionField;

        private static Connection connection(Object listener) {
            if (connectionField == null) {
                connectionField = field(net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl.class, "connection");
            }
            return (Connection) get(connectionField, listener);
        }

        private static Basting.Guest guest(Object listener) {
            return GUESTS.computeIfAbsent(listener, l -> {
                Basting.Guest g = new Basting.Guest();
                PENDING.put(connection(l), g.playChannels());
                return g;
            });
        }

        /** ClientConfigurationPacketListenerImpl.handleCustomPayload, first thing: true when it was the handshake's. */
        static boolean configuring(Object listener, Object payloadObject) {
            CustomPacketPayload payload = (CustomPacketPayload) payloadObject;
            if (Basting.codec(payload.type().id()) == null) {
                return false;
            }
            var l = (net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl) listener;
            announcing();
            Set<Identifier> playHears = new java.util.HashSet<>(CLIENT_HANDLERS.keySet());
            return guest(l).received(payload, p -> l.send(new ServerboundCustomPayloadPacket(p)), CLIENT_CONFIG_HEARS, playHears);
        }

        /** Whether the server this client configures with said it hears {@code id} (Fabric's ClientConfigurationNetworking.canSend). */
        static boolean canSend(Object listener, Identifier id) {
            return guest(listener).canSend(id);
        }
    }
}
