package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.Log;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/**
 * The Rosary: state machines, told bead by bead. Known as {@link StateMachines} to those who
 * count without praying.
 *
 * <p>A machine is described once and lives per subject: anything at all (an entity, a block
 * entity, a level, a mod's own object, a UUID, a string). Its states and events are the mod's own
 * types: enums, strings, records. It knows nothing of the game; whoever owns a subject ticks it
 * (or lets {@link Beads} do it on the server), and the game's parts are optional bindings on top.
 *
 * <pre>{@code
 * enum Phase { READY, ACTIVE, COOLDOWN }
 * enum Cue { CAST, CANCEL }
 *
 * static final Rosary.Machine<ServerPlayer, Phase, Cue> BUFF =
 *         Rosary.machine("rpg:buff", ServerPlayer.class, Phase.READY, Cue.class)
 *                 .on(Phase.READY, Cue.CAST).when((p, move) -> p.getFoodData().getFoodLevel() > 6).to(Phase.ACTIVE)
 *                 .on(Phase.ACTIVE, Cue.CANCEL).to(Phase.COOLDOWN)
 *                 .after(Phase.ACTIVE, 200).to(Phase.COOLDOWN)      // ten seconds of it
 *                 .after(Phase.COOLDOWN, 400).to(Phase.READY)
 *                 .onEnter(Phase.ACTIVE, (p, move) -> p.sendSystemMessage(Component.literal("Blessed.")));
 *
 * BUFF.fire(player, Cue.CAST);       // true if it moved
 * BUFF.of(player).state();           // ACTIVE
 * BUFF.of(player).ticks();           // ticks since it got there
 * BUFF.of(player).tick();            // or Beads.entities(BUFF): every player's, every server tick
 * }</pre>
 *
 * <p><b>Moves.</b> {@code on(from, event).to(state)} moves on an event, {@code onAny(event)} from
 * whatever state, {@code after(state, ticks)} once that many ticks have passed in the state.
 * {@code when(guard)} may refuse a move (then the next one that fits is tried; a refused timer is
 * tried again next tick); {@code doing(hook)} runs on the move itself; {@code stay()} handles the
 * event without leaving. Of several that fit, the first declared wins. Hooks run on entering,
 * leaving and each tick in a state ({@code onEnter}, {@code onExit}, {@code whileIn}) and on every
 * move ({@code onMove}).
 *
 * <p><b>States inside states.</b> {@code within(parent, children...)}: while in a child, the
 * machine is in the parent too ({@code isIn(parent)}); an event the child has no move for goes to
 * the parent's, then its parent's; the parent's timers count from when it was entered, and its
 * {@code whileIn} runs too, before the child's. A move leaves states innermost first and enters
 * outermost first; a move between two children of one parent leaves the parent alone.
 *
 * <p><b>Order, threads.</b> Everything happens in a fixed order: moves as declared, subjects in
 * the order they first appeared, hooks as added. A subject is used by one thread at a time (its
 * instance is locked while it moves). An event fired at a subject from inside its own hooks waits
 * until the move under way is done, then is handled (run to completion), so hooks never see a
 * half-made move.
 *
 * <p>{@code -Dmiracle.rosary=trace} (or {@code -Dmiracle.statemachines=trace}) logs every move,
 * and every event that moved nothing, with why.
 */
public class Rosary {

    /** Every machine, by name: names are how machines are saved and synced, so each is one machine's. */
    private static final Map<String, Machine<?, ?, ?>> MACHINES = new ConcurrentHashMap<>();

    /** How many moves one call may cause before it's called a loop. */
    static final int LOOP = 1000;

    static final boolean TRACE = "trace".equals(System.getProperty("miracle.rosary"))
            || "trace".equals(System.getProperty("miracle.statemachines"));

    protected Rosary() {
    }

    /**
     * A new machine, starting in {@code initial}, for subjects of class {@code subjects} and events
     * of class {@code events}. The classes are there so Java can tell the types in a chain of
     * calls (and so bindings can tell what the subjects are); for a generic subject, use
     * {@link #machine(String, Object)} with the types written out.
     *
     * @param name what the machine is called: in messages, and as the key it's saved and synced
     *             under. {@code namespace:path} (your mod id first) for a machine the game's
     *             bindings will touch; any non-blank name otherwise. Each name is one machine's.
     */
    public static <T, S, E> Machine<T, S, E> machine(String name, Class<T> subjects, S initial, Class<E> events) {
        Objects.requireNonNull(subjects, "Rosary.machine(\"" + name + "\", ...): the subjects' class is null");
        Objects.requireNonNull(events, "Rosary.machine(\"" + name + "\", ...): the events' class is null");
        return register(new Machine<>(name, subjects, initial));
    }

    /**
     * A new machine, starting in {@code initial}, the types written out:
     * {@code Rosary.<MyThing, String, String>machine("mymod:door", "closed")}.
     */
    public static <T, S, E> Machine<T, S, E> machine(String name, S initial) {
        return register(new Machine<>(name, null, initial));
    }

