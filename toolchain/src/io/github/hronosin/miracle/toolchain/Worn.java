package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.Log;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where {@link Phylactery}'s values are worn: a map per kind of holder, the hooks that save,
 * load, copy and show them, and the wire to clients. Apart from Phylactery so that loading it
 * loads no game classes.
 */
final class Worn {

    /** One holder's values, by attachment id. Locked on itself. */
    static final class Data {
        final Map<String, Object> values = Phylactery.newValues();
    }

    /** A level's own values, and its chunks', by packed position. */
    static final class Realm {
        final Data level = new Data();
        final Map<Long, Data> chunks = new ConcurrentHashMap<>();
        /** The mods whose books this level's values are kept in, and how many attachments there were when last looked. */
        final Set<String> bound = ConcurrentHashMap.newKeySet();
        volatile int seen = -1;
    }

    /*
     * By identity, not equals: an entity is equal to any other with its number, and a respawned
     * player is a new entity with the old one's number. Its values must not simply carry over.
     */
    private static final Held<Data> ENTITIES = new Held<>();
    private static final Held<Data> BLOCKS = new Held<>();
    private static final Held<Realm> REALMS = new Held<>();
    /** Chunks still being made; their values go to the chunk each becomes. */
    private static final Held<Data> PROTOS = new Held<>();
    /** A server's own values (the whole world's), kept like a level's. */
    private static final Held<Realm> SERVERS = new Held<>();
    /** Holders whose shown values changed this tick: sent when it ends. */
    private static final Set<Object> PENDING = new LinkedHashSet<>();

    /** {@code -Dmiracle.attachments=trace}: every value shown to a client, and where it landed, in the log. */
    static final boolean TRACE = "trace".equals(System.getProperty("miracle.attachments"));

    private static final int ENTITY = 0;
    private static final int BLOCK = 1;
    private static final int CHUNK = 2;
    private static final int LEVEL = 3;
    private static final int GLOBAL = 4;
    private static final String CLIENT_CONNECTION = "net.minecraft.client.multiplayer.ClientPacketListener";

    private Worn() {
    }

    // --- finding a holder's values -----------------------------------------------------------------

    static Data data(Object holder, boolean create) {
        if (!Phylactery.installed) {
            throw new IllegalStateException("MiracleToolChain didn't prepare attachments at startup: it reads each mod's"
                    + " classes to see which of its parts they use, and saw no Phylactery (or Attachments) in any."
                    + " Make attachments in your mod's own classes, and say depends = [\"" + MiracleToolChain.ID + "\"].");
        }
        if (holder != null && holder.getClass().getName().equals(CLIENT_CONNECTION)) {
            return Client.global(holder);   // by name: a server hasn't the class
        }
        return switch (holder) {
            case null -> throw new IllegalArgumentException("An attachment needs a holder, not null");
            case Entity e -> of(ENTITIES, e, create);
            case ImposterProtoChunk i -> data(i.getWrapped(), create);
            case ProtoChunk p -> of(PROTOS, p, create);
            case MinecraftServer server -> serverRealm(server).level;
            case BlockEntity b -> of(BLOCKS, b, create);
            case LevelChunk c -> {
                Realm r = realm(c.getLevel());
                long key = pack(c.getPos());
                yield create ? r.chunks.computeIfAbsent(key, k -> new Data()) : r.chunks.get(key);
            }
            case Level l -> realm(l).level;
            default -> throw new IllegalArgumentException("A " + holder.getClass().getName() + " can't wear attachments:"
                    + " entities, block entities, chunks, levels and the server can");
        };
    }

    private static Data of(Held<Data> map, Object holder, boolean create) {
        synchronized (map) {
            Data d = map.get(holder);
            if (d == null && create) {
                d = new Data();
                map.put(holder, d);
            }
            return d;
        }
    }

    /** A map from holders to their values that holds the holders weakly and tells them apart by identity. */
    static final class Held<V> {
        private final Map<Key, V> map = new java.util.HashMap<>();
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

