package io.github.hronosin.miracle.embroidery;

import io.netty.channel.ChannelFutureListener;
import net.fabricmc.fabric.api.client.networking.v1.ClientLoginConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientLoginNetworking;
import net.fabricmc.fabric.api.networking.v1.FriendlyByteBufs;
import net.fabricmc.fabric.api.networking.v1.LoginPacketSender;
import net.fabricmc.fabric.api.networking.v1.ServerLoginConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerLoginNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.login.ClientboundCustomQueryPacket;
import net.minecraft.network.protocol.login.ServerboundCustomQueryAnswerPacket;
import net.minecraft.network.protocol.login.custom.CustomQueryAnswerPayload;
import net.minecraft.network.protocol.login.custom.CustomQueryPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Fabric's networking while a player logs in, before it's let in (since Embroidery 0.21): the
 * server rings with the game's own login queries ({@code custom_query}), a channel and bytes, and
 * the client answers each, or says it doesn't know it. The same on the wire as under Fabric, so
 * either side may be a real Fabric.
 */
public final class Doorbell {

    /** Handlers by channel, everyone's: a login going on hears of a new one too, and of one gone. */
    public static final class Panel<H> {
        private final Map<Identifier, H> handlers = new HashMap<>();
        private final Set<Bell<H>> ringing = Collections.newSetFromMap(new WeakHashMap<>());

        public synchronized boolean register(Identifier channel, H handler) {
            Objects.requireNonNull(channel, "Channel name cannot be null");
            Objects.requireNonNull(handler, "Channel handler cannot be null");
            if (handlers.putIfAbsent(channel, handler) != null) {
                return false;
            }
            ringing.forEach(b -> b.handlers.putIfAbsent(channel, handler));
            return true;
        }

        public synchronized H unregister(Identifier channel) {
            H was = handlers.remove(Objects.requireNonNull(channel, "Channel name cannot be null"));
            if (was != null) {
                ringing.forEach(b -> b.handlers.remove(channel));
            }
            return was;
        }

        public synchronized Set<Identifier> channels() {
            return new HashSet<>(handlers.keySet());
        }

        private synchronized void open(Bell<H> bell) {
            ringing.add(bell);
            handlers.forEach(bell.handlers::putIfAbsent);
        }

        private synchronized void close(Bell<H> bell) {
            ringing.remove(bell);
        }
    }

    /** One login's handlers. */
    public abstract static class Bell<H> {
        final Map<Identifier, H> handlers = new ConcurrentHashMap<>();
        private final Panel<H> panel;
        private final AtomicBoolean gone = new AtomicBoolean();

        Bell(Panel<H> panel) {
            this.panel = panel;
        }

        public boolean register(Identifier channel, H handler) {
            return handlers.putIfAbsent(Objects.requireNonNull(channel, "Channel name cannot be null"),
                    Objects.requireNonNull(handler, "Packet handler cannot be null")) == null;
        }

        public H unregister(Identifier channel) {
            return handlers.remove(Objects.requireNonNull(channel, "Channel name cannot be null"));
        }

        void open() {
            panel.open(this);
            started();
        }

        /** The login is over, one way or the other: what's registered for everyone isn't its business now. */
        void close() {
            panel.close(this);
        }

        /** The connection is gone while still logging in: said once. */
        void left() {
            if (gone.compareAndSet(false, true)) {
                try {
                    lost();
                } finally {
                    close();
                }
            }
        }

        abstract void started();

        abstract void lost();
    }

    public static final Panel<ServerLoginNetworking.LoginQueryResponseHandler> SERVER = new Panel<>();
    public static final Panel<ClientLoginNetworking.LoginQueryRequestHandler> CLIENT = new Panel<>();

    /** Each login's bell, by the game's listener for it, either side's. */
    private static final Map<Object, Bell<?>> BELLS = Collections.synchronizedMap(new WeakHashMap<>());

    private Doorbell() {
    }

    // --- the bytes --------------------------------------------------------------------------------

