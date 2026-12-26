package io.github.hronosin.miracle.embroidery;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import io.github.hronosin.miracle.toolchain.Phylactery;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.attachment.v1.GlobalAttachments;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fabric API's data attachments (fabric-data-attachment-api-v1) on MiracleToolChain's
 * attachments: each {@link AttachmentType} is a Phylactery stand-in by the type's id, so one
 * machinery holds both kinds of values on the game's objects, copies them to the new holders the
 * game makes of old ones and shows them to the clients that see them (the type's
 * {@link AttachmentSyncPredicate} picking who). What's Fabric's own is here: the events, and
 * saving in Fabric's codecs under Fabric's key ({@code fabric:attachments} in an entity's, a
 * block entity's and a chunk's data; a level's and the server's in {@code data/fabric/attachments.dat}),
 * so a world goes between Fabric and MiracleLoader as it is.
 */
public final class Pockets {

    static final Logger LOGGER = LoggerFactory.getLogger("fabric-data-attachment-api-v1");
    static final String KEY = AttachmentTarget.NBT_ATTACHMENT_KEY;
    static final Identifier SAVED_ID = Identifier.fromNamespaceAndPath("fabric", "attachments");
    /** Fabric's AttachmentSync.DEFAULT_MAX_DATA_SIZE: a payload's most, less its header and the packet's id. */
    static final int DEFAULT_MAX_DATA_SIZE = 1048576 - 265 - (1 + "fabric:attachment_sync_v1".length() * 3 + 10);
    static final int MAX_IDENTIFIER_SIZE = 256;

    private static final Map<Identifier, Type<?>> REGISTRY = new HashMap<>();
    private static final Map<Phylactery.Attachment<?>, Type<?>> BY_WORN = new IdentityHashMap<>();
    /** Each target's events, per type; by identity, weakly. */
    private static final Weakly<Map<Type<?>, Event<AttachmentTarget.OnAttachedSet<?>>>> EVENTS = new Weakly<>();
    /** The world's attachments: a server's, a client connection's. */
    private static final Weakly<Globals> GLOBALS = new Weakly<>();
    /** While a {@code /data} command loads data into a target: what it loads isn't read as Fabric reads saves. */
    static final ScopedValue<Void> APPLYING_DATA_CHANGE = ScopedValue.newInstance();

    private static final Codec<AttachmentType<?>> TYPE_CODEC = Identifier.CODEC.comapFlatMap(id -> {
        AttachmentType<?> type = byId(id);
        if (type == null) {
            return DataResult.error(() -> "Found unknown attachment type " + id);
        }
        if (type.persistenceCodec() == null) {
            return DataResult.error(() -> "Found non-permanent attachment type " + id);
        }
        return DataResult.success(type);
    }, AttachmentType::identifier);

    static final Codec<IdentityHashMap<AttachmentType<?>, Object>> CODEC = Codec.<AttachmentType<?>, Object>dispatchedMap(TYPE_CODEC,
                    AttachmentType::persistenceCodec)
            .promotePartial(error -> LOGGER.warn("Skipping invalid attachments: {}", error))
            .xmap(IdentityHashMap::new, Function.identity());

    private Pockets() {
    }

    // --- types ---------------------------------------------------------------------------------------

    /** Fabric's AttachmentTypeImpl, and the Phylactery attachment that holds its values. */
    public record Type<A>(Identifier identifier, Supplier<A> initializer, Codec<A> persistenceCodec,
            StreamCodec<? super RegistryFriendlyByteBuf, A> streamCodec, AttachmentSyncPredicate syncPredicate,
            boolean copyOnDeath, int maxSyncSize, Phylactery.Attachment<A> worn) implements AttachmentType<A> {

        @Override
        public boolean isSynced() {
            return syncPredicate != null;
        }
    }

