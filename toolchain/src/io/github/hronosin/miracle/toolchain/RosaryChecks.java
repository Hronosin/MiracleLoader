package io.github.hronosin.miracle.toolchain;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

/** The Rosary's checks, for {@link SelfTest}: state machines, with no game anywhere. */
final class RosaryChecks {

    private RosaryChecks() {
    }

    enum Phase { READY, ACTIVE, COOLDOWN }

    enum Cue { CAST, CANCEL, PING }

    /** A subject of no game: a name and a counter. */
    static final class Pilgrim {
        final String name;
        int count;

        Pilgrim(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    static void run(BiConsumer<String, Boolean> check, BiPredicate<Runnable, String> throwsWith) {
        List<String> log = new ArrayList<>();
        Rosary.Machine<Pilgrim, Phase, Cue> buff = Rosary.machine("test:buff", Pilgrim.class, Phase.READY, Cue.class)
                .on(Phase.READY, Cue.CAST).when((p, m) -> p.count >= 0).to(Phase.ACTIVE)
                .on(Phase.ACTIVE, Cue.CANCEL).doing((p, m) -> log.add("doing " + m)).to(Phase.COOLDOWN)
                .after(Phase.ACTIVE, 3).to(Phase.COOLDOWN)
                .after(Phase.COOLDOWN, 2).to(Phase.READY)
                .onEnter(Phase.READY, (p, m) -> log.add("enter READY " + m.kind()))
                .onEnter(Phase.ACTIVE, (p, m) -> log.add("enter ACTIVE"))
                .onExit(Phase.ACTIVE, (p, m) -> log.add("exit ACTIVE"))
                .onEnter(Phase.COOLDOWN, (p, m) -> log.add("enter COOLDOWN"))
                .whileIn(Phase.ACTIVE, (p, t) -> log.add("tick " + t))
                .onMove((p, m) -> log.add("moved " + m));
        Pilgrim a = new Pilgrim("a");
        Rosary.Instance<Pilgrim, Phase, Cue> in = buff.of(a);
        check.accept("rosary: a subject starts in the initial state, its entering hooks run as START",
                in.state() == Phase.READY && in.ticks() == 0 && log.equals(List.of("enter READY START", "moved starts in READY")));
        log.clear();
        check.accept("rosary: an event with no move from the state moves nothing", !in.fire(Cue.CANCEL) && in.state() == Phase.READY
                && log.isEmpty());
        check.accept("rosary: an event moves, leaving and entering in order, then onMove",
                in.fire(Cue.CAST) && in.state() == Phase.ACTIVE && log.equals(List.of("enter ACTIVE", "moved READY -> ACTIVE on CAST")));
        log.clear();
        in.tick();
        in.tick();
        boolean notYet = in.state() == Phase.ACTIVE && in.ticks() == 2;
        in.tick();
        check.accept("rosary: after(ACTIVE, 3) moves on the third tick, whileIn running on each of the three",
                notYet && in.state() == Phase.COOLDOWN && in.ticks() == 0
                        && log.equals(List.of("tick 1", "tick 2", "tick 3", "exit ACTIVE", "enter COOLDOWN", "moved ACTIVE -> COOLDOWN (time)")));
        in.tick();
        in.tick();
        check.accept("rosary: and the next timer from there", in.state() == Phase.READY);
        in.fire(Cue.CAST);
        log.clear();
        in.fire(Cue.CANCEL);
        check.accept("rosary: a move's own hook runs after leaving and before entering",
                log.equals(List.of("exit ACTIVE", "doing ACTIVE -> COOLDOWN on CANCEL", "enter COOLDOWN", "moved ACTIVE -> COOLDOWN on CANCEL")));

        // guards: refused, the next that fits; a refused timer is tried again each tick
        boolean[] open = {false};
        Rosary.Machine<Pilgrim, String, String> door = Rosary.<Pilgrim, String, String>machine("test:door", "closed")
                .on("closed", "push").when((p, m) -> open[0]).to("open")
                .on("closed", "push").to("rattling")
                .on("rattling", "push").to("closed")
                .after("open", p -> p.count).when((p, m) -> open[0]).to("closed");
        Pilgrim d = new Pilgrim("d");
        check.accept("rosary: a guard refuses, and the next move that fits is taken", door.fire(d, "push")
                && door.state(d).equals("rattling"));
        door.fire(d, "push");
        open[0] = true;
        d.count = 2;
        check.accept("rosary: the guard allows it now", door.fire(d, "push") && door.state(d).equals("open"));
        open[0] = false;
        Rosary.Instance<Pilgrim, String, String> di = door.of(d);
        di.tick();
        di.tick();
        di.tick();
        boolean held = di.state().equals("open") && di.ticks() == 3;
        open[0] = true;
        di.tick();
        check.accept("rosary: a timer its guard refuses is tried again each tick; its ticks asked of the subject",
                held && di.state().equals("closed"));

        // from any state; a state's own move first
        Rosary.Machine<Pilgrim, String, String> any = Rosary.<Pilgrim, String, String>machine("test:any", "idle")
                .onAny("reset").to("idle")
                .on("idle", "go").to("busy")
                .on("busy", "reset").to("done");
        Pilgrim y = new Pilgrim("y");
        any.fire(y, "go");
        any.fire(y, "reset");
        boolean own = any.state(y).equals("done");
        check.accept("rosary: onAny moves from whatever state, after the state's own moves", own
                && any.fire(y, "reset") && any.state(y).equals("idle"));

        // stay: handled, no leaving, time goes on
        log.clear();
        Rosary.Machine<Pilgrim, String, String> stay = Rosary.<Pilgrim, String, String>machine("test:stay", "on")
                .on("on", "poke").doing((p, m) -> p.count++).stay()
                .onExit("on", (p, m) -> log.add("exit"))
                .onEnter("on", (p, m) -> log.add("enter"));
        Pilgrim s = new Pilgrim("s");
        stay.of(s).tick();
        log.clear();
        check.accept("rosary: stay() handles the event without leaving, and the time in the state goes on",
                stay.fire(s, "poke") && s.count == 1 && log.isEmpty() && stay.of(s).ticks() == 1);

        // a move to the same state leaves it and enters it again, from zero
        Rosary.Machine<Pilgrim, String, String> again = Rosary.<Pilgrim, String, String>machine("test:again", "on")
                .on("on", "redo").to("on")
                .onExit("on", (p, m) -> log.add("exit"))
                .onEnter("on", (p, m) -> log.add("enter"));
        Pilgrim r = new Pilgrim("r");
        again.of(r).tick();
        log.clear();
        again.fire(r, "redo");
        check.accept("rosary: a move to the same state leaves and enters it again, its time from zero",
                log.equals(List.of("exit", "enter")) && again.of(r).ticks() == 0);

        // states inside states
        log.clear();
        Rosary.Machine<Pilgrim, String, String> fight = Rosary.<Pilgrim, String, String>machine("test:fight", "calm")
                .within("combat", "attack", "defend")
                .on("calm", "threat").to("attack")
                .on("attack", "hit").to("defend")
                .on("defend", "hit").to("attack")
                .on("combat", "flee").to("calm")
                .after("combat", 10).to("calm")
                .onEnter("combat", (p, m) -> log.add("enter combat"))
                .onExit("combat", (p, m) -> log.add("exit combat"))
                .onEnter("attack", (p, m) -> log.add("enter attack"))
                .onExit("attack", (p, m) -> log.add("exit attack"))
                .onEnter("defend", (p, m) -> log.add("enter defend"))
                .onExit("defend", (p, m) -> log.add("exit defend"))
                .whileIn("combat", (p, t) -> log.add("combat " + t))
                .whileIn("attack", (p, t) -> log.add("attack " + t));
        Pilgrim f = new Pilgrim("f");
        Rosary.Instance<Pilgrim, String, String> fi = fight.of(f);
        fi.fire("threat");
        check.accept("rosary: entering a state inside another enters the outer one first",
                log.equals(List.of("enter combat", "enter attack")) && fi.isIn("combat") && fi.isIn("attack") && !fi.isIn("calm"));
        log.clear();
        fi.tick();
        check.accept("rosary: the outer state's whileIn runs before the inner one's", log.equals(List.of("combat 1", "attack 1")));
        fi.tick();
        log.clear();
        fi.fire("hit");
        check.accept("rosary: a move between two states inside one leaves the outer one alone, and its time goes on",
                log.equals(List.of("exit attack", "enter defend")) && fi.ticksIn("combat") == 2 && fi.ticks() == 0);
        log.clear();
        check.accept("rosary: an event the inner state doesn't handle goes to the outer one, leaving inner first",
                fi.fire("flee") && fi.state().equals("calm") && log.equals(List.of("exit defend", "exit combat")));
        fi.fire("threat");
        for (int i = 0; i < 9; i++) {
            fi.tick();
            if (i % 3 == 0) {
                fi.fire("hit");
            }
        }
        boolean still = fi.isIn("combat");
        fi.tick();
        check.accept("rosary: the outer state's timer counts from entering it, through moves inside", still
                && fi.state().equals("calm") && fi.ticksIn("combat") == -1);
        check.accept("rosary: a state inside itself, by a circle, is refused", throwsWith.test(() ->
                Rosary.<Pilgrim, String, String>machine("test:circle", "a").within("a", "b").within("b", "a"), "makes a circle"));
        check.accept("rosary: a state with two parents is refused", throwsWith.test(() ->
                Rosary.<Pilgrim, String, String>machine("test:two", "a").within("p", "a").within("q", "a"), "has one parent"));

        // events fired by hooks wait for the move under way
        log.clear();
        Rosary.Machine<Pilgrim, String, String> chain = Rosary.<Pilgrim, String, String>machine("test:chain", "one")
                .on("one", "next").to("two")
                .on("two", "next").to("three")
                .onEnter("two", (p, m) -> {
                    chain().fire(p, "next");
                    log.add("entered two");
                })
                .onEnter("three", (p, m) -> log.add("entered three"));
        CHAIN = chain;
        Pilgrim c = new Pilgrim("c");
        chain.fire(c, "next");
        check.accept("rosary: an event fired from a hook waits until the move under way is done",
                log.equals(List.of("entered two", "entered three")) && chain.state(c).equals("three"));
        Rosary.Machine<Pilgrim, String, String> loop = Rosary.<Pilgrim, String, String>machine("test:loop", "ping")
                .on("ping", "go").to("pong")
                .on("pong", "go").to("ping")
                .onEnter("ping", (p, m) -> LOOP.fire(p, "go"))
                .onEnter("pong", (p, m) -> LOOP.fire(p, "go"));
        LOOP = loop;
        check.accept("rosary: hooks firing into each other forever are stopped, saying so",
                throwsWith.test(() -> loop.of(new Pilgrim("l")), "in a circle"));
        Rosary.Machine<Pilgrim, String, String> selfTick = Rosary.<Pilgrim, String, String>machine("test:selftick", "x")
                .whileIn("x", (p, t) -> SELF.of(p).tick());
        SELF = selfTick;
        check.accept("rosary: ticking a subject from its own hook is refused", throwsWith.test(() ->
                selfTick.of(new Pilgrim("t")).tick(), "tick() from inside its own hook"));

        // subjects
        Rosary.Machine<Pilgrim, String, String> many = Rosary.<Pilgrim, String, String>machine("test:many", "a")
                .after("a", 1).to("b");
        Pilgrim p1 = new Pilgrim("p1");
        Pilgrim p2 = new Pilgrim("p2");
        Pilgrim p3 = new Pilgrim("p3");
        many.of(p3);
        many.of(p1);
        many.of(p2);
        List<String> order = new ArrayList<>();
        many.watchers.add((p, m) -> order.add(p.name));
        many.tickAll(p -> p != p1);
        check.accept("rosary: subjects are ticked in the order they appeared; those refused are forgotten",
                order.equals(List.of("p3", "p2")) && many.subjects().equals(List.of(p3, p2)) && !many.has(p1));
        check.accept("rosary: each subject has its own state", many.state(p3).equals("b") && many.of(p1).state().equals("a"));
        check.accept("rosary: describing a machine after it went to work is refused", throwsWith.test(() ->
                many.on("a", "x").to("c"), "after the machine went to work"));
        check.accept("rosary: two machines of one name are refused", throwsWith.test(() ->
                Rosary.machine("test:many", "a"), "Two state machines are named 'test:many'"));
        check.accept("rosary: a timer of no ticks is refused", throwsWith.test(() ->
                Rosary.<Pilgrim, String, String>machine("test:zero", "a").after("a", 0), "1 tick or more"));
        check.accept("rosary: set() to a state the machine doesn't know is refused, naming those it does",
                throwsWith.test(() -> many.of(p2).set("zz"), "it knows [a, b]"));
        Rosary.Machine<Pilgrim, Object, String> twins = Rosary.<Pilgrim, Object, String>machine("test:twins", "1")
                .on("1", "x").to(1);
        check.accept("rosary: two states that print the same are refused when it goes to work",
                throwsWith.test(() -> twins.of(new Pilgrim("w")), "two states print as '1'"));
        Rosary.Machine<Pilgrim, String, String> broken = Rosary.<Pilgrim, String, String>machine("test:broken", "a")
                .on("a", "x").to("b")
                .onEnter("b", (p, m) -> {
                    throw new IllegalStateException("no holy water");
                });
        check.accept("rosary: a hook that throws is named, with the machine, the subject and the move",
                throwsWith.test(() -> broken.fire(new Pilgrim("h"), "x"),
                        "test:broken h: onEnter(b) on a -> b on x threw java.lang.IllegalStateException: no holy water"));

        // memory
        Pilgrim m1 = new Pilgrim("m1");
        Rosary.Instance<Pilgrim, String, String> mi = fight.of(m1);
        mi.fire("threat");
        mi.tick();
        mi.tick();
        mi.fire("hit");
        mi.tick();
        Rosary.Memory mem = mi.memory();
        check.accept("rosary: a memory is the state and its ticks, then those around it, as text and back",
                mem.toString().equals("defend@1,3") && Rosary.Memory.parse(mem.toString()).equals(mem));
        log.clear();
        Pilgrim m2 = new Pilgrim("m2");
        Rosary.Instance<Pilgrim, String, String> back = fight.restore(m2, Rosary.Memory.parse("defend@1,3"));
        check.accept("rosary: restored where it was, the entering hooks run again (outer first)",
                back.state().equals("defend") && back.ticks() == 1 && back.ticksIn("combat") == 3
                        && log.subList(log.size() - 2, log.size()).equals(List.of("enter combat", "enter defend")));
        Pilgrim m3 = new Pilgrim("m3");
        fight.restore(m3, Rosary.Memory.parse("gone@5"));
        check.accept("rosary: kept in a state the machine no longer has, it starts over", fight.state(m3).equals("calm"));
        check.accept("rosary: a memory that isn't one is refused", throwsWith.test(() -> Rosary.Memory.parse("nothing"),
                "isn't a state machine's memory"));
        List<String> kept = new ArrayList<>();
        Rosary.Machine<Pilgrim, Phase, Cue> keptOne = Rosary.machine("test:kept", Pilgrim.class, Phase.READY, Cue.class)
                .on(Phase.READY, Cue.CAST).to(Phase.ACTIVE)
                .onEnter(Phase.ACTIVE, (p, m) -> kept.add("enter " + m.kind()))
                .keptBy(new Rosary.Keeper<>() {
                    @Override
                    public Rosary.Memory recall(Pilgrim p) {
                        return p.name.equals("old") ? new Rosary.Memory("ACTIVE", 40) : null;
                    }

                    @Override
                    public void keep(Pilgrim p, Rosary.Memory memory) {
                        kept.add(p + "=" + memory);
                    }
                });
        Pilgrim old = new Pilgrim("old");
        check.accept("rosary: a keeper's memory is where a subject starts, resuming", keptOne.state(old) == Phase.ACTIVE
                && keptOne.of(old).ticks() == 40 && kept.equals(List.of("enter RESUME")) && keptOne.state(new Pilgrim("new")) == Phase.READY);
        keptOne.keepAll();
        check.accept("rosary: keepAll hands every subject's memory to the keeper, in order",
                kept.subList(1, kept.size()).equals(List.of("old=ACTIVE@40", "new=READY@0")));

        // threads: one subject, many threads, nothing lost
        Rosary.Machine<Pilgrim, String, String> count = Rosary.<Pilgrim, String, String>machine("test:count", "on")
                .on("on", "inc").doing((p, m) -> p.count++).stay();
        Pilgrim shared = new Pilgrim("shared");
        Thread[] ts = new Thread[8];
        for (int i = 0; i < ts.length; i++) {
            ts[i] = new Thread(() -> {
                for (int k = 0; k < 2000; k++) {
                    count.fire(shared, "inc");
                    count.of(shared).tick();
                }
            });
            ts[i].start();
        }
        for (Thread t : ts) {
            try {
                t.join();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }
        check.accept("rosary: eight threads at one subject: every event and tick counted", shared.count == 16000
                && count.of(shared).ticks() == 16000 && count.size() == 1);
    }

    private static Rosary.Machine<Pilgrim, String, String> CHAIN;
    private static Rosary.Machine<Pilgrim, String, String> LOOP;
    private static Rosary.Machine<Pilgrim, String, String> SELF;

    private static Rosary.Machine<Pilgrim, String, String> chain() {
        return CHAIN;
    }
}