        synchronized V get(Object holder) {
            expunge();
            return map.get(new Key(holder, null));
        }

        synchronized void put(Object holder, V v) {
            expunge();
            map.put(new Key(holder, gone), v);
        }

        synchronized boolean isEmpty() {
            expunge();
            return map.isEmpty();
        }

        synchronized int size() {
            expunge();
            return map.size();
        }

        private void expunge() {
            for (Object k; (k = gone.poll()) != null; ) {
                map.remove(k);
            }
        }
    }

    private static long pack(ChunkPos pos) {
        return ((long) (pos.getMinBlockX() >> 4) << 32) | ((pos.getMinBlockZ() >> 4) & 0xFFFFFFFFL);
    }

    private static String chunkKey(long packed) {
        return (int) (packed >> 32) + "/" + (int) packed;
    }

    private static long chunkKey(String key) {
        int slash = key.indexOf('/');
        return ((long) Integer.parseInt(key.substring(0, slash)) << 32) | (Integer.parseInt(key.substring(slash + 1)) & 0xFFFFFFFFL);
    }

    static String dimension(Level level) {
        return level.dimension().identifier().toString();
    }

    /** A level's values; on a server, read from its books the first time (and written into them at every save). */
    private static Realm realm(Level level) {
        Realm r;
        synchronized (REALMS) {
            r = REALMS.get(level);
            if (r == null) {
                r = new Realm();
                REALMS.put(level, r);
            }
        }
        // Attachments made later (a class of the mod's loaded when first used) bring their mods' books along.
        int made = Phylactery.made;
        if (r.seen != made && !level.isClientSide() && Sacristy.hasWorld()) {
            synchronized (r) {
                if (r.seen != made) {
                    r.seen = made;
                    bind(r, dimension(level));
                }
            }
        }
        return r;
    }

    /** The server's own values; read from its books the first time (and written into them at every save). */
    private static Realm serverRealm(MinecraftServer server) {
        Realm r;
        synchronized (SERVERS) {
            r = SERVERS.get(server);
            if (r == null) {
                r = new Realm();
                SERVERS.put(server, r);
            }
        }
        int made = Phylactery.made;
        if (r.seen != made && Sacristy.hasWorld()) {
            synchronized (r) {
                if (r.seen != made) {
                    r.seen = made;
                    bind(r, "server");   // attachments/server: no dimension's, theirs have a namespace
                }
            }
        }
        return r;
    }

    /** {@code <world>/miracle/<mod id>/attachments/<namespace>/<path>.txt}, one per mod with saved attachments. */
    private static void bind(Realm r, String dimension) {
        String name = "attachments/" + dimension.replace(':', '/');
        for (String ns : Phylactery.savingNamespaces()) {
            if (!r.bound.add(ns)) {
                continue;
            }
            Sacristy.Book book;
            try {
                book = Sacristy.world(ns, name);
            } catch (RuntimeException e) {
                Log.warn("MiracleToolChain: " + ns + "'s attachments of " + dimension + " can't be kept: " + e.getMessage());
                continue;
            }
            book.keep("level", page -> {
                synchronized (r.level) {
                    Phylactery.keep(r.level.values, ns).forEachRaw(page::putAny);
                }
            }, page -> {
                synchronized (r.level) {
                    Phylactery.restore(r.level.values, page);
                }
            });
            book.keep("chunks", page -> r.chunks.forEach((k, d) -> {
                Page kept;
                synchronized (d) {
                    kept = Phylactery.keep(d.values, ns);
                }
                if (!kept.isEmpty()) {
                    page.putPage(chunkKey(k), kept);
                }
            }), page -> {
                for (String k : page.keys()) {
                    try {
                        Data d = r.chunks.computeIfAbsent(chunkKey(k), x -> new Data());
                        synchronized (d) {
                            Phylactery.restore(d.values, page.page(k));
                        }
                    } catch (RuntimeException e) {
                        Log.warn("MiracleToolChain: " + book.where() + ": chunk '" + k + "' won't read (" + e.getMessage() + "); skipped");
                    }
                }
            });
        }
    }