    /** The machine named so, or null. */
    public static Machine<?, ?, ?> named(String name) {
        return MACHINES.get(name);
    }

    private static <T, S, E> Machine<T, S, E> register(Machine<T, S, E> m) {
        Machine<?, ?, ?> before = MACHINES.putIfAbsent(m.name, m);
        if (before != null) {
            throw new IllegalArgumentException("Two state machines are named '" + m.name + "'. A machine is saved and"
                    + " synced by its name, so each name is one machine's: describe it once (in a static field), and"
                    + " give another machine a name of its own.");
        }
        return m;
    }

    // --- what happens --------------------------------------------------------------------------

    /** Why a move happened. */
    public enum Kind {
        /** A subject's first state, as it appears. */
        START,
        /** An event. */
        EVENT,
        /** Time ran out in a state ({@code after}). */
        TIMER,
        /** Code put it there ({@link Instance#set}). */
        FORCED,
        /**
         * Back where it was, from what was kept ({@link Keeper}, saved data): entering hooks run
         * again (so effects that weren't saved come back), and may skip one-off things for this.
         */
        RESUME
    }

    /**
     * One move: from where ({@code null} at {@link Kind#START} and {@link Kind#RESUME}), on what
     * event ({@code null} unless {@link Kind#EVENT}), to where, and the instance that moved (so a
     * hook can ask it the time, or fire at it, without naming the machine).
     */
    public static final class Move<S, E> {
        private final S from;
        private final E event;
        private final S to;
        private final Kind kind;
        private final Instance<?, S, E> instance;

        Move(S from, E event, S to, Kind kind, Instance<?, S, E> instance) {
            this.from = from;
            this.event = event;
            this.to = to;
            this.kind = kind;
            this.instance = instance;
        }

        public S from() {
            return from;
        }

        public E event() {
            return event;
        }

        public S to() {
            return to;
        }

        public Kind kind() {
            return kind;
        }

        /** The subject's instance that moves. */
        public Instance<?, S, E> instance() {
            return instance;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Move<?, ?> m && Objects.equals(from, m.from) && Objects.equals(event, m.event)
                    && Objects.equals(to, m.to) && kind == m.kind && instance == m.instance;
        }

        @Override
        public int hashCode() {
            return Objects.hash(from, event, to, kind);
        }

        @Override
        public String toString() {
            return switch (kind) {
                case START -> "starts in " + to;
                case RESUME -> "resumes in " + to;
                case EVENT -> from + " -> " + to + " on " + event;
                case TIMER -> from + " -> " + to + " (time)";
                case FORCED -> from + " -> " + to + " (set)";
            };
        }
    }

    /** A hook on a move: entering, leaving, or the move itself. */
    @FunctionalInterface
    public interface Hook<T, S, E> {
        void run(T subject, Move<S, E> move);
    }

    /** A guard: may this move happen? */
    @FunctionalInterface
    public interface Guard<T, S, E> {
        boolean allows(T subject, Move<S, E> move);
    }

    /** Runs each tick in a state, with the ticks spent in it so far (1 on the first). */
    @FunctionalInterface
    public interface Tick<T> {
        void tick(T subject, long ticks);
    }

    /**
     * Where a machine keeps its subjects between runs of the game: asked for a subject's memory
     * when the subject first appears, and handed it when {@link Machine#keep} is called. The game's
     * entities and block entities have one ready ({@link Beads#saved}); for anything else, write
     * your own (a file, a level's data).
     */
    public interface Keeper<T> {
        /** What was kept for this subject, or null for nothing (it starts fresh). */
        Memory recall(T subject);

        /** Keep this subject's memory. */
        void keep(T subject, Memory memory);
    }

    /**
     * Where a subject is: the state's name ({@code String.valueOf} of it) and the ticks spent in
     * it, then in each state around it, outwards ({@code ticks.get(0)} is the state's own). As
     * text, {@code "ACTIVE@37"}, or {@code "ACTIVE@37,120"} inside a state entered 120 ticks ago;
     * {@link #toString} and {@link #parse} turn it into text and back.
     */
    public record Memory(String state, List<Long> ticks) {

        public Memory {
            Objects.requireNonNull(state, "a memory of no state");
            ticks = List.copyOf(ticks);
        }

        public Memory(String state, long ticks) {
            this(state, List.of(ticks));
        }

        @Override
        public String toString() {
            return state + "@" + ticks.stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse("0");
        }

        /** The text {@link #toString} made. */
        public static Memory parse(String text) {
            int at = text == null ? -1 : text.lastIndexOf('@');
            if (at < 0) {
                throw new IllegalArgumentException("'" + text + "' isn't a state machine's memory: state@ticks, as"
                        + " Memory.toString() writes it");
            }
            List<Long> t = new ArrayList<>();
            for (String part : text.substring(at + 1).split(",")) {
                try {
                    t.add(Long.parseLong(part.strip()));
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("'" + text + "' isn't a state machine's memory: '" + part
                            + "' isn't a number of ticks");
                }
            }
            return new Memory(text.substring(0, at), t);
        }
    }

