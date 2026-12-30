package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.Log;
import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Beads: a {@link Rosary}'s machines strung onto the game. Known as {@link MachineBindings} to
 * those who see only string. Each binding is a piece of its own; take the ones you need, in
 * {@code onLaunch()}, after the machine is described.
 *
 * <pre>{@code
 * Beads.entities(BUFF);                       // every player has one, ticked every server tick
 * Beads.saved(BUFF);                          // kept in the player's saved data
 * Beads.sync(BUFF);                           // clients see the state and its time (Beads.glimpse)
 * Beads.key(BUFF, "cast", "R", Cue.CAST);     // R on the client fires CAST at the server's player
 * Beads.query(HERETIC, MOOD, "mood");         // q.mood, q.mood_time, q.mood_angry... in its controllers
 * }</pre>
 *
 * <p>Ticking, on the server, at the end of each server tick, in the order bound:
 * {@link #entities} (every loaded entity of the machine's subject class), {@link #blockEntities}
 * (every loaded block entity of it), {@link #levels} (every level), {@link #everyTick} (whatever
 * subjects the machine has). Removed entities and block entities, and levels of a server that
 * stopped, are forgotten; with {@link #saved}, they come back where they were when they load.
 *
 * <p>Machines the game's bindings touch are named {@code namespace:path}, your mod id first:
 * that's what they're saved and synced by.
 */
public class Beads {

    static final String KEY = "beads";
    static final String CHANNEL = "miracle-toolchain:beads";
    /** The saved data's key, in an entity's or a block entity's: one string per machine, by name. */
    static final String SAVED = "miracle_states";

    protected Beads() {
    }

    /** How a machine is ticked. */
    private enum How { ENTITIES, BLOCK_ENTITIES, LEVELS, EVERY_TICK }

    private record Ticked(Rosary.Machine<?, ?, ?> machine, How how) {
    }

    private record Keyed(Rosary.Machine<?, ?, ?> machine, Object event, Function<ServerPlayer, ?> subject) {
    }

    private static final List<Ticked> TICKED = new CopyOnWriteArrayList<>();
    private static final List<Rosary.Machine<?, ?, ?>> SAVED_MACHINES = new CopyOnWriteArrayList<>();
    private static final List<Rosary.Machine<?, ?, ?>> SYNCED = new CopyOnWriteArrayList<>();
    private static final Map<String, Keyed> KEYS = new ConcurrentHashMap<>();
    private static final Map<String, List<BiConsumer<Object, Glimpse<Object>>>> WATCHERS = new ConcurrentHashMap<>();

    // --- ticking ---------------------------------------------------------------------------------

    /**
     * Every loaded entity of the machine's subject class (players included, if it's theirs) has
     * one, ticked at the end of every server tick; forgotten when the entity is removed (killed,
     * unloaded, gone to another dimension: {@link #saved} carries it along).
     */
    public static <T extends Entity> void entities(Rosary.Machine<T, ?, ?> machine) {
        tick(machine, How.ENTITIES, Entity.class, "Beads.entities");
    }

    /** Every loaded block entity of the machine's subject class has one, ticked every server tick. */
    public static <T extends BlockEntity> void blockEntities(Rosary.Machine<T, ?, ?> machine) {
        tick(machine, How.BLOCK_ENTITIES, BlockEntity.class, "Beads.blockEntities");
    }

    /** Every level of the server (the overworld, the nether, the end, datapacks' own) has one, ticked every server tick. */
    public static <T extends Level> void levels(Rosary.Machine<T, ?, ?> machine) {
        tick(machine, How.LEVELS, Level.class, "Beads.levels");
    }

    /** Whatever subjects the machine has, of any kind, ticked every server tick in the order they appeared. */
    public static void everyTick(Rosary.Machine<?, ?, ?> machine) {
        tick(machine, How.EVERY_TICK, null, "Beads.everyTick");
    }

    private static void tick(Rosary.Machine<?, ?, ?> machine, How how, Class<?> kind, String what) {
        Faithful.check(what, KEY);
        if (kind != null) {
            subjects(machine, kind, what);
        }
        machine.seal();
        synchronized (TICKED) {
            for (Ticked t : TICKED) {
                if (t.machine() == machine) {
                    throw new IllegalStateException(what + "(" + machine + "): it's already ticked (" + t.how()
                            + "). A machine is ticked one way; for subjects of two kinds, make two machines");
                }
            }
            TICKED.add(new Ticked(machine, how));
        }
    }

    // --- saving ----------------------------------------------------------------------------------

    /**
     * Kept in the saved data of its subjects, entities or block entities: written as they're
     * saved, read back as they load (where it was, and how long; entering hooks run again,
     * {@link Rosary.Kind#RESUME}). A player's carries over to the player who respawns, and an
     * entity's to its copy in another dimension. For subjects of other kinds, give the machine a
     * {@link Rosary.Keeper} of your own.
     */
    public static void saved(Rosary.Machine<?, ?, ?> machine) {
        Faithful.check("Beads.saved", KEY);
        Class<?> c = machine.subjectClass();
        if (c == null || !(Entity.class.isAssignableFrom(c) || BlockEntity.class.isAssignableFrom(c))) {
            throw new IllegalArgumentException("Beads.saved(" + machine + "): its subjects are "
                    + (c == null ? "of a class not given (Rosary.machine(name, initial))" : c.getName())
                    + "; saved data is an entity's or a block entity's. Make it with Rosary.machine(name, TheEntity.class,"
                    + " ...), or give it a Rosary.Keeper of your own for anything else");
        }
        named(machine, "Beads.saved");
        keptBy(machine, new Rosary.Keeper<Object>() {
            @Override
            public Rosary.Memory recall(Object subject) {
                return Altar.recall(subject, machine.name());
            }

            @Override
            public void keep(Object subject, Rosary.Memory memory) {
                Altar.stash(subject, machine.name(), memory);
            }

            @Override
            public String toString() {
                return "Beads.saved";
            }
        });
        machine.seal();
        if (!SAVED_MACHINES.contains(machine)) {
            SAVED_MACHINES.add(machine);
            if (BlockEntity.class.isAssignableFrom(c)) {
                // a block entity's chunk is saved only when marked: each move marks it
                watch(machine, (subject, move) -> Altar.changed(subject));
            }
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void watch(Rosary.Machine machine, Rosary.Hook hook) {
        machine.watchers.add(hook);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void keptBy(Rosary.Machine machine, Rosary.Keeper<Object> keeper) {
        machine.keptBy(keeper);
    }

    // --- clients ---------------------------------------------------------------------------------

    /**
     * Clients see where each subject is (entities and block entities): the state and the time
     * in it, sent to the players near it when it moves and when a player comes near or joins,
     * so late joiners see it too. Read it with {@link #glimpse}; {@link #onGlimpse} hears it
     * arrive.
     */
    public static void sync(Rosary.Machine<?, ?, ?> machine) {
        Faithful.check("Beads.sync", KEY);
        syncInner(machine, "Beads.sync");
    }

    private static void syncInner(Rosary.Machine<?, ?, ?> machine, String what) {
        Class<?> c = machine.subjectClass();
        if (c == null || !(Entity.class.isAssignableFrom(c) || BlockEntity.class.isAssignableFrom(c))) {
            throw new IllegalArgumentException(what + "(" + machine + "): its subjects are "
                    + (c == null ? "of a class not given (Rosary.machine(name, initial))" : c.getName())
                    + "; clients see entities and block entities. Make it with Rosary.machine(name, TheEntity.class, ...)");
        }
        named(machine, what);
        machine.seal();
        if (!SYNCED.contains(machine)) {
            SYNCED.add(machine);
        }
    }

    /**
     * Where a subject of a {@link #sync synced} machine is: on a client, as the server last said
     * (the time running on since, if the machine is ticked); on the server, as it is. Null if
     * nothing is known (yet).
     */
    public static <S> Glimpse<S> glimpse(Rosary.Machine<?, S, ?> machine, Entity entity) {
        return glimpse(machine, entity, entity == null ? null : entity.level());
    }

    /** {@link #glimpse(Rosary.Machine, Entity)} for a block entity. */
    public static <S> Glimpse<S> glimpse(Rosary.Machine<?, S, ?> machine, BlockEntity blockEntity) {
        return glimpse(machine, blockEntity, blockEntity == null ? null : blockEntity.getLevel());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <S> Glimpse<S> glimpse(Rosary.Machine<?, S, ?> machine, Object subject, Level level) {
        if (subject == null || level == null) {
            return null;
        }
        if (!level.isClientSide()) {
            Rosary.Instance in = ((Rosary.Machine) machine).peek(subject);
            return in == null ? null : new Glimpse<>(machine, in.memory(), 0);
        }
        return Eyes.glimpse(machine, subject, level);
    }

    /**
     * On a client: {@code listener} hears each update of a {@link #sync synced} machine as it
     * arrives, with the entity or block entity (when the client has it yet) and where it is now.
     * For things only clients do: a sound, an animation played here ({@link Rites}).
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static <S> void onGlimpse(Rosary.Machine<?, S, ?> machine, BiConsumer<Object, Glimpse<S>> listener) {
        Faithful.check("Beads.onGlimpse", KEY);
        WATCHERS.computeIfAbsent(machine.name(), k -> new CopyOnWriteArrayList<>()).add((BiConsumer) listener);
    }

    /**
     * Molang queries for a sculpted being's animations and controllers, from a {@link #sync
     * synced} machine (this syncs it): {@code q.<name>} is the state's number (its place in
     * {@link Rosary.Machine#states()}: the initial is 0), {@code q.<name>_time} the seconds in it,
     * and {@code q.<name>_<state>} is 1 while in that state (or one inside it), else 0, for each
     * state (its name in lowercase, anything but letters and digits as {@code _}). A state that
     * lasts reaches everyone who sees the being, late or not, as {@link Rites} can't.
     */
    public static <E extends Entity, S> void query(Being<E> being, Rosary.Machine<?, S, ?> machine, String name) {
        Faithful.check("Beads.query", KEY);
        if (name == null || !name.matches("[a-z_][a-z0-9_]*")) {
            throw new IllegalArgumentException("Beads.query(" + being + ", " + machine + ", \"" + name + "\"): a name of"
                    + " lowercase letters, digits and _ (it becomes q." + name + ", q." + name + "_time...)");
        }
        syncInner(machine, "Beads.query");
        List<S> states = machine.states();
        being.query(name, e -> {
            Glimpse<S> g = glimpse(machine, e);
            return g == null ? 0 : states.indexOf(g.state());
        });
        being.query(name + "_time", e -> {
            Glimpse<S> g = glimpse(machine, e);
            return g == null ? 0 : g.ticks() / 20.0;
        });
        for (S s : states) {
            String q = name + "_" + String.valueOf(s).toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
            being.query(q, e -> {
                Glimpse<S> g = glimpse(machine, e);
                return g != null && g.isIn(s) ? 1 : 0;
            });
        }
    }

    // --- keys ------------------------------------------------------------------------------------

    /**
     * A key ({@link Gestures}: listed in Controls, rebindable) that fires {@code event} at the
     * player's instance on the server, when pressed on the client. The server decides: its guards
     * are asked there. The machine's subjects are players (or a class players are).
     */
    public static <T, E> Gestures.Gesture key(Rosary.Machine<T, ?, E> machine, String name, String defaultKey, E event) {
        Class<T> c = machine.subjectClass();
        if (c == null || !c.isAssignableFrom(ServerPlayer.class)) {
            throw new IllegalArgumentException("Beads.key(" + machine + ", \"" + name + "\", ...): its subjects are "
                    + (c == null ? "of a class not given" : c.getName()) + ", not players. Give it a way from a player to"
                    + " its subject: Beads.key(machine, name, key, event, player -> ...)");
        }
        return keyInner(machine, name, defaultKey, event, c::cast);
    }

    /** {@link #key(Rosary.Machine, String, String, Object)} for a machine of anything: {@code subject} finds it from the player. */
    public static <T, E> Gestures.Gesture key(Rosary.Machine<T, ?, E> machine, String name, String defaultKey, E event,
                                              Function<ServerPlayer, ? extends T> subject) {
        return keyInner(machine, name, defaultKey, event, Objects.requireNonNull(subject, "Beads.key(...): subject is null"));
    }

    private static <T, E> Gestures.Gesture keyInner(Rosary.Machine<T, ?, E> machine, String name, String defaultKey, E event,
                                                    Function<ServerPlayer, ? extends T> subject) {
        Faithful.check("Beads.key", KEY);
        named(machine, "Beads.key");
        Objects.requireNonNull(event, "Beads.key(" + machine + ", \"" + name + "\", ...): the event is null");
        machine.seal();
        String id = machine.name() + "#" + name;
        if (KEYS.putIfAbsent(id, new Keyed(machine, event, subject)) != null) {
            throw new IllegalArgumentException("Beads.key: " + machine + " already has a key named " + name);
        }
        return Gestures.key(name, defaultKey, () -> channel().toServer(new Scroll().writeString(id)));
    }

    // --- what clients see --------------------------------------------------------------------------

    /** Where a subject is, as a client sees it: the state, and the ticks in it and in those around it. */
    public static final class Glimpse<S> {
        private final Rosary.Machine<?, S, ?> machine;
        private final S state;
        private final List<S> path;
        private final List<Long> ticks;
        private final long since;

        Glimpse(Rosary.Machine<?, S, ?> machine, Rosary.Memory memory, long since) {
            this.machine = machine;
            S s = machine.stateNamed(memory.state());
            this.state = s;
            this.path = s == null ? List.of() : machine.path(s);
            this.ticks = memory.ticks();
            this.since = since;
        }

        /** The state; null if the server named one this machine doesn't know (another version of the mod). */
        public S state() {
            return state;
        }

        /** Ticks in the state. */
        public long ticks() {
            return ticks.isEmpty() ? since : ticks.getFirst() + since;
        }

        /** Ticks in {@code state} (the state or one around it), or -1 when not in it. */
        public long ticksIn(S s) {
            int i = path.indexOf(s);
            if (i < 0) {
                return -1;
            }
            int fromInside = path.size() - 1 - i;
            return (fromInside < ticks.size() ? ticks.get(fromInside) : ticks.isEmpty() ? 0 : ticks.getLast()) + since;
        }

        /** In {@code state}, or a state inside it. */
        public boolean isIn(S s) {
            return path.contains(s);
        }

        @Override
        public String toString() {
            return machine + " " + state + " for " + ticks();
        }
    }

    // --- shared ------------------------------------------------------------------------------------

    private static void subjects(Rosary.Machine<?, ?, ?> machine, Class<?> kind, String what) {
        Class<?> c = machine.subjectClass();
        if (c == null || !kind.isAssignableFrom(c)) {
            throw new IllegalArgumentException(what + "(" + machine + "): its subjects are "
                    + (c == null ? "of a class not given (Rosary.machine(name, initial))" : c.getName())
                    + ", not " + kind.getSimpleName() + "s. Make it with Rosary.machine(name, The" + kind.getSimpleName()
                    + ".class, initial, Events.class)");
        }
        named(machine, what);
    }

    private static void named(Rosary.Machine<?, ?, ?> machine, String what) {
        if (!machine.name().matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
            throw new IllegalArgumentException(what + ": '" + machine.name() + "' is saved and synced by its name, so it"
                    + " wants one like a channel's: namespace:path, lowercase, your mod id first (\"mymod:buff\")");
        }
    }

    static Telepathy.Channel channel() {
        return Telepathy.channel(CHANNEL);
    }

    // --- installation (startup, in the library's name) ------------------------------------------

    /** What the Prophecy saw each Beads method used for: {@code used} holds their names. */
    static void install(Rgct rgct, boolean client, Set<String> used) {
        boolean ticking = used.contains("entities") || used.contains("blockEntities") || used.contains("levels")
                || used.contains("everyTick");
        boolean syncing = used.contains("sync") || used.contains("query") || used.contains("onGlimpse");
        boolean saving = used.contains("saved");
        if (ticking || syncing) {
            rgct.target("net.minecraft.server.MinecraftServer")
                    .method("tickServer", "(Ljava/util/function/BooleanSupplier;)V")
                    .atReturn(self -> Altar.tick((MinecraftServer) self));
            // after the world is saved (with what the subjects' instances say), not before
            rgct.target("net.minecraft.server.MinecraftServer")
                    .method("stopServer", "()V")
                    .atReturn(self -> Altar.stopped());
        }
        if (used.contains("blockEntities")) {
            // placed, made by a chunk as it's asked for, or loaded with a chunk: all go through here
            rgct.target("net.minecraft.world.level.chunk.LevelChunk")
                    .method("setBlockEntity", "(Lnet/minecraft/world/level/block/entity/BlockEntity;)V")
                    .interceptReturn(ctx -> Altar.placed((BlockEntity) ctx.arg(0)));
        }
        if (saving) {
            String out = "(Lnet/minecraft/world/level/storage/ValueOutput;)V";
            String in = "(Lnet/minecraft/world/level/storage/ValueInput;)V";
            rgct.target("net.minecraft.world.entity.Entity").method("saveWithoutId", out)
                    .interceptReturn(ctx -> Altar.save(ctx.self(), (ValueOutput) ctx.arg(0)));
            rgct.target("net.minecraft.world.entity.Entity").method("load", in)
                    .interceptReturn(ctx -> Altar.load(ctx.self(), (ValueInput) ctx.arg(0)));
            rgct.target("net.minecraft.server.level.ServerPlayer")
                    .method("restoreFrom", "(Lnet/minecraft/server/level/ServerPlayer;Z)V")
                    .interceptReturn(ctx -> Altar.carry(ctx.arg(0), ctx.self()));
            rgct.target("net.minecraft.world.level.block.entity.BlockEntity").method("saveWithoutMetadata", out)
                    .interceptReturn(ctx -> Altar.save(ctx.self(), (ValueOutput) ctx.arg(0)));
            rgct.target("net.minecraft.world.level.block.entity.BlockEntity").method("saveCustomOnly", out)
                    .interceptReturn(ctx -> Altar.save(ctx.self(), (ValueOutput) ctx.arg(0)));
            rgct.target("net.minecraft.world.level.block.entity.BlockEntity").method("loadWithComponents", in)
                    .interceptReturn(ctx -> Altar.load(ctx.self(), (ValueInput) ctx.arg(0)));
            rgct.target("net.minecraft.world.level.block.entity.BlockEntity").method("loadCustomOnly", in)
                    .interceptReturn(ctx -> Altar.load(ctx.self(), (ValueInput) ctx.arg(0)));
        }
        // Altar and Eyes (and the game classes they name) load when the first message comes, not
        // now, before the patches are in; and a lambda taking a ServerPlayer would load that class
        // as it's made, so the server's handler is a raw one
        if (used.contains("key")) {
            channel().server.add(pressed());
        }
        if (client && syncing) {
            channel().client.add(scroll -> Eyes.received(scroll));
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BiConsumer<ServerPlayer, Scroll> pressed() {
        return (BiConsumer) new BiConsumer() {
            @Override
            public void accept(Object player, Object scroll) {
                Altar.pressed((ServerPlayer) player, (Scroll) scroll);
            }
        };
    }

    /** The server's half: ticking, saving, keys and telling clients. */
    private static final class Altar {

        /** Memories read from saved data, waiting for the subject's instance to be made. */
        private static final Map<Object, Map<String, Rosary.Memory>> STASH = new WeakHashMap<>();
        /** Block entities that turned up since the last tick. */
        private static final List<BlockEntity> PLACED = new ArrayList<>();
        /** What each player was last told of each subject: the instance's version. */
        private static final Map<Rosary.Instance<?, ?, ?>, Map<ServerPlayer, Long>> TOLD = new HashMap<>();
        private static final Set<String> UNKNOWN_KEYS = ConcurrentHashMap.newKeySet();

        private Altar() {
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        static void tick(MinecraftServer server) {
            List<BlockEntity> placed;
            synchronized (PLACED) {
                placed = new ArrayList<>(PLACED);
                PLACED.clear();
            }
            for (Ticked t : TICKED) {
                Rosary.Machine m = t.machine();
                Class<?> c = m.subjectClass();
                switch (t.how()) {
                    case ENTITIES -> {
                        for (ServerLevel level : server.getAllLevels()) {
                            for (Entity e : level.getAllEntities()) {
                                if (c.isInstance(e) && !e.isRemoved()) {
                                    m.of(e);
                                }
                            }
                        }
                        retire(m, s -> ((Entity) s).isRemoved());
                        m.tickAll();
                    }
                    case BLOCK_ENTITIES -> {
                        for (BlockEntity be : placed) {
                            if (c.isInstance(be) && !be.isRemoved()) {
                                m.of(be);
                            }
                        }
                        retire(m, s -> ((BlockEntity) s).isRemoved());
                        m.tickAll();
                        if (server.getTickCount() % 100 == 0 && SAVED_MACHINES.contains(m)) {
                            m.subjects().forEach(Altar::changed); // and the time in it, now and then
                        }
                    }
                    case LEVELS -> {
                        for (ServerLevel level : server.getAllLevels()) {
                            if (c.isInstance(level)) {
                                m.of(level);
                            }
                        }
                        m.tickAll(s -> ((Level) s).getServer() == server && server.getLevel(((Level) s).dimension()) == s);
                    }
                    case EVERY_TICK -> m.tickAll();
                }
            }
            if (!SYNCED.isEmpty()) {
                tell(server);
            }
        }

        /** Each synced subject's place to the players near it who haven't heard it yet. */
        @SuppressWarnings({"unchecked", "rawtypes"})
        private static void tell(MinecraftServer server) {
            Map<Rosary.Instance<?, ?, ?>, Map<ServerPlayer, Long>> next = new HashMap<>(Math.max(16, TOLD.size() * 2));
            Telepathy.Channel channel = channel();
            int view = Math.max(2, server.getPlayerList().getViewDistance()) * 16;
            for (Rosary.Machine m : SYNCED) {
                for (Rosary.Instance in : (List<Rosary.Instance>) m.instances()) {
                    Object s = in.subject();
                    Level level;
                    double x;
                    double y;
                    double z;
                    double range;
                    boolean isEntity;
                    long id;
                    if (s instanceof Entity e) {
                        if (e.isRemoved()) {
                            retire(m, gone -> gone == s);
                            continue;
                        }
                        level = e.level();
                        x = e.getX();
                        y = e.getY();
                        z = e.getZ();
                        range = Math.max(1, e.getType().clientTrackingRange()) * 16.0;
                        isEntity = true;
                        id = e.getId();
                    } else if (s instanceof BlockEntity be) {
                        if (be.isRemoved()) {
                            retire(m, gone -> gone == s);
                            continue;
                        }
                        if (be.getLevel() == null) {
                            continue;
                        }
                        level = be.getLevel();
                        BlockPos p = be.getBlockPos();
                        x = p.getX() + 0.5;
                        y = p.getY() + 0.5;
                        z = p.getZ() + 0.5;
                        range = view;
                        isEntity = false;
                        id = p.asLong();
                    } else {
                        continue;
                    }
                    if (!(level instanceof ServerLevel sl)) {
                        continue;
                    }
                    long version = in.version();
                    // Allocates only for subjects with someone near, and messages only for news.
                    Map<ServerPlayer, Long> before = TOLD.getOrDefault(in, Map.of());
                    Map<ServerPlayer, Long> now = null;
                    Scroll message = null;
                    for (ServerPlayer p : sl.players()) {
                        if (p.distanceToSqr(x, y, z) > range * range) {
                            continue;
                        }
                        Long told = before.get(p);
                        if (told == null || told != version) {
                            if (message == null) {
                                message = new Scroll().writeString(m.name()).writeBoolean(isEntity).writeLong(id)
                                        .writeString(in.memory().toString());
                            }
                            channel.toPlayer(p, message);
                        }
                        if (now == null) {
                            // the one player near already knows: last tick's map says it all again
                            now = before.size() == 1 && told != null && told == version ? before : new HashMap<>(4);
                        } else if (now == before) {
                            now = new HashMap<>(before);
                        }
                        if (now != before) {
                            now.put(p, version);
                        }
                    }
                    if (now != null) {
                        next.put(in, now);
                    }
                }
            }
            TOLD.clear();
            TOLD.putAll(next);
        }

        static void stopped() {
            for (Ticked t : TICKED) {
                if (t.how() != How.EVERY_TICK) {
                    for (Object s : t.machine().subjects()) {
                        forget(t.machine(), s);
                    }
                }
            }
            for (Rosary.Machine<?, ?, ?> m : SYNCED) {
                for (Object s : m.subjects()) {
                    if (s instanceof Entity || s instanceof BlockEntity) {
                        forget(m, s);
                    }
                }
            }
            synchronized (PLACED) {
                PLACED.clear();
            }
            TOLD.clear();
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        private static void forget(Rosary.Machine m, Object s) {
            m.forget(s);
        }

        /**
         * Forgets the subjects that are gone. A saved machine's memory of them waits a while (as
         * long as the old object is about): a dead player is removed before it respawns, and the
         * new one takes the old one's place from it.
         */
        @SuppressWarnings({"unchecked", "rawtypes"})
        private static void retire(Rosary.Machine m, java.util.function.Predicate<Object> gone) {
            boolean saved = SAVED_MACHINES.contains(m);
            for (Object s : m.subjects()) {
                if (gone.test(s)) {
                    Rosary.Instance in = m.peek(s);
                    if (saved && in != null) {
                        stash(s, m.name(), in.memory());
                    }
                    m.forget(s);
                }
            }
        }

        /** Marks a block entity's chunk to be saved (without the neighbour updates setChanged makes). */
        static void changed(Object subject) {
            if (subject instanceof BlockEntity be && be.getLevel() != null && !be.isRemoved()) {
                be.getLevel().blockEntityChanged(be.getBlockPos());
            }
        }

        static void placed(BlockEntity be) {
            Level level = be.getLevel();
            if (level != null && !level.isClientSide()) {
                synchronized (PLACED) {
                    PLACED.add(be);
                }
            }
        }

        // --- saved data ---

        static Rosary.Memory recall(Object subject, String machine) {
            synchronized (STASH) {
                Map<String, Rosary.Memory> mine = STASH.get(subject);
                Rosary.Memory m = mine == null ? null : mine.remove(machine);
                if (mine != null && mine.isEmpty()) {
                    STASH.remove(subject);
                }
                return m;
            }
        }

        static void stash(Object subject, String machine, Rosary.Memory memory) {
            synchronized (STASH) {
                STASH.computeIfAbsent(subject, k -> new HashMap<>()).put(machine, memory);
            }
        }

        /** What's kept of a subject for a machine: its instance's place, or what's waiting for one. */
        @SuppressWarnings({"unchecked", "rawtypes"})
        private static Rosary.Memory kept(Rosary.Machine m, Object subject) {
            Rosary.Instance in = m.peek(subject);
            if (in != null) {
                return in.memory();
            }
            synchronized (STASH) {
                Map<String, Rosary.Memory> mine = STASH.get(subject);
                return mine == null ? null : mine.get(m.name());
            }
        }

        static void save(Object subject, ValueOutput out) {
            ValueOutput child = null;
            for (Rosary.Machine<?, ?, ?> m : SAVED_MACHINES) {
                if (!m.subjectClass().isInstance(subject)) {
                    continue;
                }
                Rosary.Memory memory = kept(m, subject);
                if (memory != null) {
                    if (child == null) {
                        child = out.child(SAVED);
                    }
                    child.putString(m.name(), memory.toString());
                }
            }
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        static void load(Object subject, ValueInput in) {
            if (SAVED_MACHINES.isEmpty()) {
                return;
            }
            ValueInput child = in.child(SAVED).orElse(null);
            if (child == null) {
                return;
            }
            for (Rosary.Machine m : SAVED_MACHINES) {
                if (!m.subjectClass().isInstance(subject)) {
                    continue;
                }
                String text = child.getString(m.name()).orElse(null);
                if (text == null) {
                    continue;
                }
                Rosary.Memory memory;
                try {
                    memory = Rosary.Memory.parse(text);
                } catch (IllegalArgumentException e) {
                    Log.warn("MiracleToolChain: " + subject + "'s saved data for " + m + " is unreadable (" + e.getMessage()
                            + "); it starts over");
                    continue;
                }
                Rosary.Instance live = m.peek(subject);
                if (Rosary.TRACE) {
                    Log.info("[Rosary] " + m + " " + subject + ": read " + memory + " from its saved data"
                            + (live != null ? ", restored now" : ""));
                }
                if (live != null) {
                    live.restore(memory); // loaded into a subject that's already about (/data, say)
                } else {
                    stash(subject, m.name(), memory);
                }
            }
        }

        /** A player respawning (or back from the end): the new one carries the old one's places. */
        @SuppressWarnings({"unchecked", "rawtypes"})
        static void carry(Object old, Object fresh) {
            for (Rosary.Machine m : SAVED_MACHINES) {
                if (!m.subjectClass().isInstance(fresh)) {
                    continue;
                }
                Rosary.Memory memory = kept(m, old);
                if (memory == null) {
                    continue;
                }
                Rosary.Instance live = m.peek(fresh);
                if (live != null) {
                    live.restore(memory);
                } else {
                    stash(fresh, m.name(), memory);
                }
            }
        }

        // --- keys ---

        @SuppressWarnings({"unchecked", "rawtypes"})
        static void pressed(ServerPlayer player, Scroll s) {
            String id = s.readString();
            Keyed k = KEYS.get(id);
            if (k == null) {
                if (UNKNOWN_KEYS.add(id)) {
                    Log.warn("MiracleToolChain: " + player.getName().getString() + " pressed a state machine's key this"
                            + " server doesn't have (" + id + "): is the client's mod another version?");
                }
                return;
            }
            Object subject = k.subject().apply(player);
            if (subject != null) {
                ((Rosary.Machine) k.machine()).fire(subject, k.event());
            }
        }
    }

    /** The client's half: what the server said, by machine, per level. Loaded only on a client. */
    private static final class Eyes {

        private record Seen(Rosary.Memory memory, long at) {
        }

        /** The level what's seen belongs to; weakly: a world left for the title screen mustn't stay in memory for it. */
        private static volatile java.lang.ref.WeakReference<Level> current = new java.lang.ref.WeakReference<>(null);
        private static final Map<String, Map<Long, Seen>> ENTITIES = new ConcurrentHashMap<>();
        private static final Map<String, Map<Long, Seen>> BLOCKS = new ConcurrentHashMap<>();
        /** Game time of the last look for subjects gone from the level. */
        private static long swept;
        private static final int SWEEP = 600;

        private Eyes() {
        }

        private static Level level() {
            Level now = net.minecraft.client.Minecraft.getInstance().level;
            if (now != current.get()) {
                ENTITIES.clear();
                BLOCKS.clear();
                current = new java.lang.ref.WeakReference<>(now);
                swept = now == null ? 0 : now.getGameTime();
            } else if (now != null && now.getGameTime() - swept > SWEEP) {
                // Entities come and go (each a new number) and block entities are broken: what was
                // seen of the ones no longer here goes, or a long session's maps only ever grow.
                swept = now.getGameTime();
                ENTITIES.values().forEach(m -> m.keySet().removeIf(id -> now.getEntity((int) (long) id) == null));
                BLOCKS.values().forEach(m -> m.keySet().removeIf(pos -> now.getBlockEntity(BlockPos.of(pos)) == null));
            }
            return now;
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        static void received(Scroll s) {
            String name = s.readString();
            boolean entity = s.readBoolean();
            long id = s.readLong();
            Rosary.Memory memory = Rosary.Memory.parse(s.readString());
            Level level = level();
            if (level == null) {
                return;
            }
            (entity ? ENTITIES : BLOCKS).computeIfAbsent(name, k -> new ConcurrentHashMap<>())
                    .put(id, new Seen(memory, level.getGameTime()));
            List<BiConsumer<Object, Glimpse<Object>>> ws = WATCHERS.get(name);
            Rosary.Machine m = Rosary.named(name);
            if (ws == null || m == null) {
                return;
            }
            Object subject = entity ? level.getEntity((int) id) : level.getBlockEntity(BlockPos.of(id));
            Glimpse g = new Glimpse(m, memory, 0);
            for (BiConsumer<Object, Glimpse<Object>> w : ws) {
                try {
                    w.accept(subject, g);
                } catch (RuntimeException e) {
                    Log.error("MiracleToolChain: an onGlimpse listener of " + name + " threw " + e);
                }
            }
        }

        static <S> Glimpse<S> glimpse(Rosary.Machine<?, S, ?> machine, Object subject, Level level) {
            if (level != level()) {
                return null;
            }
            Map<Long, Seen> seen;
            long id;
            if (subject instanceof Entity e) {
                seen = ENTITIES.get(machine.name());
                id = e.getId();
            } else {
                seen = BLOCKS.get(machine.name());
                id = ((BlockEntity) subject).getBlockPos().asLong();
            }
            Seen s = seen == null ? null : seen.get(id);
            if (s == null) {
                return null;
            }
            long since = ticked(machine) ? Math.max(0, level.getGameTime() - s.at()) : 0;
            return new Glimpse<>(machine, s.memory(), since);
        }

        private static boolean ticked(Rosary.Machine<?, ?, ?> machine) {
            for (Ticked t : TICKED) {
                if (t.machine() == machine) {
                    return true;
                }
            }
            return false;
        }
    }
}
