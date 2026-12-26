package io.github.hronosin.miracle.embroidery;

import io.netty.handler.codec.DecoderException;
import io.netty.util.AsciiString;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fabric's handshake, as fabric-networking-api-v1 6.4 does it while a player configures, so a Fabric
 * client or server on the other end knows our channels before the game starts, and we know theirs.
 * The server says which configuration channels it hears ({@code minecraft:register}) and pings
 * ({@code 0xFAB71C}); a Fabric client answers with its own, a plain one only with the pong; either
 * way the server goes on configuring. If the client hears {@code c:version}, the server offers the
 * versions of this handshake it speaks ({@code [1]}) and the client answers with the highest both
 * speak; then, if it hears {@code c:register}, the server says which play channels it hears and the
 * client answers with its own. Those are what each side may send once the game starts, before either
 * says so again in {@code minecraft:register}. {@link Host} is our server's side of it, {@link Guest}
 * our client's; neither touches the game's listeners, which {@link Wire} hands them.
 */
public final class Basting {

    /** The handshake's versions this side speaks (Fabric's {@code SUPPORTED_COMMON_PACKET_VERSIONS}). */
    static final int[] VERSIONS = {1};
    /** The ping a Fabric server sends after its channels: any pong while it waits means "a client with nothing to say". */
    public static final int PING = 0xFAB71C;
    /** Fabric's bounds on a channel list (its {@code fabric.networking.maxChannels} and name length defaults). */
    static final int MAX_CHANNELS = 8192;
    static final int MAX_CHANNEL_NAME = 128;

    public static final String PLAY = "play";
    public static final String CONFIGURATION = "configuration";

    public static final Identifier REGISTER = Identifier.withDefaultNamespace("register");
    public static final Identifier UNREGISTER = Identifier.withDefaultNamespace("unregister");

    private Basting() {
    }

    // --- the payloads, as Fabric's write them ------------------------------------------------------

    /**
     * {@code minecraft:register} or {@code minecraft:unregister}: channel ids in ASCII, each after the
     * first after a zero byte; what doesn't read as an id is skipped, as Fabric's {@code RegistrationPayload}.
     */
    public record Register(boolean add, List<Identifier> channels) implements CustomPacketPayload {
        public static final Type<Register> REGISTER_TYPE = new Type<>(REGISTER);
        public static final Type<Register> UNREGISTER_TYPE = new Type<>(UNREGISTER);
        public static final StreamCodec<FriendlyByteBuf, Register> REGISTER_CODEC = codec(true);
        public static final StreamCodec<FriendlyByteBuf, Register> UNREGISTER_CODEC = codec(false);

        public Register(boolean add, Collection<Identifier> channels) {
            this(add, List.copyOf(channels));
        }

        @Override
        public Type<Register> type() {
            return add ? REGISTER_TYPE : UNREGISTER_TYPE;
        }

        private static StreamCodec<FriendlyByteBuf, Register> codec(boolean add) {
            return StreamCodec.of((buf, r) -> {
                boolean first = true;
                for (Identifier i : r.channels()) {
                    if (!first) {
                        buf.writeByte(0);
                    }
                    first = false;
                    buf.writeBytes(i.toString().getBytes(StandardCharsets.US_ASCII));
                }
            }, buf -> new Register(add, read(buf)));
        }

        private static List<Identifier> read(FriendlyByteBuf buf) {
            if (buf.readableBytes() > (long) MAX_CHANNELS * (MAX_CHANNEL_NAME + 1)) {
                throw new DecoderException("Channel registration payload is too large");
            }
            List<Identifier> out = new ArrayList<>();
            StringBuilder name = new StringBuilder();
            int seen = 0;
            while (buf.isReadable()) {
                byte b = buf.readByte();
                if (b != 0) {
                    if (name.length() >= MAX_CHANNEL_NAME) {
                        throw new DecoderException("Channel identifier is too long");
                    }
                    name.append(AsciiString.b2c(b));
                } else {
                    if (++seen > MAX_CHANNELS) {
                        throw new DecoderException("Too many channel identifiers");
                    }
                    add(out, name.toString());
                    name.setLength(0);
                }
            }
            if (!name.isEmpty()) {
                if (seen >= MAX_CHANNELS) {
                    throw new DecoderException("Too many channel identifiers");
                }
                add(out, name.toString());
            }
            return Collections.unmodifiableList(out);
        }

        private static void add(List<Identifier> out, String name) {
            if (name.isEmpty()) {
                return;
            }
            Identifier id = Identifier.tryParse(name);
            if (id != null) {
                out.add(id);
            }
        }
    }