    // --- the machine -----------------------------------------------------------------------------

    /**
     * A state machine: what it does, described once, and the subjects living by it. Described
     * through its methods, in any order; once it has a subject (or a binding has read it) it's
     * sealed, and describing more is an error.
     */
    public static final class Machine<T, S, E> {

        final String name;
        private final Class<T> subjects;
        final S initial;

        /** States in the order first mentioned, the initial first. */
        private final List<S> states = new ArrayList<>();
        private final Map<S, S> parents = new HashMap<>();
        private final Map<S, List<Arc<T, S, E>>> arcs = new HashMap<>();
        private final List<Arc<T, S, E>> anywhere = new ArrayList<>();
        private final Map<S, List<Arc<T, S, E>>> timers = new HashMap<>();
        private final Map<S, List<Hook<T, S, E>>> enters = new HashMap<>();
        private final Map<S, List<Hook<T, S, E>>> exits = new HashMap<>();
        private final Map<S, List<Tick<T>>> ticking = new HashMap<>();
        private final List<Hook<T, S, E>> moves = new ArrayList<>();
        /** The bindings' own listeners, after the mod's: told of every move and start. */
        final List<Hook<T, S, E>> watchers = new java.util.concurrent.CopyOnWriteArrayList<>();
        private volatile Keeper<T> keeper;
        private volatile boolean sealed;
        private Map<String, S> byName;

        private final LinkedHashMap<T, Instance<T, S, E>> living = new LinkedHashMap<>();

        Machine(String name, Class<T> subjects, S initial) {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("A state machine needs a name: Rosary.machine(\"mymod:door\", ...)");
            }
            if (initial == null) {
                throw new IllegalArgumentException(name + ": a state machine needs a state to start in, and was given null");
            }
            this.name = name;
            this.subjects = subjects;
            this.initial = initial;
            states.add(initial);
        }

        public String name() {
            return name;
        }

        /** The subjects' class, as given to {@link Rosary#machine(String, Class, Object, Class)}; null if not given. */
        public Class<T> subjectClass() {
            return subjects;
        }

        public S initial() {
            return initial;
        }

        /** Every state mentioned, the initial first, then in the order first mentioned. */
        public synchronized List<S> states() {
            return List.copyOf(states);
        }

        /** The state {@code state} is inside of, or null. */
        public synchronized S parentOf(S state) {
            return parents.get(state);
        }

        // --- describing ---

        /** A move from {@code from} on {@code event}: finish it with {@link Arc#to} or {@link Arc#stay}. */
        public Arc<T, S, E> on(S from, E event) {
            return new Arc<>(this, need(from, "on(from, ...)"), need(event, "on(..., event)"), 0, null, Kind.EVENT);
        }

        /** A move on {@code event} from whatever state, if the state (and those around it) has none of its own. */
        public Arc<T, S, E> onAny(E event) {
            return new Arc<>(this, null, need(event, "onAny(event)"), 0, null, Kind.EVENT);
        }

        /** A move once {@code ticks} ticks have passed in {@code state} (1 or more). */
        public Arc<T, S, E> after(S state, long ticks) {
            if (ticks < 1) {
                throw new IllegalArgumentException(name + ": after(" + state + ", " + ticks + "): a timed move needs 1"
                        + " tick or more (for a move right on arrival, fire an event from onEnter)");
            }
            return new Arc<>(this, need(state, "after(state, ...)"), null, ticks, null, Kind.TIMER);
        }

        /** A move once {@code ticks} (asked of the subject each tick) have passed in {@code state}. */
        public Arc<T, S, E> after(S state, ToLongFunction<? super T> ticks) {
            return new Arc<>(this, need(state, "after(state, ...)"), null, 0, Objects.requireNonNull(ticks,
                    name + ": after(" + state + ", null)"), Kind.TIMER);
        }

        /** {@code children} are inside {@code parent}: see the class. A state has one parent at most. */
        @SafeVarargs
        public final synchronized Machine<T, S, E> within(S parent, S... children) {
            open("within");
            mention(need(parent, "within(parent, ...)"));
            for (S c : children) {
                mention(need(c, "within(..., child)"));
                if (c.equals(parent)) {
                    throw new IllegalArgumentException(name + ": within(" + parent + ", " + c + "): a state can't be inside itself");
                }
                S had = parents.get(c);
                if (had != null && !had.equals(parent)) {
                    throw new IllegalArgumentException(name + ": " + c + " is already inside " + had + ", and now "
                            + parent + ". A state has one parent; nest " + had + " inside " + parent + " instead, if"
                            + " that's what's meant");
                }
                for (S up = parent; up != null; up = parents.get(up)) {
                    if (up.equals(c)) {
                        throw new IllegalArgumentException(name + ": within(" + parent + ", " + c + ") makes a circle: "
                                + parent + " is already inside " + c);
                    }
                }
                parents.put(c, parent);
            }
            return this;
        }

