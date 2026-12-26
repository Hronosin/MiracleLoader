package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.Log;
import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.rgct.Rgct;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * A phylactery is a small box of scripture worn on the body; here, data of your mod's worn by an
 * entity, a block entity, a chunk or a whole level. Known as {@link Attachments} to the plainly
 * dressed.
 *
 * <pre>{@code
 * static final Phylactery.Attachment<Integer> FAITH = Phylactery.ofInt("faith", 0)
 *         .saved()          // kept with the holder: in the entity's or block's saved data, or the world's
 *         .synced()         // and shown to the clients who see it, players joining later included
 *         .keptOnDeath();   // a player keeps it through death too, not only through portals
 *
 * FAITH.set(player, FAITH.get(player) + 1);
 * FAITH.update(player, f -> f + 1);              // the same, in one step
 * int here = FAITH.get(Minecraft.getInstance().player);   // on the client: what the server sent
 * }</pre>
 *
 * <p><b>Values.</b> {@code ofInt}, {@code ofLong}, {@code ofDouble}, {@code ofBoolean},
 * {@code ofString}, {@code ofBytes}, {@code ofStrings} and {@code ofPage}, or a type of your own
 * with {@link #of(String, Object, Function, Function)}: say how it becomes a {@link Page} and back.
 * Treat values as fixed: set a new one rather than changing one you got (bytes and pages are
 * copied both ways, so changing those does nothing). A holder without a value has the fallback.
 *
 * <p><b>Saved</b> ({@link Attachment#saved()}): an entity's and a block entity's go into their own
 * saved data, so they move with them; a chunk's and a level's go into
 * {@code <world>/miracle/<mod id>/attachments/<dimension>.txt}, a {@link Sacristy} book, at
 * every save of the world. Values of mods no longer here are kept as they were, not dropped.
 *
 * <p><b>Synced</b> ({@link Attachment#synced()}): set on the server, the clients that see the
 * holder get the new value at the end of the tick; one that comes into view later (a player
 * joining, an entity walking up, a chunk loading) gets it then. {@link Attachment#syncedToOwner()}
 * sends a player's own value to that player only. Clients need the library; values of
 * attachments a client doesn't know are ignored there. Set on a client, a value stays on that
 * client.
 *
 * <p><b>Copied</b> when the game makes a new entity out of an old one, by the attachment's
 * {@link Copy} rule: by default a value survives a dimension change and a player's way back from
 * the End, but not death; {@link Attachment#keptOnDeath()} keeps it through death too.
 *
 * <p>Holders: an {@code Entity} (players included), a {@code BlockEntity}, a {@code LevelChunk}, a
 * {@code Level}. Make attachments once, in static fields. Safe from any thread.
 */
public class Phylactery {

    static final String KEY = "phylactery";
    // constants, so that baking for obfuscated versions can read the targets
    private static final String ENTITY = "net.minecraft.world.entity.Entity";
    private static final String BLOCK_ENTITY = "net.minecraft.world.level.block.entity.BlockEntity";
    static final String CHANNEL = "miracle-toolchain:phylactery";
    /** Where an entity's or block entity's attachments go in its saved data: their text. */
    static final String SAVED_KEY = "miracle_attachments";

    static final Map<String, Attachment<?>> ALL = new ConcurrentHashMap<>();
    /** A page value's own nesting, at most: a chunk's values sit three pages deep in their book. */
    static final int MAX_HEIGHT = Page.MAX_DEPTH - 5;
    static volatile boolean installed;
    /** Bumped when an attachment is made or starts being saved: levels then look for new mods' books. */
    static volatile int made;

    protected Phylactery() {
    }

    /** When the game makes a new holder from an old one, which values go along. */
    public enum Copy {
        /** None: the new one starts without it. */
        NEVER,
        /** Through dimension changes and a player's way back from the End, not through death. The default. */
        UNLESS_DIED,
        /** Through everything, death included. */
        ALWAYS
    }

    /** Who sees a value besides the server. */
    enum Sync {
        NONE, EVERYONE, OWNER
    }

    // --- making them --------------------------------------------------------------------------

    public static Attachment<Integer> ofInt(String name, int fallback) {
        return make("Phylactery.ofInt", name, fallback, Kind.plain(Integer.class));
    }

    public static Attachment<Long> ofLong(String name, long fallback) {
        return make("Phylactery.ofLong", name, fallback, Kind.plain(Long.class));
    }

    public static Attachment<Double> ofDouble(String name, double fallback) {
        return make("Phylactery.ofDouble", name, fallback, Kind.plain(Double.class));
    }

    public static Attachment<Boolean> ofBoolean(String name, boolean fallback) {
        return make("Phylactery.ofBoolean", name, fallback, Kind.plain(Boolean.class));
    }

    public static Attachment<String> ofString(String name, String fallback) {
        return make("Phylactery.ofString", name, Objects.requireNonNull(fallback, "fallback"), Kind.plain(String.class));
    }

    /** Bytes, no bytes by default. */
    public static Attachment<byte[]> ofBytes(String name) {
        return make("Phylactery.ofBytes", name, new byte[0], Kind.BYTES);
    }

    /** A list of strings, empty by default. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Attachment<List<String>> ofStrings(String name) {
        return make("Phylactery.ofStrings", name, List.of(), (Kind) Kind.STRINGS);
    }

    /** A whole {@link Page}, empty by default: several values under one name. */
    public static Attachment<Page> ofPage(String name) {
        return make("Phylactery.ofPage", name, new Page(), Kind.PAGE);
    }

    /**
     * A type of your own: {@code write} turns a value into a {@link Page}, {@code read} a page back
     * into a value (throw if it won't do; the page's getters already say what's wrong).
     *
     * <pre>{@code
     * record Vow(String saint, int days) {}
     * static final Phylactery.Attachment<Vow> VOW = Phylactery.of("vow", new Vow("none", 0),
     *         v -> new Page().putString("saint", v.saint()).putInt("days", v.days()),
     *         p -> new Vow(p.getString("saint"), p.getInt("days"))).saved();
     * }</pre>
     */
    public static <T> Attachment<T> of(String name, T fallback, Function<T, Page> write, Function<Page, T> read) {
        Objects.requireNonNull(write, "write");
        Objects.requireNonNull(read, "read");
        return make("Phylactery.of", name, Objects.requireNonNull(fallback, "fallback"), Kind.custom(write, read));
    }

    /** Every attachment made so far, by id. */
    public static Map<String, Attachment<?>> all() {
        return Map.copyOf(ALL);
    }

    private static <T> Attachment<T> make(String what, String name, T fallback, Kind<T> kind) {
        if (name == null || !name.matches("[a-z0-9_][a-z0-9_./-]{0,63}")) {
            throw new IllegalArgumentException(what + "(\"" + name + "\"): a name is lowercase letters, digits and _ . / -");
        }
        return made(Faithful.caller(what).id(), name, fallback, kind);
    }

    /** An attachment in {@code namespace}'s name: for the library's own parts and the self-test. */
    static <T> Attachment<T> made(String namespace, String name, T fallback, Kind<T> kind) {
        String id = namespace + ":" + name;
        Attachment<T> a = new Attachment<>(id, kind.copy(fallback), kind);
        if (ALL.putIfAbsent(id, a) != null) {
            throw new IllegalStateException(id + " is made twice. Make each attachment once, in a static field.");
        }
        made++;
        return a;
    }

    // --- one attachment -------------------------------------------------------------------------

    /**
     * One kind of data worn by holders: an entity, a block entity, a chunk or a level. Configure it
     * where you make it ({@code saved()}, {@code synced()}...), then {@code get} and {@code set}.
     */
    public static final class Attachment<T> {
        final String id;
        final T fallback;
        final Kind<T> kind;
        volatile boolean saved;
        volatile Sync sync = Sync.NONE;
        volatile Copy copy = Copy.UNLESS_DIED;

        private Attachment(String id, T fallback, Kind<T> kind) {
            this.id = id;
            this.fallback = fallback;
            this.kind = kind;
        }

        /** Kept with the holder: see {@link Phylactery}. */
        public Attachment<T> saved() {
            saved = true;
            made++;
            return this;
        }

        /** Shown to every client that sees the holder, those who come later included. */
        public Attachment<T> synced() {
            sync = Sync.EVERYONE;
            return this;
        }

        /** Shown only to the player wearing it (on any other holder, to nobody). */
        public Attachment<T> syncedToOwner() {
            sync = Sync.OWNER;
            return this;
        }

        /** Kept when a player dies and respawns (and through everything else). */
        public Attachment<T> keptOnDeath() {
            return copied(Copy.ALWAYS);
        }

        /** Which new holders made from old ones get the value: see {@link Copy}. */
        public Attachment<T> copied(Copy rule) {
            copy = Objects.requireNonNull(rule, "rule");
            return this;
        }

        /** {@code mod_id:name}. */
        public String id() {
            return id;
        }

        /** What a holder without a value has. */
        public T fallback() {
            return kind.copy(fallback);
        }

        /**
         * The holder's value, or the fallback. A holder is an {@code Entity} (players included), a
         * {@code BlockEntity}, a {@code LevelChunk} or a {@code Level}; anything else is refused.
         * (Taken as an Object so that a mod's class passing a player here doesn't make Java load the
         * game's entity classes while it checks that class, which can be too early for them.)
         */
        public T get(Object holder) {
            return read(holder);
        }

        /** True if the holder has a value of its own (not just the fallback). */
        public boolean has(Object holder) {
            return contains(holder);
        }

        /** Gives the holder this value ({@code null} takes it away). */
        public void set(Object holder, T value) {
            write(holder, value);
        }

        /** Sets the value to what {@code f} makes of the current one, in one step; returns it. */
        public T update(Object holder, UnaryOperator<T> f) {
            return change(holder, f);
        }

        /** Takes the holder's value away: it has the fallback again. */
        public void remove(Object holder) {
            write(holder, null);
        }

        @Override
        public String toString() {
            return id;
        }

        // --- the work, on any holder (game classes stay in Worn) ---------------------------------

        private T read(Object holder) {
            Worn.Data d = Worn.data(holder, false);
            if (d == null) {
                return kind.copy(fallback);
            }
            synchronized (d) {
                return kind.copy(current(d));
            }
        }

        private boolean contains(Object holder) {
            Worn.Data d = Worn.data(holder, false);
            if (d == null) {
                return false;
            }
            synchronized (d) {
                return d.values.containsKey(id);
            }
        }

        private void write(Object holder, T value) {
            Worn.Data d = Worn.data(holder, true);
            boolean changed;
            synchronized (d) {
                changed = put(d, value);
            }
            if (changed) {
                Worn.changed(holder, this);
            }
        }

        private T change(Object holder, UnaryOperator<T> f) {
            Worn.Data d = Worn.data(holder, true);
            T next;
            boolean changed;
            synchronized (d) {
                next = f.apply(kind.copy(current(d)));
                changed = put(d, next);
            }
            if (changed) {
                Worn.changed(holder, this);
            }
            return kind.copy(next);
        }

        /** The holder's value, decoded if it was read before this attachment existed. Holding d's lock. */
        @SuppressWarnings("unchecked")
        private T current(Worn.Data d) {
            Object v = d.values.get(id);
            if (v == null) {
                return fallback;
            }
            if (v instanceof Raw r) {
                T t = decode(r.value());
                if (t == null) {
                    return fallback;
                }
                d.values.put(id, t);
                return t;
            }
            return (T) v;
        }

        /** Holding d's lock. True if it changed anything. */
        private boolean put(Worn.Data d, T value) {
            Object old = d.values.get(id);
            if (value == null) {
                return d.values.remove(id) != null;
            }
            if (old != null && !(old instanceof Raw) && kind.same(cast(old), value)) {
                return false;
            }
            if (kind.toRaw(value) instanceof Page p && p.height() > MAX_HEIGHT) {
                // kept in an entity's data, or in a chunk's page of a level's book: room for those levels too
                throw new IllegalArgumentException(id + ": pages in an attachment nest " + (MAX_HEIGHT + 1) + " deep at most");
            }
            d.values.put(id, kind.copy(value));
            return true;
        }

        @SuppressWarnings("unchecked")
        private T cast(Object o) {
            return (T) o;
        }

        /** A saved or sent value back as T; null (and a line in the log) if it won't do. */
        T decode(Object raw) {
            try {
                return kind.fromRaw(raw);
            } catch (RuntimeException e) {
                Log.warn("MiracleToolChain: a saved value of " + id + " won't read (" + e.getMessage() + "); kept as it was, the fallback used");
                return null;
            }
        }

        Object encode(Object typed) {
            return typed instanceof Raw r ? r.value() : kind.toRaw(cast(typed));
        }
    }

    /** A value read before (or without) its attachment: kept as the page had it. */
    record Raw(Object value) {
    }

    /** How values of a type are copied, compared, and turned into page values and back. */
    static final class Kind<T> {
        final Class<?> type;
        final Function<T, Object> toRaw;
        final Function<Object, T> fromRaw;
        final UnaryOperator<T> copy;

        private Kind(Class<?> type, Function<T, Object> toRaw, Function<Object, T> fromRaw, UnaryOperator<T> copy) {
            this.type = type;
            this.toRaw = toRaw;
            this.fromRaw = fromRaw;
            this.copy = copy;
        }

        static <T> Kind<T> plain(Class<T> type) {
            String name = type == Integer.class ? "an int" : "a " + type.getSimpleName().toLowerCase(java.util.Locale.ROOT);
            return new Kind<>(type, v -> v, raw -> {
                if (!type.isInstance(raw)) {
                    throw new IllegalStateException("it's a " + Page.type(raw) + ", not " + name);
                }
                return type.cast(raw);
            }, v -> v);
        }

        static final Kind<byte[]> BYTES = new Kind<>(byte[].class, byte[]::clone, raw -> {
            if (!(raw instanceof byte[] b)) {
                throw new IllegalStateException("it's a " + Page.type(raw) + ", not bytes");
            }
            return b.clone();
        }, byte[]::clone);

        @SuppressWarnings("unchecked")
        static final Kind<List<?>> STRINGS = new Kind<>(List.class, v -> v, raw -> {
            if (!(raw instanceof List<?> l)) {
                throw new IllegalStateException("it's a " + Page.type(raw) + ", not strings");
            }
            return l;
        }, v -> List.copyOf((List<String>) v));

        static final Kind<Page> PAGE = new Kind<>(Page.class, Page::copy, raw -> {
            if (!(raw instanceof Page p)) {
                throw new IllegalStateException("it's a " + Page.type(raw) + ", not a page");
            }
            return p.copy();
        }, Page::copy);

        static <T> Kind<T> custom(Function<T, Page> write, Function<Page, T> read) {
            return new Kind<>(Object.class, v -> Objects.requireNonNull(write.apply(v), "write gave null").copy(), raw -> {
                if (!(raw instanceof Page p)) {
                    throw new IllegalStateException("it's a " + Page.type(raw) + ", not a page");
                }
                return Objects.requireNonNull(read.apply(p.copy()), "read gave null");
            }, v -> v);
        }

        T copy(T v) {
            return v == null ? null : copy.apply(v);
        }

        Object toRaw(T v) {
            return toRaw.apply(v);
        }

        T fromRaw(Object raw) {
            return fromRaw.apply(raw);
        }

        boolean same(T a, T b) {
            if (a instanceof byte[] x && b instanceof byte[] y) {
                return Arrays.equals(x, y);
            }
            if (a instanceof Double x && b instanceof Double y) {
                return Double.doubleToLongBits(x) == Double.doubleToLongBits(y);
            }
            return Objects.equals(a, b);
        }
    }

    // --- a holder's values, as text --------------------------------------------------------------

    /**
     * The values worth keeping ({@code saved()} ones, and those of attachments not here), as a
     * page keyed by attachment id; {@code namespace} narrows it to one mod's (null: all).
     */
    static Page keep(Map<String, Object> values, String namespace) {
        Page out = new Page();
        values.forEach((id, v) -> {
            if (namespace != null && !id.startsWith(namespace + ":")) {
                return;
            }
            Attachment<?> a = ALL.get(id);
            if (v instanceof Raw r) {
                out.putAny(id, r.value());
            } else if (a != null && a.saved) {
                out.putAny(id, a.encode(v));
            }
        });
        return out;
    }

    /** The values a client should see: synced ones, and the owner's own when {@code owner}. */
    static Page shown(Map<String, Object> values, boolean owner) {
        Page out = new Page();
        values.forEach((id, v) -> {
            Attachment<?> a = ALL.get(id);
            if (a != null && !(v instanceof Raw) && (a.sync == Sync.EVERYONE || owner && a.sync == Sync.OWNER)) {
                out.putAny(id, a.encode(v));
            }
        });
        return out;
    }

    /** Reads saved values into {@code into}: decoded for attachments here, kept raw for the rest. */
    static void restore(Map<String, Object> into, Page from) {
        for (String id : from.keys()) {
            Object raw = from.getAny(id);
            Attachment<?> a = ALL.get(id);
            Object typed = a == null ? null : a.decode(raw);
            into.put(id, typed == null ? new Raw(raw) : typed);
        }
    }

    /** A client gets what the server shows: synced values replaced, its own local ones left. */
    static void received(Map<String, Object> into, Page from) {
        into.entrySet().removeIf(e -> {
            Attachment<?> a = ALL.get(e.getKey());
            return a != null && a.sync != Sync.NONE && !from.has(e.getKey());
        });
        for (String id : from.keys()) {
            Attachment<?> a = ALL.get(id);
            if (a == null) {
                continue;   // a mod this client doesn't have
            }
            Object typed = a.decode(from.getAny(id));
            if (typed != null) {
                into.put(id, typed);
            }
        }
    }

    /**
     * A new holder made from an old one: the old one's values go along by each attachment's rule;
     * {@code died} says whether the old one died. Values of attachments not here always go along.
     */
    static void copy(Map<String, Object> from, Map<String, Object> to, boolean died) {
        to.keySet().removeIf(id -> ALL.containsKey(id) && !goes(ALL.get(id), died));
        from.forEach((id, v) -> {
            Attachment<?> a = ALL.get(id);
            if (a == null || v instanceof Raw) {
                to.put(id, v);
            } else if (goes(a, died)) {
                to.put(id, v);   // values are fixed (bytes and pages are copied on the way out)
            }
        });
    }

    private static boolean goes(Attachment<?> a, boolean died) {
        return a.copy == Copy.ALWAYS || a.copy == Copy.UNLESS_DIED && !died;
    }

    /** Whether any attachment of {@code values} shows to clients. */
    static boolean anyShown(Map<String, Object> values) {
        for (String id : values.keySet()) {
            Attachment<?> a = ALL.get(id);
            if (a != null && a.sync != Sync.NONE) {
                return true;
            }
        }
        return false;
    }

    /** The namespaces with saved attachments, and those already in books: whose books a level reads. */
    static List<String> savingNamespaces() {
        List<String> out = new ArrayList<>();
        for (Attachment<?> a : ALL.values()) {
            String ns = a.id.substring(0, a.id.indexOf(':'));
            if (a.saved && !out.contains(ns)) {
                out.add(ns);
            }
        }
        return out;
    }

    // --- installation (startup, in the library's name) ------------------------------------------

    /**
     * The hooks. They call Worn with plain Objects: this class is loaded during the startup's
     * transform, and Java checking code that hands a player to an entity parameter would load the
     * entity classes right then, before anyone could patch them. Worn loads with the first hook.
     */
    static void install(Rgct rgct, boolean client) {
        installed = true;
        // saved with their holders
        rgct.target(ENTITY).method("saveWithoutId", "(Lnet/minecraft/world/level/storage/ValueOutput;)V")
                .interceptReturn(ctx -> Worn.saveEntity(ctx.self(), ctx.arg(0)));
        rgct.target(ENTITY).method("load", "(Lnet/minecraft/world/level/storage/ValueInput;)V")
                .interceptReturn(ctx -> Worn.loadEntity(ctx.self(), ctx.arg(0)));
        rgct.target(BLOCK_ENTITY).method("saveWithFullMetadata", "(Lnet/minecraft/world/level/storage/ValueOutput;)V")
                .interceptReturn(ctx -> Worn.saveBlock(ctx.self(), ctx.arg(0)));
        rgct.target(BLOCK_ENTITY).method("loadWithComponents", "(Lnet/minecraft/world/level/storage/ValueInput;)V")
                .interceptReturn(ctx -> Worn.loadBlock(ctx.self(), ctx.arg(0)));
        // copied to the new entities the game makes of old ones
        rgct.target(ENTITY).method("restoreFrom", "(Lnet/minecraft/world/entity/Entity;)V")
                .interceptReturn(ctx -> Worn.restored(ctx.arg(0), ctx.self(), false));
        rgct.target("net.minecraft.server.level.ServerPlayer")
                .method("restoreFrom", "(Lnet/minecraft/server/level/ServerPlayer;Z)V")
                .interceptReturn(ctx -> Worn.restored(ctx.arg(0), ctx.self(), !(Boolean) ctx.arg(1)));
        // shown: changes at the end of each tick, everything to whoever comes into view
        rgct.target("net.minecraft.server.MinecraftServer")
                .method("tickServer", "(Ljava/util/function/BooleanSupplier;)V")
                .atReturn(self -> Worn.flush());
        rgct.target("net.minecraft.server.MinecraftServer")
                .method("stopServer", "()V")
                .atReturn(self -> Worn.forgetPending());
        rgct.target("net.minecraft.server.level.ServerEntity")
                .method("addPairing", "(Lnet/minecraft/server/level/ServerPlayer;)V")
                .interceptReturn(ctx -> Worn.paired(ctx.self(), ctx.arg(0)));
        rgct.target("net.minecraft.server.players.PlayerList")
                .method("sendLevelInfo", "(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/server/level/ServerLevel;)V")
                .interceptReturn(ctx -> Worn.arrived(ctx.arg(0), ctx.arg(1)));
        rgct.target("net.minecraft.server.network.PlayerChunkSender")
                .method("sendChunk", "(Lnet/minecraft/server/network/ServerGamePacketListenerImpl;"
                        + "Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/LevelChunk;)V")
                .interceptReturn(ctx -> Worn.chunkSent(ctx.arg(0), ctx.arg(2)));
        if (client) {
            Telepathy.channel(CHANNEL).client.add(s -> Worn.clientReceived(s));
            rgct.target("net.minecraft.client.Minecraft").method("tick", "()V")
                    .atReturn(self -> Worn.clientTick());
        }
    }

    /** For the self-test: forgets attachments made there. */
    static void forget(String id) {
        ALL.remove(id);
    }

    static Map<String, Object> newValues() {
        return new LinkedHashMap<>();
    }

    static boolean client() {
        return Mods.game() != null && Mods.game().client();
    }
}