    /** {@code c:version}: the versions of the handshake a side speaks, a VarInt array (at most 128). */
    public record Version(int[] versions) implements CustomPacketPayload {
        public static final Type<Version> TYPE = new Type<>(Identifier.parse("c:version"));
        public static final StreamCodec<FriendlyByteBuf, Version> CODEC =
                StreamCodec.of((buf, v) -> buf.writeVarIntArray(v.versions()), buf -> new Version(buf.readVarIntArray(128)));

        @Override
        public Type<Version> type() {
            return TYPE;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Version v && Arrays.equals(versions, v.versions);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(versions);
        }

        @Override
        public String toString() {
            return "Version" + Arrays.toString(versions);
        }
    }

    /** {@code c:register}: the handshake's version, the phase ({@code play} or {@code configuration}), the channels heard. */
    public record Channels(int version, String protocol, Set<Identifier> channels) implements CustomPacketPayload {
        public static final Type<Channels> TYPE = new Type<>(Identifier.parse("c:register"));
        private static final StreamCodec<io.netty.buffer.ByteBuf, Set<Identifier>> SET =
                Identifier.STREAM_CODEC.apply(ByteBufCodecs.collection(HashSet::new, MAX_CHANNELS));
        public static final StreamCodec<FriendlyByteBuf, Channels> CODEC = StreamCodec.of((buf, c) -> {
            buf.writeVarInt(c.version());
            buf.writeUtf(c.protocol());
            SET.encode(buf, c.channels());
        }, buf -> new Channels(buf.readVarInt(), buf.readUtf(), SET.decode(buf)));

        @Override
        public Type<Channels> type() {
            return TYPE;
        }
    }

    /** The codec for one of the handshake's ids, else null. */
    static StreamCodec<FriendlyByteBuf, ? extends CustomPacketPayload> codec(Identifier id) {
        if (REGISTER.equals(id)) {
            return Register.REGISTER_CODEC;
        }
        if (UNREGISTER.equals(id)) {
            return Register.UNREGISTER_CODEC;
        }
        if (Version.TYPE.id().equals(id)) {
            return Version.CODEC;
        }
        if (Channels.TYPE.id().equals(id)) {
            return Channels.CODEC;
        }
        return null;
    }

    /** The highest version both lists have, else -1 (Fabric's {@code getHighestCommonVersion}). */
    static int highestCommon(int[] a, int[] b) {
        int[] x = a.clone();
        int[] y = b.clone();
        Arrays.sort(x);
        Arrays.sort(y);
        int i = x.length - 1;
        int j = y.length - 1;
        while (i >= 0 && j >= 0) {
            if (x[i] == y[j]) {
                return x[i];
            }
            if (x[i] > y[j]) {
                i--;
            } else {
                j--;
            }
        }
        return -1;
    }

    /** Where a side's half of the handshake goes: the other side, and (a server's) its configuration. */
    public interface Link {
        void send(CustomPacketPayload payload);

        /** A server's ping (the client pongs it). */
        default void ping(int id) {
            throw new UnsupportedOperationException();
        }

        /** A server's configuration, again: it goes on now (the game's startConfiguration). */
        default void restart() {
            throw new UnsupportedOperationException();
        }
    }

    /** What both halves keep: the version agreed on, the channels the other side hears in each phase. */
    abstract static class Side {
        int version = -1;
        final Set<Identifier> configuration = ConcurrentHashMap.newKeySet();
        /** What the other side hears once the game starts: the play listener takes it from here. */
        final Set<Identifier> play = ConcurrentHashMap.newKeySet();

        public int negotiated() {
            if (version == -1) {
                throw new IllegalStateException("Not yet negotiated common packet version");
            }
            return version;
        }

        public boolean canSend(Identifier id) {
            return configuration.contains(id);
        }

        public Set<Identifier> playChannels() {
            return play;
        }

        void agreed(int v) {
            if (v != 1) {
                throw new UnsupportedOperationException("Unsupported common packet version " + v);
            }
            version = v;
        }

        void sameVersion(Channels c) {
            if (c.version() != negotiated()) {
                throw new IllegalStateException("Negotiated common packet version: %d but received packet with version: %d"
                        .formatted(negotiated(), c.version()));
            }
        }

        /** A {@code c:register} for this phase (Fabric's {@code onCommonRegisterPacket}). */
        void configurationChannels(Channels c) {
            sameVersion(c);
            if (!CONFIGURATION.equals(c.protocol())) {
                throw new IllegalStateException("Register packet received for protocol (%s) on handler for protocol(%s)"
                        .formatted(c.protocol(), CONFIGURATION));
            }
            configuration.addAll(c.channels());
        }

        void registered(Register r) {
            if (r.add()) {
                configuration.addAll(r.channels());
            } else {
                configuration.removeAll(r.channels());
            }
        }
    }

    /** Our server's half, for one configuring client. */
    public static final class Host extends Side {
        enum State { NOT_SENT, SENT, RECEIVED, NOT_RECEIVED }