    /** Fabric's AttachmentRegistryImpl.BuilderImpl. */
    public static final class Builder<A> implements AttachmentRegistry.Builder<A> {
        private Supplier<A> initializer;
        private Codec<A> persistenceCodec;
        private StreamCodec<? super RegistryFriendlyByteBuf, A> streamCodec;
        private AttachmentSyncPredicate syncPredicate;
        private boolean copyOnDeath;
        private int maxSyncSize = DEFAULT_MAX_DATA_SIZE;

        @Override
        public AttachmentRegistry.Builder<A> persistent(Codec<A> codec) {
            persistenceCodec = Objects.requireNonNull(codec, "codec cannot be null");
            return this;
        }

        @Override
        public AttachmentRegistry.Builder<A> copyOnDeath() {
            copyOnDeath = true;
            return this;
        }

        @Override
        public AttachmentRegistry.Builder<A> initializer(Supplier<A> initializer) {
            this.initializer = Objects.requireNonNull(initializer, "initializer cannot be null");
            return this;
        }

        @Override
        public AttachmentRegistry.Builder<A> syncWith(StreamCodec<? super RegistryFriendlyByteBuf, A> streamCodec,
                AttachmentSyncPredicate syncPredicate) {
            Objects.requireNonNull(streamCodec, "stream codec cannot be null");
            Objects.requireNonNull(syncPredicate, "sync predicate cannot be null");
            this.streamCodec = streamCodec;
            this.syncPredicate = syncPredicate;
            return this;
        }

        @Override
        public AttachmentRegistry.Builder<A> syncWith(StreamCodec<? super RegistryFriendlyByteBuf, A> streamCodec,
                AttachmentSyncPredicate syncPredicate, int maxSyncSize) {
            if (maxSyncSize < 0) {
                throw new IllegalArgumentException("maxSyncSize must be positive!");
            }
            syncWith(streamCodec, syncPredicate);
            this.maxSyncSize = maxSyncSize;
            return this;
        }

        @Override
        public AttachmentType<A> buildAndRegister(Identifier id) {
            Objects.requireNonNull(id, "identifier cannot be null");
            if (syncPredicate != null && id.toString().length() > MAX_IDENTIFIER_SIZE) {
                throw new IllegalArgumentException("Identifier length is too long for a synced attachment type (was %d, maximum is %d)"
                        .formatted(id.toString().length(), MAX_IDENTIFIER_SIZE));
            }
            int max = Math.max(maxSyncSize, DEFAULT_MAX_DATA_SIZE);
            return register(id, initializer, persistenceCodec, streamCodec, syncPredicate, copyOnDeath, max);
        }
    }

    @SuppressWarnings("unchecked")
    private static <A> Type<A> register(Identifier id, Supplier<A> initializer, Codec<A> codec,
            StreamCodec<? super RegistryFriendlyByteBuf, A> streamCodec, AttachmentSyncPredicate predicate, boolean copyOnDeath, int max) {
        java.util.concurrent.atomic.AtomicReference<Type<A>> self = new java.util.concurrent.atomic.AtomicReference<>();
        Phylactery.Attachment<A> worn = Phylactery.standIn(id.toString(), v -> show(self.get(), v), b -> read(self.get(), b))
                .copied(copyOnDeath ? Phylactery.Copy.ALWAYS : Phylactery.Copy.UNLESS_DIED)
                .whenArrived((holder, old, now) -> fire(eventKey(target(holder)), self.get(), old, now));
        if (predicate != null) {
            worn.syncedTo((holder, player) -> predicate.test(target(holder), (ServerPlayer) player));
        }
        Type<A> type = new Type<>(id, initializer, codec, streamCodec, predicate, copyOnDeath, max, worn);
        self.set(type);
        synchronized (REGISTRY) {
            Type<?> old = REGISTRY.put(id, type);
            if (old != null) {
                LOGGER.warn("Encountered duplicate type registration for id {}", id);
                BY_WORN.remove(old.worn());
            }
            BY_WORN.put(worn, type);
        }
        return type;
    }

    /** Fabric's AttachmentRegistryImpl.get. */
    public static AttachmentType<?> byId(Identifier id) {
        synchronized (REGISTRY) {
            return REGISTRY.get(id);
        }
    }

