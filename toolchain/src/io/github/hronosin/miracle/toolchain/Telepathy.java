package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.Log;
import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Telepathy: messages between client and server. Known as {@link Networking} to the
 * non-psychic.
 *
 * <pre>{@code
 * static final Telepathy.Channel PRAYER = Telepathy.channel("hallelujah:prayer");
 *
 * public void onLaunch() {
 *     PRAYER.onServer((player, scroll) -> player.heal(scroll.readInt()));   // server side
 *     PRAYER.onClient(scroll -> ...);                                       // client side
 * }
 * // client:  PRAYER.toServer(new Scroll().writeInt(4));
 * // server:  PRAYER.toPlayer(player, new Scroll().writeString("heard"));
 * }</pre>
 *
 * <p><b>How it travels.</b> Messages aren't sent one by one. Each side collects what it has to
 * say during a tick and sends it all at the end of the tick, as one batch in one packet (split
 * only if it's too big for one). A message too big for one packet travels in pieces and is put
 * back together on the other side (since 1.50.0): up to {@value #MAX_UP_MESSAGE} bytes from a
 * client, {@value #MAX_DOWN_MESSAGE} from the server.
 *
 * <p><b>Players who left.</b> A message to a player who isn't on the server any more (left, or
 * dropped while joining) is quietly not sent; to nobody ({@code null}, what a lookup of a player
 * who left gives) it's not sent either, and the log says so once per channel. Channel names never cross the wire: a message carries a 32-bit
 * hash of its channel's name, and each side looks the hash up among the channels it knows. What
 * crosses is data only. Nothing received is ever run as code: a message can only reach a handler
 * the receiving side registered itself.
 *
 * <p><b>The Inquisition.</b> An honest client sends at most a few batches a tick, numbered one
 * after another. The server watches for batches out of that rhythm (replayed, reordered, skipped,
 * a flood in one tick), for channels it doesn't know, and for garbage, and treats them as heresy:
 * logged, and dropped or kicked as {@code config/miracle-toolchain.toml} says. It's a tripwire for
 * crude packet injectors, not an anti-cheat; the real defense is still a server that checks what
 * it's told (don't let the client say how much to heal).
 *
 * <p>Both sides need the mod (and the library). A vanilla client or server ignores these packets.
 */
public class Telepathy {

    static final String KEY = "telepathy";

    /** Room for our own framing within the game's per-packet limits (32 KiB up, 1 MiB down). */
    static final int MAX_UP = 32_000;
    static final int MAX_DOWN = 1_000_000;

    /**
     * The biggest message, in pieces over as many packets as it takes (since 1.50.0; before, one
     * packet's worth). The server holds at most one client message being put together per player,
     * and never more than this of it.
     */
    public static final int MAX_UP_MESSAGE = 1 << 20;
    /** The biggest message the server sends, in pieces (since 1.50.0). */
    public static final int MAX_DOWN_MESSAGE = 64 << 20;

    /** The oldest library that puts pieces back together: a side older than that gets one packet's worth, as before. */
    static final String PIECES_SINCE = "1.50.0";

    /** Batches a client sends per tick at most, and at once: the rest waits for the next tick. */
    static final int UP_BATCHES_PER_TICK = 2;

    private static final Map<Integer, Channel> CHANNELS = new ConcurrentHashMap<>();
    /** The same channels by name: asking for one again (each send, in some mods) is a lookup, not a check. */
    private static final Map<String, Channel> NAMED = new ConcurrentHashMap<>();

    /** What the server does with heresy: "log", "drop" or "kick". */
    static volatile String action = "drop";
    static volatile int batchesPerTick = 4;

    protected Telepathy() {
    }

    /**
     * The channel with this name ({@code namespace:path}, your mod id as the namespace). Same
     * name, same channel, on both sides. Can be kept in a static field.
     */
    public static Channel channel(String name) {
        Channel known = NAMED.get(name);
        if (known != null) {
            return known;
        }
        if (!name.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
            throw new IllegalArgumentException("'" + name + "' isn't a channel name: namespace:path, lowercase");
        }
        if (name.equals(Litany.PIECE_NAME)) {
            throw new IllegalArgumentException("'" + name + "' is the library's own (big messages travel on it in pieces)");
        }
        int hash = hash(name);
        Channel c = CHANNELS.computeIfAbsent(hash, h -> new Channel(name, h));
        if (!c.name.equals(name)) {
            throw new IllegalStateException("Channels '" + c.name + "' and '" + name + "' hash to the same number."
                    + " A one-in-four-billion miracle; rename one of them.");
        }
        NAMED.putIfAbsent(name, c);
        return c;
    }

    /** FNV-1a, 32 bits: small, stable, and the same on every JVM. */
    static int hash(String s) {
        int h = 0x811C9DC5;
        for (byte b : s.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
            h ^= b & 0xFF;
            h *= 0x01000193;
        }
        return h;
    }

    /** One named line between the sides. */
    public static final class Channel {
        final String name;
        final int hash;
        final List<BiConsumer<ServerPlayer, Scroll>> server = new CopyOnWriteArrayList<>();
        final List<Consumer<Scroll>> client = new CopyOnWriteArrayList<>();

        private Channel(String name, int hash) {
            this.name = name;
            this.hash = hash;
        }

        public String name() {
            return name;
        }

        /** Server side: what to do when a client sends a scroll on this channel. On the server thread. */
        public Channel onServer(BiConsumer<ServerPlayer, Scroll> handler) {
            Faithful.check("Telepathy.Channel.onServer", KEY);
            server.add(handler);
            return this;
        }

        /** Client side: what to do when the server sends a scroll on this channel. On the client thread. */
        public Channel onClient(Consumer<Scroll> handler) {
            Faithful.check("Telepathy.Channel.onClient", KEY);
            client.add(handler);
            return this;
        }

        /**
         * Client side: sends a scroll to the server, with this tick's batch. False if there's no
         * server to send to (the title screen, or a dedicated server calling it), or the server has
         * no MiracleToolChain (vanilla, the big networks: nothing is sent there).
         */
        public boolean toServer(Scroll scroll) {
            return Wire.toServer(this, scroll);
        }

        /**
         * Server side: sends a scroll to one player, with this tick's batch. To a player who has left
         * (or {@code null}, as a lookup of one gives), nothing is sent and nothing goes wrong.
         */
        public void toPlayer(ServerPlayer player, Scroll scroll) {
            Wire.toPlayer(player, this, scroll);
        }

        /** Server side: sends a scroll to every player on the server. */
        public void toEveryone(MinecraftServer server, Scroll scroll) {
            for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                Wire.toPlayer(p, this, scroll);
            }
        }

        @Override
        public String toString() {
            return name;
        }
    }

    // --- installation (startup, in the library's name) ------------------------------------------

    static void install(Rgct rgct, boolean client) {
        // Our packets, in both directions: the game asks for a codec by id, we answer for ours.
        rgct.target("net.minecraft.network.protocol.common.custom.CustomPacketPayload$1")
                .method("findCodec", "(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/network/codec/StreamCodec;")
                .interceptHead(ctx -> {
                    if (Wire.isOurs(ctx.arg(0))) {
                        ctx.cancel(Wire.codec());
                    }
                });
        rgct.target("net.minecraft.server.network.ServerGamePacketListenerImpl")
                .method("handleCustomPayload", "(Lnet/minecraft/network/protocol/common/ServerboundCustomPayloadPacket;)V")
                .interceptHead(ctx -> Wire.receivedOnServer(ctx.self(), ctx.arg(0)));
        rgct.target("net.minecraft.server.MinecraftServer")
                .method("tickServer", "(Ljava/util/function/BooleanSupplier;)V")
                .atReturn(self -> Wire.flushServer(self));
        rgct.target("net.minecraft.server.players.PlayerList")
                .method("remove", "(Lnet/minecraft/server/level/ServerPlayer;)V")
                .interceptHead(ctx -> Wire.left(ctx.arg(0)));
        rgct.target("net.minecraft.server.MinecraftServer")
                .method("stopServer", "()V")
                .atHead(self -> Wire.stopped());
        if (client) {
            rgct.target("net.minecraft.client.multiplayer.ClientPacketListener")
                    .method("handleCustomPayload", "(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V")
                    .interceptHead(ctx -> {
                        if (Wire.receivedOnClient(ctx.arg(0))) {
                            ctx.cancel();
                        }
                    });
            rgct.target("net.minecraft.client.Minecraft")
                    .method("tick", "()V")
                    .atReturn(self -> Wire.flushClient(self));
        }
    }

    /**
     * Everything that touches game classes, apart from Telepathy itself so that loading Telepathy
     * at startup loads none of them.
     */
    private static final class Wire {

        private static final Identifier ID = Identifier.fromNamespaceAndPath("miracle", "telepathy");
        private static final CustomPacketPayload.Type<Epistle> TYPE = new CustomPacketPayload.Type<>(ID);
        private static final StreamCodec<FriendlyByteBuf, Epistle> CODEC = new StreamCodec<>() {
            @Override
            public Epistle decode(FriendlyByteBuf buf) {
                int n = buf.readableBytes();
                if (n > MAX_DOWN + 1024) {
                    throw new IllegalArgumentException("Telepathy batch of " + n + " bytes: more than any honest side sends");
                }
                byte[] data = new byte[n];
                buf.readBytes(data);
                return new Epistle(data);
            }

            @Override
            public void encode(FriendlyByteBuf buf, Epistle e) {
                buf.writeBytes(e.data());
            }
        };

        /** The payload: one batch, as bytes. */
        record Epistle(byte[] data) implements CustomPacketPayload {
            @Override
            public Type<? extends CustomPacketPayload> type() {
                return TYPE;
            }
        }

        private static final Postbox<ServerPlayer> DOWN = new Postbox<>(MAX_DOWN);
        private static final Map<ServerPlayer, Inquisition> SEEN = new WeakHashMap<>();

        /** The client's outbox: messages, then batches made of them that wait for their turn. */
        private static final List<byte[]> UP = new ArrayList<>();
        private static final java.util.ArrayDeque<byte[]> UP_HELD = new java.util.ArrayDeque<>();
        private static long upSeq;
        private static Object upConnection;
        private static final Litany.Pace UP_PACE = new Litany.Pace(UP_BATCHES_PER_TICK);
        /** The client's half-received big message, and the connection it came on. */
        private static Litany.Mosaic downMosaic;
        private static Object downConnection;

        /** What was already logged once ({@link #once}). */
        private static final java.util.Set<String> SAID = ConcurrentHashMap.newKeySet();

        private Wire() {
        }

        static boolean isOurs(Object id) {
            return ID.equals(id);
        }

        static Object codec() {
            return CODEC;
        }

        /** Logs a problem the first time it turns up, not every tick it does. */
        static void once(String key, String message) {
            if (SAID.size() < 1000 && SAID.add(key)) {
                Log.warn(message + " (said once)");
            }
        }

        // --- sending --------------------------------------------------------------------------

        static byte[] frame(Channel c, Scroll s) {
            return Litany.frame(c.hash, s.bytes());
        }

        static void toPlayer(ServerPlayer player, Channel c, Scroll s) {
            byte[] m = frame(c, s);
            if (m.length > MAX_DOWN_MESSAGE) {
                throw new IllegalArgumentException("A " + m.length + "-byte scroll on " + c + " is too big to send ("
                        + (MAX_DOWN_MESSAGE >> 20) + " MiB at most)");
            }
            if (player == null) {
                once("null " + c, "MiracleToolChain: a scroll on " + c + " was sent to no player (null: one who left,"
                        + " most likely); nothing was sent. Where from: " + caller());
                return;
            }
            if (m.length > MAX_DOWN - 16 && older(Communion.modsOf(player).orElse(null))) {
                throw new IllegalArgumentException("A " + m.length + "-byte scroll on " + c + " is too big for "
                        + player.getName().getString() + "'s game: its MiracleToolChain is older than " + PIECES_SINCE
                        + " and takes 1 MB in one message at most");
            }
            if (m.length <= MAX_DOWN - 16) {
                DOWN.post(player, m);
            } else {
                DOWN.post(player, Litany.pieces(m, MAX_DOWN));
            }
        }

        /** True if a side's library is known and older than {@link #PIECES_SINCE}. */
        private static boolean older(Map<String, String> mods) {
            String v = mods == null ? null : mods.get(MiracleToolChain.ID);
            return v != null && Communion.compareVersions(v, PIECES_SINCE) < 0;
        }

        /** The first frame outside the library: whose call it was. */
        private static String caller() {
            return StackWalker.getInstance().walk(f -> f
                    .filter(x -> !x.getClassName().startsWith(Telepathy.class.getName()))
                    .findFirst().map(Object::toString).orElse("?"));
        }

        static boolean toServer(Channel c, Scroll s) {
            if (!Mods.game().client()) {
                return false;
            }
            byte[] m = frame(c, s);
            if (m.length > MAX_UP_MESSAGE) {
                throw new IllegalArgumentException("A " + m.length + "-byte scroll on " + c
                        + " is too big for the way up (the server takes " + (MAX_UP_MESSAGE >> 20) + " MiB at most)");
            }
            if (m.length > MAX_UP - 16 && older(Communion.serverMods().orElse(null))) {
                throw new IllegalArgumentException("A " + m.length + "-byte scroll on " + c
                        + " is too big for the way up: the server's MiracleToolChain is older than " + PIECES_SINCE
                        + " and takes 32 KB in one message at most");
            }
            if (Communion.faithless) {
                return false;   // a server without this library: it would only be noise there
            }
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            if (connection == null) {
                return false;   // nobody to tell: nothing waits for the next server
            }
            synchronized (UP) {
                if (connection != upConnection) {
                    restartUp(connection);
                }
                if (m.length <= MAX_UP - 16) {
                    UP.add(m);
                } else {
                    UP.addAll(Litany.pieces(m, MAX_UP));
                }
            }
            return true;
        }

        /** A new connection: what was said to the old one stays with it, and the count starts over. */
        private static void restartUp(Object connection) {
            upConnection = connection;
            UP.clear();
            UP_HELD.clear();
            upSeq = 0;
            UP_PACE.reset();
        }

        static void flushServer(Object self) {
            try {
                DOWN.drain(Wire::present,
                        (p, batch) -> p.connection.send(new ClientboundCustomPayloadPacket(new Epistle(batch))),
                        (p, ex) -> once("send " + ex.getClass().getName(), "MiracleToolChain: couldn't send "
                                + p.getName().getString() + " their Telepathy batch, dropped it: " + ex));
            } catch (RuntimeException ex) {
                // Never the server's tick for our messages.
                once("flush " + ex.getClass().getName(), "MiracleToolChain: Telepathy's end of tick failed: " + ex
                        + " at " + (ex.getStackTrace().length > 0 ? ex.getStackTrace()[0] : "?"));
            }
        }

        /** A player still on the server, in the game, connected: someone to send to. */
        private static boolean present(ServerPlayer p) {
            ServerGamePacketListenerImpl c = p.connection;
            return c != null && c.isAcceptingMessages();
        }

        static void left(Object player) {
            ServerPlayer p = (ServerPlayer) player;
            DOWN.forget(p);
            synchronized (SEEN) {
                SEEN.remove(p);
            }
        }

        static void stopped() {
            DOWN.clear();
            synchronized (SEEN) {
                SEEN.clear();
            }
        }

        static void flushClient(Object self) {
            ClientPacketListener connection = ((Minecraft) self).getConnection();
            List<byte[]> sends = new ArrayList<>(UP_BATCHES_PER_TICK);
            synchronized (UP) {
                if (connection != upConnection) {
                    restartUp(connection);
                }
                if (connection == null || Communion.faithless) {
                    // nobody to send to, or a server without this library (vanilla, the big networks):
                    // nothing of ours goes up there
                    UP.clear();
                    UP_HELD.clear();
                    return;
                }
                // At most a few batches a tick, by the clock: a client catching up after a hitch runs
                // many ticks at once, and its messages then go together instead of as a flood.
                int allowed = UP_PACE.allowed(System.nanoTime());
                while (sends.size() < allowed) {
                    if (UP_HELD.isEmpty()) {
                        if (UP.isEmpty()) {
                            break;
                        }
                        long[] seq = {upSeq};
                        UP_HELD.addAll(Litany.batches(UP, seq, MAX_UP));
                        upSeq = seq[0];
                        UP.clear();
                    }
                    sends.add(UP_HELD.poll());
                }
                UP_PACE.spend(sends.size());
            }
            for (byte[] batch : sends) {
                connection.send(new ServerboundCustomPayloadPacket(new Epistle(batch)));
            }
        }

        // --- receiving ------------------------------------------------------------------------

        static void receivedOnServer(Object self, Object packet) {
            if (!(((ServerboundCustomPayloadPacket) packet).payload() instanceof Epistle e)) {
                return;
            }
            ServerPlayer player = ((ServerGamePacketListenerImpl) self).player;
            MinecraftServer server = player.level().getServer();
            if (server.isSameThread()) {
                // 26.4 hands the packet to the server's thread itself (ensureRunningOnSameThread) and
                // the method runs again there: the network thread's call already queued it
                return;
            }
            if (e.data().length > MAX_UP + 1024) {
                // Judged here, on the network's thread: a megabyte (what the codec lets through, as a
                // server may send that much) mustn't wait in the server's queue to be found too big.
                server.execute(() -> heresy(player, "sent a batch of " + e.data().length + " bytes, above the client's limit"));
                return;
            }
            server.execute(() -> judge(server, player, e.data()));
        }

        /** Server thread: the Inquisition looks at the batch, then the handlers get it. */
        private static void judge(MinecraftServer server, ServerPlayer player, byte[] data) {
            if (!present(player)) {
                return; // left while this waited in the queue
            }
            Inquisition inquisition;
            synchronized (SEEN) {
                inquisition = SEEN.computeIfAbsent(player, p -> new Inquisition());
            }
            Litany.Batch b;
            try {
                if (data.length > MAX_UP + 1024) {
                    throw new IllegalStateException(data.length + " bytes, above the client's limit");
                }
                b = Litany.parse(data);
            } catch (RuntimeException ex) {
                heresy(player, "sent a malformed batch (" + ex.getMessage() + ")");
                return; // even "log" can't process what can't be read
            }
            boolean heretic = false;
            for (String sin : inquisition.examine(b.seq(), System.nanoTime() / 50_000_000L, batchesPerTick)) {
                heretic |= heresy(player, sin);
            }
            if (heretic) {
                return;
            }
            for (var piece : b.messages()) {
                var m = piece;
                if (piece.hash() == Litany.PIECE) {
                    byte[] whole;
                    try {
                        whole = inquisition.mosaic.add(piece.body());
                        if (whole == null) {
                            continue;
                        }
                        m = Litany.parseOne(whole);
                    } catch (RuntimeException ex) {
                        if (heresy(player, "sent a broken piece of a big message (" + ex.getMessage() + ")")) {
                            return;
                        }
                        continue;
                    }
                }
                Channel c = CHANNELS.get(m.hash());
                if (c == null) {
                    if (heresy(player, "spoke on a channel this server doesn't know (#" + Integer.toHexString(m.hash()) + ")")) {
                        return;
                    }
                    continue;
                }
                if (c.server.isEmpty()) {
                    Log.warn("MiracleToolChain: a message on " + c + " from " + player.getName().getString()
                            + ", but nothing listens on the server side");
                }
                for (BiConsumer<ServerPlayer, Scroll> h : c.server) {
                    try {
                        h.accept(player, Scroll.read(m.body()));
                    } catch (RuntimeException ex) {
                        // One broken handler mustn't take the connection, or the other mods' messages, with it.
                        Log.error("MiracleToolChain: a server handler on " + c + " failed on a message from "
                                + player.getName().getString() + ": " + ex);
                    }
                }
            }
        }

        /** Logs heresy and applies the configured penance. True if the batch must be dropped. */
        private static boolean heresy(ServerPlayer player, String what) {
            String who = player.getName().getString();
            Log.warn("Inquisition: " + who + " " + what + ". Penance: " + action + ".");
            switch (action) {
                case "log" -> {
                    return false;
                }
                case "kick" -> {
                    player.connection.disconnect(Component.literal("The Inquisition has questions about your packets."));
                    return true;
                }
                default -> {
                    return true;
                }
            }
        }

        static boolean receivedOnClient(Object payload) {
            if (!(payload instanceof Epistle e)) {
                return false;
            }
            Litany.Batch b;
            try {
                b = Litany.parse(e.data());
            } catch (RuntimeException ex) {
                Log.warn("MiracleToolChain: the server sent a malformed Telepathy batch: " + ex.getMessage());
                return true;
            }
            Object connection = Minecraft.getInstance().getConnection();
            if (connection != downConnection || downMosaic == null) {
                downConnection = connection;
                downMosaic = new Litany.Mosaic(MAX_DOWN_MESSAGE);
            }
            for (var piece : b.messages()) {
                var m = piece;
                if (piece.hash() == Litany.PIECE) {
                    try {
                        byte[] whole = downMosaic.add(piece.body());
                        if (whole == null) {
                            continue;
                        }
                        m = Litany.parseOne(whole);
                    } catch (RuntimeException ex) {
                        Log.warn("MiracleToolChain: the server sent a broken piece of a big Telepathy message: " + ex.getMessage());
                        continue;
                    }
                }
                Channel c = CHANNELS.get(m.hash());
                if (c == null) {
                    continue; // a channel of a mod this client doesn't have
                }
                for (Consumer<Scroll> h : c.client) {
                    try {
                        h.accept(Scroll.read(m.body()));
                    } catch (RuntimeException ex) {
                        Log.error("MiracleToolChain: a client handler on " + c + " failed: " + ex);
                    }
                }
            }
            return true;
        }
    }
}