        private State state = State.NOT_SENT;
        private boolean versionAnswered;
        private boolean channelsAnswered;

        /**
         * The game's {@code startConfiguration}, first thing: true to hold it back. The first time, the
         * channels this server hears go out, then the ping; the configuration goes on once the client
         * answers either (Fabric's {@code startConfiguration}, which throws if asked again meanwhile).
         */
        public synchronized boolean starting(Link link, Collection<Identifier> hears) {
            switch (state) {
                case NOT_SENT -> {
                    if (!hears.isEmpty()) {
                        link.send(new Register(true, sorted(hears)));
                    }
                    link.ping(PING);
                    state = State.SENT;
                    return true;
                }
                case SENT -> throw new IllegalStateException();
                default -> {
                    return false;
                }
            }
        }

        /** The handshake's tasks to put first, as the configuration goes on: {@code c:version}, then {@code c:register}, if the client hears them. */
        public synchronized List<String> tasks() {
            List<String> out = new ArrayList<>();
            if (canSend(Version.TYPE.id())) {
                out.add(Version.TYPE.id().toString());
                if (canSend(Channels.TYPE.id())) {
                    out.add(Channels.TYPE.id().toString());
                }
            }
            return out;
        }

        /** A task starts: the versions this server speaks, or the play channels it hears. */
        public synchronized void begin(String task, Link link, Collection<Identifier> playHears) {
            if (task.equals(Version.TYPE.id().toString())) {
                link.send(new Version(VERSIONS.clone()));
            } else {
                link.send(new Channels(negotiated(), PLAY, Set.copyOf(playHears)));
            }
        }

        /** Whether the client answered the task. */
        public synchronized boolean answered(String task) {
            return task.equals(Version.TYPE.id().toString()) ? versionAnswered : channelsAnswered;
        }

        /** A pong while waiting: a client with no channels to say; the configuration goes on. */
        public void ponged(Link link) {
            synchronized (this) {
                if (state != State.SENT) {
                    return;
                }
                state = State.NOT_RECEIVED;
            }
            link.restart();
        }

        /** A payload of the handshake from the client: true when it was one (handled here). */
        public boolean received(CustomPacketPayload payload, Link link) {
            boolean restart = false;
            synchronized (this) {
                switch (payload) {
                    case Register r -> {
                        registered(r);
                        if (r.add() && state == State.SENT) {
                            state = State.RECEIVED;
                            restart = true;
                        }
                    }
                    case Version v -> {
                        int common = highestCommon(v.versions(), VERSIONS);
                        if (common <= 0) {
                            throw new UnsupportedOperationException("server does not support any requested versions from client");
                        }
                        agreed(common);
                        versionAnswered = true;
                    }
                    case Channels c -> {
                        if (PLAY.equals(c.protocol())) {
                            sameVersion(c);
                            play.addAll(c.channels());
                        } else {
                            configurationChannels(c);
                        }
                        channelsAnswered = true;
                    }
                    default -> {
                        return false;
                    }
                }
            }
            if (restart) {
                link.restart();
            }
            return true;
        }
    }

    /** Our client's half, for the server it configures with. */
    public static final class Guest extends Side {
        private boolean sentRegister;

        /**
         * A payload of the handshake from the server: true when it was one. The first channels the
         * server says it hears are answered with ours; its versions with the highest both speak; its
         * play channels with ours ({@code playHears}), its configuration channels with ours ({@code hears}).
         */
        public synchronized boolean received(CustomPacketPayload payload, Link link, Collection<Identifier> hears,
                                             Collection<Identifier> playHears) {
            switch (payload) {
                case Register r -> {
                    registered(r);
                    if (r.add() && !sentRegister) {
                        if (!hears.isEmpty()) {
                            link.send(new Register(true, sorted(hears)));
                        }
                        sentRegister = true;
                    }
                }
                case Version v -> {
                    int common = highestCommon(v.versions(), VERSIONS);
                    if (common <= 0) {
                        throw new UnsupportedOperationException("Client does not support any requested versions from server");
                    }
                    link.send(new Version(new int[] {common}));
                    agreed(common);
                }
                case Channels c -> {
                    if (PLAY.equals(c.protocol())) {
                        sameVersion(c);
                        play.addAll(c.channels());
                        link.send(new Channels(negotiated(), PLAY, Set.copyOf(playHears)));
                    } else {
                        configurationChannels(c);
                        link.send(new Channels(negotiated(), CONFIGURATION, Set.copyOf(hears)));
                    }
                }
                default -> {
                    return false;
                }
            }
            return true;
        }
    }

    private static List<Identifier> sorted(Collection<Identifier> ids) {
        List<Identifier> out = new ArrayList<>(new LinkedHashSet<>(ids));
        out.sort((a, b) -> a.toString().compareTo(b.toString()));
        return out;
    }
}