    // --- a value changed ---------------------------------------------------------------------------

    static void changed(Object holder, Phylactery.Attachment<?> a) {
        if (holder instanceof MinecraftServer) {
            if (a.sync != Phylactery.Sync.NONE) {
                synchronized (PENDING) {
                    PENDING.add(holder);
                }
            }
            return;
        }
        Level level = switch (holder) {
            case Entity e -> e.level();
            case BlockEntity b -> b.getLevel();
            case ImposterProtoChunk i -> i.getWrapped().getLevel();
            case LevelChunk c -> c.getLevel();
            case Level l -> l;
            default -> null;   // a chunk still being made, a client's connection
        };
        if (level == null || level.isClientSide()) {
            return;   // a client's own value, or a block entity not placed yet
        }
        if (a.saved && holder instanceof BlockEntity b) {
            b.setChanged();   // so its chunk is saved again
        }
        if (a.sync != Phylactery.Sync.NONE) {
            synchronized (PENDING) {
                PENDING.add(holder);
            }
        }
    }

    // --- what the hooks call (see Phylactery.install): plain Objects, so nothing loads early ---------

    static void saveEntity(Object self, Object out) {
        save(ENTITIES.get(self), (ValueOutput) out);
    }

    static void loadEntity(Object self, Object in) {
        load(ENTITIES, self, (ValueInput) in);
    }

    static void saveBlock(Object self, Object out) {
        save(BLOCKS.get(self), (ValueOutput) out);
    }

    static void loadBlock(Object self, Object in) {
        load(BLOCKS, self, (ValueInput) in);
    }

    static void restored(Object from, Object to, boolean died) {
        copy(from, to, died);
    }

    /** A mob became another (a zombie drowned, a villager struck): as a death, the new one gets what survives one. */
    static void converted(Object from, Object to) {
        if (to != null) {
            copy(from, to, true);
        }
    }

    /** A chunk made: what it had while being made goes to it. */
    static void chunkMade(Object proto, Object chunk) {
        if (!(proto instanceof ImposterProtoChunk)) {
            copy(proto, chunk, false);
        }
    }

    static void paired(Object tracked, Object player) {
        paired((ServerEntity) tracked, (ServerPlayer) player);
    }

    static void arrived(Object player, Object level) {
        arrived((ServerPlayer) player, (ServerLevel) level);
    }

    static void chunkSent(Object listener, Object chunk) {
        chunkSent(((ServerGamePacketListenerImpl) listener).player, (LevelChunk) chunk);
    }

    static void clientReceived(Scroll s) {
        Client.received(s);
    }

    static void clientTick() {
        Client.tick();
    }

    // --- saving and loading ------------------------------------------------------------------------

    private static void save(Data d, ValueOutput out) {
        if (d == null) {
            return;
        }
        Page kept;
        synchronized (d) {
            kept = Phylactery.keep(d.values, null);
        }
        if (!kept.isEmpty()) {
            out.putString(Phylactery.SAVED_KEY, kept.toString());
        }
    }

    private static void load(Held<Data> map, Object holder, ValueInput in) {
        String text = in.getString(Phylactery.SAVED_KEY).orElse(null);
        if (text == null) {
            return;
        }
        Page p;
        try {
            p = Page.parse(text, "the attachments saved with " + holder);
        } catch (IllegalArgumentException e) {
            Log.warn("MiracleToolChain: " + e.getMessage() + "; they're lost with this save");
            return;
        }
        Data d = of(map, holder, true);
        synchronized (d) {
            Phylactery.restore(d.values, p);
        }
    }