    private static Type<?> of(Phylactery.Attachment<?> worn) {
        synchronized (REGISTRY) {
            return BY_WORN.get(worn);
        }
    }

    // --- shown to clients: Fabric's stream codecs, as bytes on MiracleToolChain's wire ---------------

    private static volatile MinecraftServer server;

    private static <A> byte[] show(Type<A> type, A value) {
        MinecraftServer s = server;
        if (s == null) {
            throw new IllegalStateException("no server to show " + type.identifier() + " from");
        }
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), s.registryAccess());
        type.streamCodec().encode(buf, value);
        byte[] out = new byte[buf.readableBytes()];
        buf.readBytes(out);
        return out;
    }

    private static <A> A read(Type<A> type, byte[] bytes) {
        if (bytes.length > type.maxSyncSize()) {
            throw new IllegalArgumentException("Data for attachment '%s' was too big (%d bytes, over maximum %d)"
                    .formatted(type.identifier(), bytes.length, type.maxSyncSize()));
        }
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(bytes), Client.registries());
        return type.streamCodec().decode(buf);
    }

    /** The client's side, apart so that a server never loads it. */
    static final class Client {
        static RegistryAccess registries() {
            var connection = net.minecraft.client.Minecraft.getInstance().getConnection();
            if (connection == null) {
                throw new IllegalStateException("no connection to read attachments from");
            }
            return connection.registryAccess();
        }

        static Object connection() {
            return net.minecraft.client.Minecraft.getInstance().getConnection();
        }

        private static Object respawnedFrom;

        static void respawning() {
            respawnedFrom = net.minecraft.client.Minecraft.getInstance().player;
        }

        static void respawned(Object packet) {
            Object from = respawnedFrom;
            Object to = net.minecraft.client.Minecraft.getInstance().player;
            respawnedFrom = null;
            if (from != null && to != null && from != to) {
                boolean died = !((net.minecraft.network.protocol.game.ClientboundRespawnPacket) packet).shouldKeep((byte) 1);
                transfer((AttachmentTarget) from, (AttachmentTarget) to, died);
            }
        }
    }

    // --- targets -------------------------------------------------------------------------------------

    /** What holds a target's values in MiracleToolChain: the target itself, or the world's for its globals. */
    static Object holder(Object target) {
        return target instanceof Globals g ? g.holder : target;
    }

    /** A target's events: an imposter's are its chunk's, as Fabric's ImposterProtoChunk mixin has them. */
    static Object eventKey(Object target) {
        return target instanceof ImposterProtoChunk i ? i.getWrapped() : target;
    }

    /** The target a MiracleToolChain holder is to Fabric's API. */
    static AttachmentTarget target(Object holder) {
        if (holder instanceof MinecraftServer || holder != null && holder.getClass().getName().equals(CLIENT_CONNECTION)) {
            return globals(holder);
        }
        return (AttachmentTarget) holder;
    }

    private static final String CLIENT_CONNECTION = "net.minecraft.client.multiplayer.ClientPacketListener";

    static Globals globals(Object holder) {
        synchronized (GLOBALS) {
            Globals g = GLOBALS.get(holder);
            if (g == null) {
                g = new Globals(holder);
                GLOBALS.put(holder, g);
            }
            return g;
        }
    }

    /** {@code GlobalAttachmentsProvider.globalAttachments()}: the server's, a level's server's, a client level's connection's. */
    public static GlobalAttachments globalOf(Object provider) {
        if (provider instanceof MinecraftServer s) {
            return globals(s);
        }
        if (provider instanceof ServerLevel l) {
            return globals(l.getServer());
        }
        if (provider instanceof Level l && l.isClientSide()) {
            return globals(Client.connection());
        }
        throw new UnsupportedOperationException("Implemented via mixin!");
    }

    /** Fabric's GlobalAttachmentsImpl: the world's attachments, a server's or (on a client) its connection's. */
    static final class Globals implements GlobalAttachments {
        final Object holder;

        Globals(Object holder) {
            this.holder = holder;
        }

        @Override
        public String toString() {
            return "GlobalAttachments[" + (holder instanceof MinecraftServer ? "server" : "client") + "]";
        }
    }

    // --- AttachmentTarget's methods --------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    public static <A> A get(AttachmentTarget target, AttachmentType<A> type) {
        return ((Type<A>) type).worn().get(holder(target));
    }

    public static boolean has(AttachmentTarget target, AttachmentType<?> type) {
        return ((Type<?>) type).worn().has(holder(target));
    }

    /** Fabric's setAttached: the value swapped, the target's listeners told, and if it changed, the target marked to be saved. */
    @SuppressWarnings("unchecked")
    public static <A> A set(AttachmentTarget target, AttachmentType<A> type, A value) {
        Type<A> t = (Type<A>) type;
        A old = t.worn().exchange(holder(target), value);
        fire(eventKey(target), t, old, value);
        if (!Objects.equals(old, value)) {
            markChanged(target, t);
        }
        return old;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static <A> Event<AttachmentTarget.OnAttachedSet<A>> onSet(AttachmentTarget target, AttachmentType<A> type) {
        Object key = eventKey(target);
        synchronized (EVENTS) {
            Map<Type<?>, Event<AttachmentTarget.OnAttachedSet<?>>> events = EVENTS.get(key);
            if (events == null) {
                events = new IdentityHashMap<>();
                EVENTS.put(key, events);
            }
            return (Event) events.computeIfAbsent((Type<?>) type, t -> EventFactory.createArrayBacked(
                    AttachmentTarget.OnAttachedSet.class, listeners -> (o, n) -> {
                        for (AttachmentTarget.OnAttachedSet<Object> l : (AttachmentTarget.OnAttachedSet<Object>[]) listeners) {
                            l.onAttachedSet(o, n);
                        }
                    }));
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void fire(Object key, Type<?> type, Object old, Object now) {
        Event<AttachmentTarget.OnAttachedSet<?>> event;
        synchronized (EVENTS) {
            Map<Type<?>, Event<AttachmentTarget.OnAttachedSet<?>>> events = EVENTS.get(key);
            event = events == null ? null : events.get(type);
        }
        if (event != null) {
            ((AttachmentTarget.OnAttachedSet) event.invoker()).onAttachedSet(old, now);
        }
    }

    /** Fabric's fabric_markChanged: a block entity's and a chunk's data is to be saved again. */
    private static void markChanged(AttachmentTarget target, Type<?> type) {
        if (target instanceof BlockEntity b) {
            b.setChanged();
        } else if (target instanceof ChunkAccess c) {
            c.markUnsaved();
            if (type.isPersistent() && c.getPersistedStatus().equals(ChunkStatus.EMPTY)) {
                LOGGER.warn("Attaching persistent attachment {} to chunk {} with chunk status EMPTY. Attachment might be discarded.",
                        type.identifier(), c.getPos());
            }
        }
    }

    // --- saved as Fabric saves them ------------------------------------------------------------------

    /** The target's values of persistent types, by type. */
    static IdentityHashMap<AttachmentType<?>, Object> persistent(Object target) {
        IdentityHashMap<AttachmentType<?>, Object> out = new IdentityHashMap<>();
        Object holder = holder(target);
        for (Phylactery.Attachment<?> a : Phylactery.worn(holder)) {
            Type<?> t = of(a);
            if (t != null && t.persistenceCodec() != null) {
                Object v = a.get(holder);
                if (v != null) {
                    out.put(t, v);
                }
            }
        }
        return out;
    }

    /** Fabric's fabric_writeAttachmentsToNbt. */
    static void write(Object target, Object out) {
        IdentityHashMap<AttachmentType<?>, Object> values = persistent(target);
        if (!values.isEmpty()) {
            ((ValueOutput) out).store(KEY, CODEC, values);
        }
    }

    /** Fabric's fabric_readAttachmentsFromNbt: what was saved takes the place of all the target had. */
    static void read(Object target, Object in) {
        if (APPLYING_DATA_CHANGE.isBound()) {
            return;
        }
        IdentityHashMap<AttachmentType<?>, Object> values = ((ValueInput) in).read(KEY, CODEC).filter(m -> !m.isEmpty()).orElse(null);
        if (values == null) {
            return;
        }
        Object holder = holder(target);
        for (Phylactery.Attachment<?> a : Phylactery.worn(holder)) {
            Type<?> t = of(a);
            if (t != null && !values.containsKey(t)) {
                a.exchange(holder, null);
            }
        }
        values.forEach((t, v) -> put((Type<?>) t, holder, v));
    }

    @SuppressWarnings("unchecked")
    private static <A> void put(Type<A> type, Object holder, Object value) {
        type.worn().exchange(holder, (A) value);
    }

    /** Fabric's DataAccessorHandler: a {@code /data} command's change, applied as sets (told, shown), not as a load. */
    static void applyDataChange(Object target, Object in, Runnable load) {
        ScopedValue.where(APPLYING_DATA_CHANGE, null).run(load);
        IdentityHashMap<AttachmentType<?>, Object> values = ((ValueInput) in).read(KEY, CODEC).orElse(null);
        AttachmentTarget t = (AttachmentTarget) target;
        IdentityHashMap<AttachmentType<?>, Object> had = persistent(target);
        if (values == null || values.isEmpty()) {
            had.keySet().forEach(t::removeAttached);
            return;
        }
        values.forEach((type, v) -> setRaw(t, type, v));
        had.keySet().stream().filter(type -> !values.containsKey(type)).toList().forEach(t::removeAttached);
    }

    @SuppressWarnings("unchecked")
    private static <A> void setRaw(AttachmentTarget t, AttachmentType<A> type, Object v) {
        t.setAttached(type, (A) v);
    }

    /** A chunk's saved data, between parse and read, and copyOf and write: Fabric keeps it in a field of SerializableChunkData. */
    private static final Weakly<CompoundTag> CHUNK_DATA = new Weakly<>();

    static void chunkParsed(Object data, Object tag) {
        CompoundTag found = ((CompoundTag) tag).getCompound(KEY).orElse(null);
        if (found != null) {
            synchronized (CHUNK_DATA) {
                CHUNK_DATA.put(data, found);
            }
        }
    }

    static void chunkRead(Object data, Object level, Object proto) {
        CompoundTag found;
        synchronized (CHUNK_DATA) {
            found = CHUNK_DATA.get(data);
        }
        if (found == null || proto == null) {
            return;
        }
        CompoundTag wrapper = new CompoundTag();
        wrapper.put(KEY, found);
        try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(LOGGER)) {
            read(proto, TagIO.in(reporter, ((ServerLevel) level).registryAccess(), wrapper));
        }
    }

    static void chunkCopied(Object level, Object chunk, Object data) {
        try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(LOGGER)) {
            TagValueOutput out = TagIO.out(reporter, ((ServerLevel) level).registryAccess());
            write(chunk, out);
            CompoundTag found = out.buildResult().getCompound(KEY).orElse(null);
            if (found != null) {
                synchronized (CHUNK_DATA) {
                    CHUNK_DATA.put(data, found);
                }
            }
        }
    }

    static void chunkWritten(Object data, Object result) {
        CompoundTag found;
        synchronized (CHUNK_DATA) {
            found = CHUNK_DATA.get(data);
        }
        if (found != null) {
            ((CompoundTag) result).put(KEY, found);
        }
    }

    /** Fabric's AttachmentSavedData: a level's or the world's, in {@code data/fabric/attachments.dat}. */
    static final class Saved extends SavedData {
        private final Object target;
        private final Supplier<RegistryAccess> registries;
        private boolean wasSerialized;

        Saved(Object target, Supplier<RegistryAccess> registries) {
            this.target = target;
            this.registries = registries;
            this.wasSerialized = !persistent(target).isEmpty();
        }

        @Override
        public boolean isDirty() {
            return wasSerialized || !persistent(target).isEmpty();
        }

        static Codec<Saved> codec(Object target, Supplier<RegistryAccess> registries, ProblemReporter.PathElement where) {
            return CompoundTag.CODEC.xmap(tag -> {
                try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(where, LOGGER)) {
                    read(target, TagIO.in(reporter, registries.get(), tag));
                }
                return new Saved(target, registries);
            }, saved -> {
                try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(where, LOGGER)) {
                    TagValueOutput out = TagIO.out(reporter, registries.get());
                    write(target, out);
                    saved.wasSerialized = !persistent(target).isEmpty();
                    return out.buildResult();
                }
            });
        }
    }

    /** ServerLevel's constructor: its attachments' saved data, read now as Fabric's is. */
    static void levelMade(Object self) {
        ServerLevel level = (ServerLevel) self;
        level.getDataStorage().computeIfAbsent(new SavedDataType<>(SAVED_ID, () -> new Saved(level, level::registryAccess),
                Saved.codec(level, level::registryAccess, () -> "AttachmentSavedData @ " + level.dimension().identifier()), null));
    }

    /** MinecraftServer's constructor: the world's. */
    static void serverMade(Object self) {
        MinecraftServer s = (MinecraftServer) self;
        server = s;
        Globals g = globals(s);
        s.getDataStorage().computeIfAbsent(new SavedDataType<>(SAVED_ID, () -> new Saved(g, s::registryAccess),
                Saved.codec(g, s::registryAccess, () -> "AttachmentSavedData @ global server attachments"), null));
    }

    /** A banner's update tag goes without them, as Fabric's BannerBlockEntity mixin has it. */
    static void bannerTag(Object tag) {
        if (tag != null) {
            ((CompoundTag) tag).remove(KEY);
        }
    }

    /** An old world's {@code fabric_attachments.dat} moves to {@code fabric/attachments.dat}. */
    @SuppressWarnings("unchecked")
    static Object withMove(Object operations) {
        List<net.minecraft.util.filefix.operations.FileFixOperation> list = new ArrayList<>(
                (List<net.minecraft.util.filefix.operations.FileFixOperation>) operations);
        list.add(net.minecraft.util.filefix.operations.FileFixOperations.move("fabric_attachments.dat", "fabric/attachments.dat"));
        return java.util.Collections.unmodifiableList(list);
    }

    /** Fabric's AttachmentTargetImpl.transfer. */
    static void transfer(AttachmentTarget from, AttachmentTarget to, boolean died) {
        Object holder = holder(from);
        List<Phylactery.Attachment<?>> worn = new ArrayList<>(Phylactery.worn(holder));
        for (Phylactery.Attachment<?> a : worn) {
            Type<?> t = of(a);
            if (t != null && (!died || t.copyOnDeath())) {
                setRaw(to, t, a.get(holder));
            }
        }
    }

    /** A map from objects to values that holds the objects weakly and tells them apart by identity. Not thread-safe. */
    static final class Weakly<V> {
        private final Map<Key, V> map = new HashMap<>();
        private final java.lang.ref.ReferenceQueue<Object> gone = new java.lang.ref.ReferenceQueue<>();

        private static final class Key extends java.lang.ref.WeakReference<Object> {
            final int hash;

            Key(Object o, java.lang.ref.ReferenceQueue<Object> q) {
                super(o, q);
                hash = System.identityHashCode(o);
            }

            @Override
            public int hashCode() {
                return hash;
            }

            @Override
            public boolean equals(Object other) {
                if (this == other) {
                    return true;
                }
                Object mine = get();
                return other instanceof Key k && mine != null && mine == k.get();
            }
        }

        V get(Object o) {
            expunge();
            return map.get(new Key(o, null));
        }

        void put(Object o, V v) {
            expunge();
            map.put(new Key(o, gone), v);
        }

        private void expunge() {
            for (Object k; (k = gone.poll()) != null; ) {
                map.remove(k);
            }
        }
    }
}