        /** Runs on entering {@code state} (and on starting or resuming there: see {@link Move#kind}). */
        public synchronized Machine<T, S, E> onEnter(S state, Hook<T, S, E> hook) {
            open("onEnter");
            enters.computeIfAbsent(mention(need(state, "onEnter(state, ...)")), k -> new ArrayList<>())
                    .add(Objects.requireNonNull(hook, name + ": onEnter(" + state + ", null)"));
            return this;
        }

        /** Runs on leaving {@code state}. */
        public synchronized Machine<T, S, E> onExit(S state, Hook<T, S, E> hook) {
            open("onExit");
            exits.computeIfAbsent(mention(need(state, "onExit(state, ...)")), k -> new ArrayList<>())
                    .add(Objects.requireNonNull(hook, name + ": onExit(" + state + ", null)"));
            return this;
        }

        /** Runs each tick spent in {@code state} (or a state inside it), with the ticks spent there so far. */
        public synchronized Machine<T, S, E> whileIn(S state, Tick<T> hook) {
            open("whileIn");
            ticking.computeIfAbsent(mention(need(state, "whileIn(state, ...)")), k -> new ArrayList<>())
                    .add(Objects.requireNonNull(hook, name + ": whileIn(" + state + ", null)"));
            return this;
        }

        /** Runs after every move (states left and entered, their hooks run), and as each subject starts. */
        public synchronized Machine<T, S, E> onMove(Hook<T, S, E> hook) {
            open("onMove");
            moves.add(Objects.requireNonNull(hook, name + ": onMove(null)"));
            return this;
        }

        /** Where subjects are kept between runs: asked when a subject appears, told on {@link #keep}. */
        public Machine<T, S, E> keptBy(Keeper<T> keeper) {
            synchronized (this) {
                if (this.keeper != null && this.keeper != keeper) {
                    throw new IllegalStateException(name + " is already kept by " + this.keeper + "; a machine has one"
                            + " keeper (Beads.saved is one: for entities and block entities)");
                }
                this.keeper = Objects.requireNonNull(keeper, name + ": keptBy(null)");
            }
            return this;
        }

        Keeper<T> keeper() {
            return keeper;
        }

        private synchronized void add(Arc<T, S, E> arc) {
            open(arc.kind == Kind.TIMER ? "after" : arc.from == null ? "onAny" : "on");
            if (arc.from != null) {
                mention(arc.from);
            }
            if (arc.to != null) {
                mention(arc.to);
            }
            if (arc.kind == Kind.TIMER) {
                timers.computeIfAbsent(arc.from, k -> new ArrayList<>()).add(arc);
            } else if (arc.from == null) {
                anywhere.add(arc);
            } else {
                arcs.computeIfAbsent(arc.from, k -> new ArrayList<>()).add(arc);
            }
        }

        private S mention(S state) {
            if (!states.contains(state)) {
                states.add(state);
            }
            return state;
        }

        private <X> X need(X x, String where) {
            if (x == null) {
                throw new IllegalArgumentException(name + ": " + where + " was given null; states and events are"
                        + " things (an enum's constant, a string, a record)");
            }
            return x;
        }

        private void open(String what) {
            if (sealed) {
                throw new IllegalStateException(name + "." + what + "(...) after the machine went to work (it has"
                        + " subjects, or a binding read it). Describe a machine fully first, in one place: the"
                        + " chain that makes it, in a static field.");
            }
        }

        /** No more describing: checks the description, and from now on it's read without locks. */
        void seal() {
            if (!sealed) {
                sealNow();
            }
        }

        private synchronized void sealNow() {
            if (sealed) {
                return;
            }
            Map<String, S> names = new LinkedHashMap<>();
            for (S s : states) {
                S before = names.put(String.valueOf(s), s);
                if (before != null) {
                    throw new IllegalStateException(name + ": two states print as '" + s + "' (" + before.getClass().getName()
                            + " and " + s.getClass().getName() + "). Saving and syncing tell states by name: give"
                            + " them a toString of their own");
                }
            }
            byName = names;
            sealed = true;
        }

        /** The state whose name ({@code String.valueOf}) is {@code name}, or null. */
        public S stateNamed(String name) {
            seal();
            return byName.get(name);
        }

        // --- subjects ---

        /**
         * The subject's instance of this machine; made the first time it's asked for, starting in
         * the initial state (or where its {@link Keeper} says it was).
         */
        public Instance<T, S, E> of(T subject) {
            if (subject == null) {
                throw new NullPointerException(name + ".of(null): a subject is something (an entity, an object of yours)");
            }
            seal();
            Instance<T, S, E> in;
            synchronized (this) {
                in = living.get(subject);
                if (in == null) {
                    in = new Instance<>(this, subject);
                    living.put(subject, in);
                }
            }
            in.start();
            return in;
        }