    private static void copy(Object from, Object to, boolean died) {
        Data src = data(from, false);
        Map<String, Object> snapshot = Phylactery.newValues();
        if (src != null) {
            synchronized (src) {
                snapshot.putAll(src.values);
            }
        }
        Data dst = data(to, !snapshot.isEmpty());
        if (dst == null) {
            return;
        }
        List<Object[]> arrived = new ArrayList<>();
        synchronized (dst) {
            Phylactery.copy(snapshot, dst.values, died, arrived);
        }
        Phylactery.tell(to, arrived);
    }

    // --- showing -------------------------------------------------------------------------------------

    /** The end of a server tick: what changed goes to whoever sees it. */
    static void flush() {
        List<Object> holders;
        synchronized (PENDING) {
            if (PENDING.isEmpty()) {
                return;
            }
            holders = new ArrayList<>(PENDING);
            PENDING.clear();
        }
        for (Object h : holders) {
            try {
                switch (h) {
                    case Entity e -> {
                        if (e.isRemoved() || !(e.level() instanceof ServerLevel level)) {
                            continue;
                        }
                        Data d = ENTITIES.get(e);
                        if (d == null) {
                            continue;
                        }
                        if (e instanceof ServerPlayer self) {
                            send(self, e, entityRef(e), d, true);
                        }
                        double range = Math.max(1, e.getType().clientTrackingRange()) * 16.0;
                        for (ServerPlayer p : level.players()) {
                            if (p != e && p.distanceToSqr(e) <= range * range) {
                                send(p, e, entityRef(e), d, false);
                            }
                        }
                    }
                    case BlockEntity b -> {
                        if (b.isRemoved() || !(b.getLevel() instanceof ServerLevel level)) {
                            continue;
                        }
                        Data d = BLOCKS.get(b);
                        if (d != null) {
                            for (ServerPlayer p : level.getChunkSource().chunkMap.getPlayers(new ChunkPos(b.getBlockPos().getX() >> 4, b.getBlockPos().getZ() >> 4), false)) {
                                send(p, b, blockRef(level, b.getBlockPos()), d, false);
                            }
                        }
                    }
                    case LevelChunk c -> {
                        if (!(c.getLevel() instanceof ServerLevel level)) {
                            continue;
                        }
                        Data d = realm(level).chunks.get(pack(c.getPos()));
                        if (d != null) {
                            for (ServerPlayer p : level.getChunkSource().chunkMap.getPlayers(c.getPos(), false)) {
                                send(p, c, chunkRef(level, c.getPos()), d, false);
                            }
                        }
                    }
                    case ServerLevel level -> {
                        Data d = realm(level).level;
                        for (ServerPlayer p : level.players()) {
                            send(p, level, levelRef(level), d, false);
                        }
                    }
                    case MinecraftServer server -> {
                        Data d = serverRealm(server).level;
                        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                            send(p, server, globalRef(), d, false);
                        }
                    }
                    default -> {
                    }
                }
            } catch (RuntimeException ex) {
                Log.error("MiracleToolChain: couldn't show the attachments of " + h + " to clients: " + ex);
            }
        }
    }

    /** An entity came into a player's view: what it shows goes along. */
    private static void paired(ServerEntity tracked, ServerPlayer player) {
        Entity e = TrackedEntity.of(tracked);
        Data d = e == null ? null : ENTITIES.get(e);
        if (d != null && shows(d)) {
            send(player, e, entityRef(e), d, e == player);
        }
    }

    /** A player joined, respawned or changed dimension: the server's values, the level's, and their own. */
    private static void arrived(ServerPlayer player, ServerLevel level) {
        Realm sr;
        synchronized (SERVERS) {
            sr = SERVERS.get(level.getServer());
        }
        if (sr != null && shows(sr.level)) {
            send(player, level.getServer(), globalRef(), sr.level, false);
        }
        Data lv = realm(level).level;
        if (shows(lv)) {
            send(player, level, levelRef(level), lv, false);
        }
        Data own = ENTITIES.get(player);
        if (own != null && shows(own)) {
            send(player, player, entityRef(player), own, true);
        }
    }

    /** A chunk went to a player: its values, and its block entities'. */
    private static void chunkSent(ServerPlayer player, LevelChunk chunk) {
        if (!(chunk.getLevel() instanceof ServerLevel level)) {
            return;
        }
        Data d = realm(level).chunks.get(pack(chunk.getPos()));
        if (d != null && shows(d)) {
            send(player, chunk, chunkRef(level, chunk.getPos()), d, false);
        }
        if (BLOCKS.isEmpty()) {
            return;
        }
        for (BlockEntity b : chunk.getBlockEntities().values()) {
            Data bd = BLOCKS.get(b);
            if (bd != null && shows(bd)) {
                send(player, b, blockRef(level, b.getBlockPos()), bd, false);
            }
        }
    }

    private static boolean shows(Data d) {
        synchronized (d) {
            return Phylactery.anyShown(d.values);
        }
    }

    private static void send(ServerPlayer to, Object holder, Scroll ref, Data d, boolean owner) {
        Page shown;
        synchronized (d) {
            shown = Phylactery.shown(d.values, holder, to, owner);
        }
        if (TRACE) {
            Log.info("Phylactery: to " + to.getName().getString() + ": " + ref + " " + shown.toString().replace('\n', ';'));
        }
        try {
            Telepathy.channel(Phylactery.CHANNEL).toPlayer(to, ref.writeString(shown.toString()));
        } catch (RuntimeException e) {
            // too big for one message, most likely: the game goes on, and the log says whose
            Log.error("MiracleToolChain: couldn't show " + ref + "'s attachments to " + to.getName().getString() + ": " + e.getMessage());
        }
    }

    private static Scroll entityRef(Entity e) {
        return new Scroll().writeInt(ENTITY).writeInt(e.getId());
    }

    private static Scroll blockRef(Level level, BlockPos pos) {
        return new Scroll().writeInt(BLOCK).writeString(dimension(level)).writeLong(pos.asLong());
    }

    private static Scroll chunkRef(Level level, ChunkPos pos) {
        return new Scroll().writeInt(CHUNK).writeString(dimension(level)).writeLong(pack(pos));
    }

    private static Scroll levelRef(Level level) {
        return new Scroll().writeInt(LEVEL).writeString(dimension(level));
    }

    private static Scroll globalRef() {
        return new Scroll().writeInt(GLOBAL);
    }

    /** A client: what the server shows, put where it belongs. */
    private static final class Client {
        /**
         * Values for an entity or block entity the client doesn't have yet: the server often says
         * them in the same tick it makes the holder, and the holder comes in a packet of the next
         * one. Kept for a few seconds, the latest per holder, and put on it when it turns up.
         */
        private static final Map<String, Waiting> WAITING = new java.util.LinkedHashMap<>();
        private static final int PATIENCE = 100;

        private record Waiting(int kind, int entity, long pos, String dim, String text, int[] ticks) {
        }

        /** The server's values as this client has them: one set per connection. */
        private static final Held<Data> GLOBALS = new Held<>();

        static Data global(Object connection) {
            return of(GLOBALS, connection, true);
        }

        static void received(Scroll s) {
            int kind = s.readInt();
            int entity = 0;
            long pos = 0;
            String dim = null;
            switch (kind) {
                case ENTITY -> entity = s.readInt();
                case BLOCK, CHUNK -> {
                    dim = s.readString();
                    pos = s.readLong();
                }
                case LEVEL -> dim = s.readString();
                case GLOBAL -> {
                }
                default -> {
                    return;
                }
            }
            Waiting w = new Waiting(kind, entity, pos, dim, s.readString(), new int[1]);
            String key = kind + " " + entity + " " + pos + " " + dim;
            synchronized (WAITING) {
                WAITING.remove(key);   // whatever waited for this holder is older than this
            }
            if (!apply(w) && (kind == ENTITY || kind == BLOCK)) {
                synchronized (WAITING) {
                    WAITING.put(key, w);
                }
            }
        }

        /** Each client tick: what waits, tried again. */
        static void tick() {
            List<Map.Entry<String, Waiting>> todo;
            synchronized (WAITING) {
                if (WAITING.isEmpty()) {
                    return;
                }
                todo = new ArrayList<>(WAITING.entrySet());
            }
            for (var e : todo) {
                Waiting w = e.getValue();
                boolean done = apply(w) || ++w.ticks()[0] > PATIENCE;
                if (done) {
                    synchronized (WAITING) {
                        WAITING.remove(e.getKey(), w);
                    }
                }
            }
        }

        /** Puts the values on their holder; false if it isn't here. */
        private static boolean apply(Waiting w) {
            ClientLevel level = Minecraft.getInstance().level;
            if (level == null) {
                return false;
            }
            boolean here = w.dim() == null || w.dim().equals(dimension(level));
            Object holder = switch (w.kind()) {
                case ENTITY -> level.getEntity(w.entity());
                case BLOCK -> here ? level.getBlockEntity(BlockPos.of(w.pos())) : null;
                case CHUNK -> here ? level.getChunkSource().getChunk((int) (w.pos() >> 32), (int) w.pos(), false) : null;
                case LEVEL -> here ? level : null;
                case GLOBAL -> Minecraft.getInstance().getConnection();
                default -> null;
            };
            Data d = switch (w.kind()) {
                case ENTITY -> holder == null ? null : of(ENTITIES, holder, true);
                case BLOCK -> holder == null ? null : of(BLOCKS, holder, true);
                case CHUNK -> here ? realm(level).chunks.computeIfAbsent(w.pos(), k -> new Data()) : null;
                case LEVEL -> here ? realm(level).level : null;
                case GLOBAL -> holder == null ? null : global(holder);
                default -> null;
            };
            if (d == null) {
                if (TRACE && w.ticks()[0] == 0) {
                    Log.info("Phylactery: not here yet (kind " + w.kind() + ", " + (w.kind() == ENTITY ? "entity " + w.entity()
                            : w.dim() + " " + w.pos()) + "); waiting a little");
                }
                return false;
            }
            Page p = Page.parse(w.text(), "the server's attachments");
            List<Object[]> arrived = new ArrayList<>();
            synchronized (d) {
                Phylactery.received(d.values, p, arrived);
            }
            if (holder != null) {
                Phylactery.tell(holder, arrived);
            }
            if (TRACE && w.ticks()[0] > 0) {
                Log.info("Phylactery: arrived after " + w.ticks()[0] + " ticks (kind " + w.kind() + ")");
            }
            return true;
        }
    }

    /** ServerEntity keeps its entity in a private field; found by type, so obfuscated names don't matter. */
    private static final class TrackedEntity {
        private static final VarHandle ENTITY_FIELD = find();

        static Entity of(ServerEntity tracked) {
            return (Entity) ENTITY_FIELD.get(tracked);
        }

        private static VarHandle find() {
            for (Field f : ServerEntity.class.getDeclaredFields()) {
                if (f.getType() == Entity.class) {
                    try {
                        return MethodHandles.privateLookupIn(ServerEntity.class, MethodHandles.lookup()).unreflectVarHandle(f);
                    } catch (IllegalAccessException e) {
                        throw new IllegalStateException(e);
                    }
                }
            }
            throw new IllegalStateException("ServerEntity has no Entity field in this version");
        }
    }

    /** For the self-test and logs: how many holders wear something. */
    static String census() {
        return ENTITIES.size() + " entities, " + BLOCKS.size() + " block entities, " + REALMS.size() + " levels";
    }

    /** The server has stopped: nothing pending for its holders. */
    static void forgetPending() {
        synchronized (PENDING) {
            PENDING.clear();
        }
    }
}