    /** A question's bytes, whatever the channel (the game itself throws them away). */
    public record Question(Identifier id, FriendlyByteBuf data) implements CustomQueryPayload {
        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeBytes(data, data.readerIndex(), data.readableBytes());
        }
    }

    /** An answer's. */
    public record Answer(FriendlyByteBuf data) implements CustomQueryAnswerPayload {
        @Override
        public void write(FriendlyByteBuf buf) {
            buf.writeBytes(data, data.readerIndex(), data.readableBytes());
        }
    }

    /** What the game allows of either ({@code MAX_PAYLOAD_SIZE}). */
    private static final int MAX = 1048576;

    private static FriendlyByteBuf rest(FriendlyByteBuf buf) {
        if (buf.readableBytes() > MAX) {
            throw new IllegalArgumentException("Payload may not be larger than " + MAX + " bytes");
        }
        FriendlyByteBuf out = FriendlyByteBufs.create();
        out.writeBytes(buf);
        return out;
    }

    /** ClientboundCustomQueryPacket.readPayload. */
    static Object question(Object id, Object buf) {
        return new Question((Identifier) id, rest((FriendlyByteBuf) buf));
    }

    /** ServerboundCustomQueryAnswerPacket.readPayload: null, not understood. */
    static Object answer(Object buf) {
        FriendlyByteBuf b = (FriendlyByteBuf) buf;
        return b.readBoolean() ? new Answer(rest(b)) : null;
    }

    // --- the server's side ---------------------------------------------------------------------------

    /** A client logging in: what it was asked, and what's waited for before it's let in. */
    public static final class Host extends Bell<ServerLoginNetworking.LoginQueryResponseHandler> implements LoginPacketSender {
        private final ServerLoginPacketListenerImpl listener;
        private final MinecraftServer server;
        private final Connection connection;
        private final AtomicInteger ids = new AtomicInteger();
        private final Map<Integer, Identifier> asked = new ConcurrentHashMap<>();
        private final Collection<Future<?>> waits = new ConcurrentLinkedQueue<>();
        private boolean begun;

        Host(ServerLoginPacketListenerImpl listener, MinecraftServer server, Connection connection) {
            super(SERVER);
            this.listener = listener;
            this.server = server;
            this.connection = connection;
        }

        public MinecraftServer server() {
            return server;
        }

        @Override
        void started() {
            ServerLoginConnectionEvents.INIT.invoker().onLoginInit(listener, server);
        }

        @Override
        void lost() {
            ServerLoginConnectionEvents.DISCONNECT.invoker().onLoginDisconnect(listener, server);
        }

        /** Each tick once the client is known: whether it may be let in, everything asked answered and nothing waited for. */
        boolean ready() {
            if (!begun) {
                ServerLoginConnectionEvents.QUERY_START.invoker().onLoginStart(listener, server, this, waits::add);
                begun = true;
            }
            Throwable failed = null;
            for (var it = waits.iterator(); it.hasNext(); ) {
                Future<?> f = it.next();
                if (!f.isDone()) {
                    continue;
                }
                it.remove();
                Throwable t = null;
                try {
                    f.get();
                } catch (ExecutionException e) {
                    t = e.getCause() != null ? e.getCause() : e;
                } catch (InterruptedException | java.util.concurrent.CancellationException e) {
                    t = e;
                }
                if (failed == null) {
                    failed = t;
                } else if (t != null && t != failed) {
                    failed.addSuppressed(t);
                }
            }
            if (failed != null) {
                System.err.println("[Embroidery] Login synchronization failed");
                failed.printStackTrace();
                listener.disconnect(Component.literal("Login synchronization failed"));
                return false;
            }
            return asked.isEmpty() && waits.isEmpty();
        }

        /** An answer: true when it was to a question of a channel something hears. */
        boolean answered(ServerboundCustomQueryAnswerPacket packet) {
            FriendlyByteBuf data = packet.payload() instanceof Answer a ? a.data() : null;
            Identifier channel = asked.remove(packet.transactionId());
            if (channel == null) {
                System.err.println("[Embroidery] A login answer #" + packet.transactionId() + " to nothing that was asked, from "
                        + listener.getUserName());
                return false;
            }
            var handler = handlers.get(channel);
            if (handler == null) {
                return false;
            }
            handler.receive(server, listener, data != null, data != null ? FriendlyByteBufs.slice(data) : FriendlyByteBufs.empty(),
                    waits::add, this);
            return true;
        }

        @Override
        public Packet<?> createPacket(CustomPacketPayload payload) {
            throw new UnsupportedOperationException("Cannot send CustomPayload during login");
        }

        @Override
        public Packet<?> createPacket(Identifier channelName, FriendlyByteBuf buf) {
            return new ClientboundCustomQueryPacket(ids.getAndIncrement(), new Question(channelName, buf));
        }

        @Override
        public void sendPacket(Packet<?> packet, ChannelFutureListener callback) {
            connection.send(Objects.requireNonNull(packet, "Packet cannot be null"), callback);
        }

        @Override
        public void disconnect(Component reason) {
            connection.disconnect(Objects.requireNonNull(reason, "Disconnect reason cannot be null"));
        }
    }

    public static Host host(ServerLoginPacketListenerImpl listener) {
        return (Host) BELLS.get(listener);
    }

    /** ServerLoginPacketListenerImpl's constructor, at its return. */
    static void login(Object listener, Object server, Object connection) {
        Host h = new Host((ServerLoginPacketListenerImpl) listener, (MinecraftServer) server, (Connection) connection);
        BELLS.put(listener, h);         // first: a listener of INIT may register for this login
        h.open();
    }

    /** ServerLoginPacketListenerImpl.tick, where it lets the client in: whether it may. */
    static boolean ready(Object listener) {
        Host h = host((ServerLoginPacketListenerImpl) listener);
        return h == null || h.ready();
    }

    /** ServerLoginPacketListenerImpl.handleCustomQueryPacket: true when it was a mod's (the game disconnects for any answer). */
    static boolean answered(Object listener, Object packet) {
        Host h = host((ServerLoginPacketListenerImpl) listener);
        return h != null && h.answered((ServerboundCustomQueryAnswerPacket) packet);
    }

    /** Connection.sendPacket: a question on its way is one to wait for, whoever sends it. */
    static void sent(Object connection, Object packet) {
        if (packet instanceof ClientboundCustomQueryPacket q && BELLS.get(((Connection) connection).getPacketListener()) instanceof Host h) {
            h.asked.put(q.transactionId(), q.payload().id());
        }
    }

    // --- either side -----------------------------------------------------------------------------------

    /** Connection.validateListener: another listener takes over (the client was let in), the login's bell is done. */
    static void over(Object connection) {
        Object l = ((Connection) connection).getPacketListener();
        Bell<?> b = l == null ? null : BELLS.get(l);
        if (b != null) {
            b.close();
        }
    }

    /** Connection.channelInactive, and where handleDisconnection tells the listener: gone while logging in. */
    static void left(Object connection) {
        Object l = ((Connection) connection).getPacketListener();
        Bell<?> b = l == null ? null : BELLS.get(l);
        if (b != null) {
            b.left();
        }
    }

    // --- the client's side: loaded only on a client -----------------------------------------------------

    /** This client logging in somewhere. */
    public static final class Client extends Bell<ClientLoginNetworking.LoginQueryRequestHandler> {
        /** The connection whose question is being answered on this thread. */
        private static final ThreadLocal<Connection> ANSWERING = new ThreadLocal<>();

        private final ClientHandshakePacketListenerImpl listener;
        private final Connection connection;
        private boolean begun;

        private Client(ClientHandshakePacketListenerImpl listener, Connection connection) {
            super(CLIENT);
            this.listener = listener;
            this.connection = connection;
        }

        /** ClientHandshakePacketListenerImpl's constructor, at its return. */
        static void login(Object listener, Object connection) {
            Client c = new Client((ClientHandshakePacketListenerImpl) listener, (Connection) connection);
            BELLS.put(listener, c);
            c.open();
        }

        @Override
        void started() {
            ClientLoginConnectionEvents.INIT.invoker().onLoginStart(listener, Minecraft.getInstance());
        }

        @Override
        void lost() {
            ClientLoginConnectionEvents.DISCONNECT.invoker().onLoginDisconnect(listener, Minecraft.getInstance());
        }

        /** ClientHandshakePacketListenerImpl.handleCustomQuery: true when a mod answers (else the game says it didn't understand). */
        static boolean asked(Object listener, Object packet) {
            ClientboundCustomQueryPacket q = (ClientboundCustomQueryPacket) packet;
            return BELLS.get(listener) instanceof Client c && q.payload() instanceof Question question && c.asked(q.transactionId(), question);
        }

        private boolean asked(int id, Question question) {
            Connection was = ANSWERING.get();
            ANSWERING.set(connection);
            try {
                if (!begun) {
                    begun = true;
                    ClientLoginConnectionEvents.QUERY_START.invoker().onLoginQueryStart(listener, Minecraft.getInstance());
                }
                var handler = handlers.get(question.id());
                if (handler == null) {
                    return false;
                }
                List<ChannelFutureListener> sent = new ArrayList<>();
                CompletableFuture<FriendlyByteBuf> answer = handler.receive(Minecraft.getInstance(), listener,
                        FriendlyByteBufs.slice(question.data()), sent::add);
                answer.thenAccept(buf -> connection.send(new ServerboundCustomQueryAnswerPacket(id, buf == null ? null : new Answer(buf)),
                        done -> {
                            for (ChannelFutureListener l : sent) {
                                l.operationComplete(done);
                            }
                        }));
                return true;
            } finally {
                if (was == null) {
                    ANSWERING.remove();
                } else {
                    ANSWERING.set(was);
                }
            }
        }

        /** The login going on now: into the world being opened, the one whose question this thread answers, or the one on screen. */
        public static Client now(String what) {
            Connection c = (Connection) Wire.get(Fields.PENDING, Minecraft.getInstance());
            if (c == null) {
                c = ANSWERING.get();
            }
            if (c == null && Minecraft.getInstance().gui.screen() instanceof ConnectScreen s) {
                c = (Connection) Wire.get(Fields.CONNECTING, s);
            }
            if (c != null && c.getPacketListener() instanceof ClientHandshakePacketListenerImpl l && BELLS.get(l) instanceof Client bell) {
                return bell;
            }
            throw new IllegalStateException("Cannot " + what + " receiver while client is not logging in!");
        }

        private static final class Fields {
            static final Field PENDING = Wire.field(Minecraft.class, "pendingConnection");
            static final Field CONNECTING = Wire.field(ConnectScreen.class, "connection");
        }
    }
}