        /** The subject's instance if it has one; never makes one. */
        public synchronized Instance<T, S, E> peek(T subject) {
            return subject == null ? null : living.get(subject);
        }

        /** Whether the subject has an instance. */
        public synchronized boolean has(T subject) {
            return subject != null && living.containsKey(subject);
        }

        /** Forgets the subject: no hooks run. Asked for again, it starts fresh (or from its keeper). */
        public void forget(T subject) {
            Instance<T, S, E> gone;
            synchronized (this) {
                gone = living.remove(subject);
            }
            if (gone != null && TRACE) {
                Log.info("[Rosary] " + name + " " + subject + ": forgotten in " + gone.state);
            }
        }

        /** The subjects, in the order they appeared. */
        public synchronized List<T> subjects() {
            return List.copyOf(living.keySet());
        }

        /** How many subjects. */
        public synchronized int size() {
            return living.size();
        }

        /** {@code of(subject).fire(event)}. */
        public boolean fire(T subject, E event) {
            return of(subject).fire(event);
        }

        /** {@code of(subject).state()}. */
        public S state(T subject) {
            return of(subject).state();
        }

        /** Ticks every subject once, in the order they appeared. */
        public void tickAll() {
            tickAll(t -> true);
        }

        /** Forgets the subjects {@code keep} refuses (a removed entity, say), then ticks the rest once. */
        public void tickAll(Predicate<? super T> keep) {
            for (Instance<T, S, E> in : instances()) {
                if (keep.test(in.subject)) {
                    in.tick();
                } else {
                    forget(in.subject);
                }
            }
        }

        synchronized List<Instance<T, S, E>> instances() {
            return new ArrayList<>(living.values());
        }

        /**
         * The subject's instance, back where {@code memory} says. A state the machine doesn't know
         * (any more) starts it over in the initial state, saying so in the log.
         */
        public Instance<T, S, E> restore(T subject, Memory memory) {
            Instance<T, S, E> in = of(subject);
            in.restore(memory);
            return in;
        }

        /** Hands the subject's memory to the keeper ({@link #keptBy}). */
        public void keep(T subject) {
            Keeper<T> k = keeper;
            if (k == null) {
                throw new IllegalStateException(name + ".keep(...): the machine has no keeper. Give it one with"
                        + " keptBy(...), or Beads.saved(" + name + ") for entities and block entities");
            }
            Instance<T, S, E> in = peek(subject);
            if (in != null) {
                k.keep(subject, in.memory());
            }
        }

        /** {@link #keep} for every subject, in the order they appeared. */
        public void keepAll() {
            for (Instance<T, S, E> in : instances()) {
                keep(in.subject);
            }
        }

        @Override
        public String toString() {
            return name;
        }

        // --- the description, read (sealed: no more changes, so no locks) ---

        /** The state and the states around it, outermost first. Read only once sealed: kept, one list per state. */
        List<S> path(S state) {
            List<S> known = paths.get(state);
            if (known != null) {
                return known;
            }
            List<S> p = new ArrayList<>();
            for (S s = state; s != null; s = parents.get(s)) {
                p.add(s);
            }
            Collections.reverse(p); // outermost first
            known = List.copyOf(p);
            paths.putIfAbsent(state, known);
            return known;
        }

        private final Map<S, List<S>> paths = new java.util.concurrent.ConcurrentHashMap<>();

        List<Arc<T, S, E>> arcsFrom(S state) {
            return arcs.getOrDefault(state, List.of());
        }

        List<Arc<T, S, E>> anywhere() {
            return anywhere;
        }

        List<Arc<T, S, E>> timersOf(S state) {
            return timers.getOrDefault(state, List.of());
        }

        List<Hook<T, S, E>> entersOf(S state) {
            return enters.getOrDefault(state, List.of());
        }

        List<Hook<T, S, E>> exitsOf(S state) {
            return exits.getOrDefault(state, List.of());
        }

        List<Tick<T>> ticksOf(S state) {
            return ticking.getOrDefault(state, List.of());
        }

        List<Hook<T, S, E>> moveHooks() {
            return moves;
        }

        boolean knows(S state) {
            return byName.containsValue(state);
        }
    }

    /** A move being described: {@code when}, {@code doing}, then {@code to} or {@code stay}. */
    public static final class Arc<T, S, E> {
        private final Machine<T, S, E> machine;
        final S from;
        final E event;
        final long ticks;
        final ToLongFunction<? super T> ticksOf;
        final Kind kind;
        final List<Guard<T, S, E>> guards = new ArrayList<>();
        final List<Hook<T, S, E>> doings = new ArrayList<>();
        S to;
        boolean stays;
        private boolean done;

        Arc(Machine<T, S, E> machine, S from, E event, long ticks, ToLongFunction<? super T> ticksOf, Kind kind) {
            this.machine = machine;
            this.from = from;
            this.event = event;
            this.ticks = ticks;
            this.ticksOf = ticksOf;
            this.kind = kind;
        }

        /** Only if {@code guard} allows it (several guards: all of them). */
        public Arc<T, S, E> when(Guard<T, S, E> guard) {
            guards.add(Objects.requireNonNull(guard, machine.name + ": when(null)"));
            return this;
        }

        /** Runs on the move, after the states left and before those entered. */
        public Arc<T, S, E> doing(Hook<T, S, E> hook) {
            doings.add(Objects.requireNonNull(hook, machine.name + ": doing(null)"));
            return this;
        }

        /** Moves to {@code state}. Back to the machine, to describe more. */
        public Machine<T, S, E> to(S state) {
            if (done) {
                throw new IllegalStateException(machine.name + ": this move was already finished with to() or stay()");
            }
            to = machine.need(state, "to(state)");
            done = true;
            machine.add(this);
            return machine;
        }

        /**
         * Handles the event (its guards asked, its {@code doing} run) without leaving the state: no
         * hooks of leaving or entering, the time in it goes on. Not for timers.
         */
        public Machine<T, S, E> stay() {
            if (kind == Kind.TIMER) {
                throw new IllegalArgumentException(machine.name + ": after(" + from + ", ...).stay() would fire every"
                        + " tick from then on; a timed move goes somewhere (to(...)), or use whileIn for each tick");
            }
            if (done) {
                throw new IllegalStateException(machine.name + ": this move was already finished with to() or stay()");
            }
            stays = true;
            done = true;
            machine.add(this);
            return machine;
        }

        long due(T subject) {
            return ticksOf != null ? ticksOf.applyAsLong(subject) : ticks;
        }

        @Override
        public String toString() {
            String where = from == null ? "any state" : String.valueOf(from);
            String what = kind == Kind.TIMER ? "after " + (ticksOf != null ? "its ticks" : ticks + " ticks") : "on " + event;
            return where + " " + what + (stays ? " (stays)" : " -> " + to);
        }
    }

    // --- one subject's machine ----------------------------------------------------------------------

    /** One subject's run of a machine: where it is, how long it has been there, and what moves it. */
    public static final class Instance<T, S, E> {

        private final Machine<T, S, E> machine;
        final T subject;
        private S state;
        /** The states the subject is in, outermost first, and the ticks spent in each. */
        private List<S> path = List.of();
        private long[] ticks = new long[0];
        private boolean started;
        private boolean busy;
        private final ArrayDeque<Runnable> waiting = new ArrayDeque<>();
        private volatile long version;

        Instance(Machine<T, S, E> machine, T subject) {
            this.machine = machine;
            this.subject = subject;
        }

        public Machine<T, S, E> machine() {
            return machine;
        }

        public T subject() {
            return subject;
        }

        /** The state it's in (the innermost, with states inside states). */
        public synchronized S state() {
            start();
            return state;
        }

        /** Ticks spent in the state so far: 0 on arrival, 1 after the first tick there. */
        public synchronized long ticks() {
            start();
            return ticks[ticks.length - 1];
        }

        /** Ticks spent in {@code state} (the state, or one around it), or -1 when not in it. */
        public synchronized long ticksIn(S state) {
            start();
            int i = path.indexOf(state);
            return i < 0 ? -1 : ticks[i];
        }

        /** Whether it's in {@code state}: the state itself or one around it. */
        public synchronized boolean isIn(S state) {
            start();
            return path.contains(state);
        }

        /** Counts every move (starting and resuming too): bindings send what changed by it. */
        long version() {
            return version;
        }

        /** Where it is, to keep: see {@link Memory}. */
        public synchronized Memory memory() {
            start();
            List<Long> t = new ArrayList<>();
            for (int i = ticks.length - 1; i >= 0; i--) {
                t.add(ticks[i]);
            }
            return new Memory(String.valueOf(state), t);
        }

        // --- moving ---

        /**
         * Fires {@code event}: the first move that fits (from this state, then those around it,
         * then from any state) and that its guards allow happens. True if one did (or if it was
         * fired from this subject's own hook, and waits its turn).
         */
        public synchronized boolean fire(E event) {
            if (event == null) {
                throw new NullPointerException(machine.name + ": fire(null)");
            }
            start();
            if (busy) {
                waiting.add(() -> handle(event));
                return true;
            }
            return run(() -> handle(event));
        }

        /** One tick: {@code whileIn} hooks (outermost first), then the first timed move that's due. */
        public synchronized void tick() {
            start();
            if (busy) {
                throw new IllegalStateException(machine.name + " " + subject + ": tick() from inside its own hook. A"
                        + " subject is ticked once per tick by whoever owns it; fire an event instead");
            }
            run(this::step);
        }

        /** Puts it in {@code state} now, as a move (hooks run; {@link Kind#FORCED}). */
        public synchronized void set(S state) {
            S to = known(state, "set");
            start();
            if (busy) {
                waiting.add(() -> move(this.state, to, null, null, Kind.FORCED));
                return;
            }
            run(() -> {
                move(this.state, to, null, null, Kind.FORCED);
                return true;
            });
        }

        /** Back where {@code memory} says (entering hooks run, as {@link Kind#RESUME}). */
        public synchronized void restore(Memory memory) {
            Objects.requireNonNull(memory, machine.name + ": restore(null)");
            start();
            if (busy) {
                waiting.add(() -> resume(memory));
                return;
            }
            run(() -> {
                resume(memory);
                return true;
            });
        }

        private S known(S state, String what) {
            if (state == null || !machine.knows(state)) {
                throw new IllegalArgumentException(machine.name + ": " + what + "(" + state + "): not a state of this"
                        + " machine (it knows " + machine.states() + ")");
            }
            return state;
        }

        /** First use: enters the initial state, or resumes where the keeper says. */
        synchronized void start() {
            if (started) {
                return;
            }
            started = true;
            Keeper<T> k = machine.keeper();
            Memory m = k == null ? null : k.recall(subject);
            run(() -> {
                if (m != null) {
                    resume(m);
                } else {
                    enterFresh(machine.initial, Kind.START);
                }
                return true;
            });
        }

        @FunctionalInterface
        private interface Work {
            boolean get();
        }

        /** Runs {@code first}, then whatever its hooks fired meanwhile, to completion. */
        private boolean run(Work first) {
            busy = true;
            try {
                boolean result = first.get();
                int n = 0;
                while (!waiting.isEmpty()) {
                    if (++n > LOOP) {
                        waiting.clear();
                        throw new IllegalStateException(machine.name + " " + subject + ": " + LOOP + " events in a row,"
                                + " each fired by the hooks of the one before, and no end in sight (now in " + state
                                + "). Hooks firing events into each other in a circle; break it with a guard or a timer");
                    }
                    waiting.poll().run();
                }
                return result;
            } finally {
                busy = false;
                waiting.clear();
            }
        }

        private boolean handle(E event) {
            for (int level = path.size() - 1; level >= 0; level--) {
                S at = path.get(level);
                for (Arc<T, S, E> arc : machine.arcsFrom(at)) {
                    if (arc.event.equals(event) && take(arc, at, event)) {
                        return true;
                    }
                }
            }
            for (Arc<T, S, E> arc : machine.anywhere()) {
                if (arc.event.equals(event) && take(arc, state, event)) {
                    return true;
                }
            }
            if (TRACE) {
                Log.info("[Rosary] " + machine.name + " " + subject + ": " + event + " moved nothing in " + state
                        + " (no move on it from " + path + " or any state" + (anyMove(event) ? " that its guards allowed)" : ")"));
            }
            return false;
        }

        private boolean anyMove(E event) {
            for (S at : path) {
                for (Arc<T, S, E> arc : machine.arcsFrom(at)) {
                    if (arc.event.equals(event)) {
                        return true;
                    }
                }
            }
            return machine.anywhere().stream().anyMatch(a -> a.event.equals(event));
        }

        /** The arc, if its guards allow: moves (or stays). */
        private boolean take(Arc<T, S, E> arc, S source, E event) {
            Move<S, E> m = new Move<>(state, event, arc.stays ? state : arc.to, arc.kind, this);
            for (Guard<T, S, E> g : arc.guards) {
                boolean ok;
                try {
                    ok = g.allows(subject, m);
                } catch (RuntimeException e) {
                    throw fault("a guard of " + arc, e);
                }
                if (!ok) {
                    if (TRACE) {
                        Log.info("[Rosary] " + machine.name + " " + subject + ": a guard refused " + m);
                    }
                    return false;
                }
            }
            if (arc.stays) {
                for (Hook<T, S, E> h : arc.doings) {
                    call(h, m, "doing of", arc);
                }
                version++;
                if (TRACE) {
                    Log.info("[Rosary] " + machine.name + " " + subject + ": " + event + " handled, stays in " + state);
                }
                return true;
            }
            move(source, arc.to, event, arc, arc.kind);
            return true;
        }

        private boolean step() {
            for (int i = 0; i < ticks.length; i++) {
                ticks[i]++;
            }
            List<S> p = path;
            long[] t = ticks;
            for (int level = 0; level < p.size(); level++) {
                for (Tick<T> h : machine.ticksOf(p.get(level))) {
                    try {
                        h.tick(subject, t[level]);
                    } catch (RuntimeException e) {
                        throw fault("whileIn(" + p.get(level) + ")", e);
                    }
                }
            }
            // what the tick hooks fired comes first: a timer is for a state that's still there
            int n = 0;
            while (!waiting.isEmpty()) {
                if (++n > LOOP) {
                    throw new IllegalStateException(machine.name + " " + subject + ": " + LOOP + " events in one tick");
                }
                waiting.poll().run();
            }
            for (int level = path.size() - 1; level >= 0; level--) {
                S at = path.get(level);
                for (Arc<T, S, E> arc : machine.timersOf(at)) {
                    long due;
                    try {
                        due = arc.due(subject);
                    } catch (RuntimeException e) {
                        throw fault("the ticks of " + arc, e);
                    }
                    if (ticks[level] >= due && take(arc, at, null)) {
                        return true;
                    }
                }
            }
            return true;
        }

        /** A move from {@code source} (the state the move is declared on) to {@code to}. */
        private void move(S source, S to, E event, Arc<T, S, E> arc, Kind kind) {
            List<S> target = machine.path(to);
            // the deepest state kept: shared by source and target, unless the target is the source or
            // around it (then it's left and entered again)
            int keep = 0;
            List<S> from = machine.path(source);
            while (keep < from.size() && keep < target.size() && from.get(keep).equals(target.get(keep))) {
                keep++;
            }
            if (keep == target.size()) {
                keep--; // to the source itself, or a state around it: out of it and in again
            }
            Move<S, E> m = new Move<>(state, event, to, kind, this);
            for (int level = path.size() - 1; level >= keep; level--) {
                S leaving = path.get(level);
                for (Hook<T, S, E> h : machine.exitsOf(leaving)) {
                    call(h, m, "onExit", leaving);
                }
            }
            if (arc != null) {
                for (Hook<T, S, E> h : arc.doings) {
                    call(h, m, "doing of", arc);
                }
            }
            long[] t = new long[target.size()];
            System.arraycopy(ticks, 0, t, 0, Math.min(keep, ticks.length));
            state = to;
            path = List.copyOf(target);
            ticks = t;
            version++;
            if (TRACE) {
                Log.info("[Rosary] " + machine.name + " " + subject + ": " + m);
            }
            for (int level = keep; level < target.size(); level++) {
                S entering = target.get(level);
                for (Hook<T, S, E> h : machine.entersOf(entering)) {
                    call(h, m, "onEnter", entering);
                }
            }
            moved(m);
        }

        private void enterFresh(S to, Kind kind) {
            state = to;
            path = List.copyOf(machine.path(to));
            ticks = new long[path.size()];
            version++;
            Move<S, E> m = new Move<>(null, null, to, kind, this);
            if (TRACE) {
                Log.info("[Rosary] " + machine.name + " " + subject + ": " + m);
            }
            for (S entering : path) {
                for (Hook<T, S, E> h : machine.entersOf(entering)) {
                    call(h, m, "onEnter", entering);
                }
            }
            moved(m);
        }

        private void resume(Memory memory) {
            S to = machine.stateNamed(memory.state());
            if (to == null) {
                Log.warn("MiracleToolChain: " + machine.name + ": " + subject + " was kept in '" + memory.state()
                        + "', which isn't a state of the machine (any more: it knows " + machine.states()
                        + "). It starts over in " + machine.initial + ".");
                enterFresh(machine.initial, Kind.START);
                return;
            }
            state = to;
            path = List.copyOf(machine.path(to));
            ticks = new long[path.size()];
            List<Long> kept = memory.ticks();
            for (int i = 0; i < ticks.length && i < kept.size(); i++) {
                ticks[ticks.length - 1 - i] = Math.max(0, kept.get(i));
            }
            // a state around it that wasn't kept has been there at least as long
            for (int i = ticks.length - 2; i >= 0; i--) {
                if (ticks.length - 1 - i >= kept.size()) {
                    ticks[i] = ticks[i + 1];
                }
            }
            version++;
            Move<S, E> m = new Move<>(null, null, to, Kind.RESUME, this);
            if (TRACE) {
                Log.info("[Rosary] " + machine.name + " " + subject + ": " + m + " at " + memory);
            }
            for (S entering : path) {
                for (Hook<T, S, E> h : machine.entersOf(entering)) {
                    call(h, m, "onEnter", entering);
                }
            }
            moved(m);
        }

        private void moved(Move<S, E> m) {
            for (Hook<T, S, E> h : machine.moveHooks()) {
                call(h, m, "onMove", null);
            }
            for (Hook<T, S, E> h : machine.watchers) {
                call(h, m, "a binding", null);
            }
        }

        /** Runs a hook; what it was ({@code kind}, of {@code of}) is only put into words if it throws. */
        private void call(Hook<T, S, E> h, Move<S, E> m, String kind, Object of) {
            try {
                h.run(subject, m);
            } catch (RuntimeException e) {
                String what = of == null ? kind : kind.startsWith("on") ? kind + "(" + of + ")" : kind + " " + of;
                throw fault(what + " on " + m, e);
            }
        }

        private RuntimeException fault(String what, RuntimeException e) {
            if (e instanceof Fault) {
                return e;
            }
            return new Fault(machine.name + " " + subject + ": " + what + " threw " + e + " (now in " + state + ")", e);
        }

        @Override
        public synchronized String toString() {
            return machine.name + " " + subject + " in " + state + " for " + (ticks.length == 0 ? 0 : ticks[ticks.length - 1]);
        }
    }

    /** A hook, a guard or a timer's ticks threw: says which, of which machine and subject, and where it stands. */
    public static final class Fault extends RuntimeException {
        Fault(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
