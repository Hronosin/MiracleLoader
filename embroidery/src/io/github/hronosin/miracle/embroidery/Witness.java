package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.Log;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.LongSupplier;

/**
 * Embroidery's witness: one line per event fired, for whoever ports a Fabric mod and finds that
 * something doesn't happen. Which event, with what, how many listened, what each answered (or
 * threw), who stopped it and what came back. Asked for with {@code -Dmiracle.witness=...} or
 * {@code MIRACLE_WITNESS=...} (plainly, {@code -Dmiracle.eventLog} or {@code MIRACLE_EVENT_LOG}): {@code 1} (or {@code all}) for every event, or names, comma
 * separated: a holder ({@code ServerTickEvents}), a listener interface ({@code UseBlockCallback}),
 * an event ({@code ServerTickEvents.END_SERVER_TICK}). Off, nothing is wrapped: an event's invoker
 * is the one its factory made. On, the invoker and its listeners are wrapped in proxies that only
 * watch: the same listeners are called in the same order with the same arguments, and the same
 * answers and the same exceptions come back. An event heard more than {@value #SHOWN} times a
 * second (ticks, frames) is folded, unless it was named: past those, one line saying how often it
 * fired that second, then {@value #SHOWN} lines and that one each ten seconds.
 */
public final class Witness {

    /** Lines a second an event gets in full before the rest are folded (unless it was named). */
    static final int SHOWN = 3;
    /** How long an argument may be in a line. */
    private static final int CUT = 80;

    /** What was asked for; null when the witness is off. */
    private static volatile Spec spec = Spec.parse(asked());
    private static volatile LongSupplier clock = System::currentTimeMillis;

    /** The switch: the properties first, then the environment; each under its name and its plain one. */
    static String asked() {
        for (String v : new String[] {System.getProperty("miracle.witness"), System.getProperty("miracle.eventLog"),
                System.getenv("MIRACLE_WITNESS"), System.getenv("MIRACLE_EVENT_LOG")}) {
            if (v != null) {
                return v;
            }
        }
        return null;
    }
    private static volatile boolean ownClock;
    private static final ConcurrentLinkedQueue<Seen> FOLDING = new ConcurrentLinkedQueue<>();
    private static final ThreadLocal<ArrayDeque<Firing>> FIRING = ThreadLocal.withInitial(ArrayDeque::new);
    private static boolean told;
    private static Thread sweeper;

    private Witness() {
    }

    /** What an event made now needs to be watched; null (and nothing else done) while the witness is off. */
    static Seen seen(Event<?> event, Class<?> type) {
        Spec s = spec;
        if (s == null || !type.isInterface()) {
            return null;
        }
        Class<?> creator = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE).walk(frames -> frames
                .map(StackWalker.StackFrame::getDeclaringClass)
                .filter(c -> c != Witness.class && c != Seen.class && c != Woven.class && c != EventFactory.class)
                .findFirst().orElse(null));
        return new Seen(event, type, creator);
    }

    /** For the self-test: the switch as {@code miracle.witness} would say it (null: off). */
    static void configure(String said) {
        spec = Spec.parse(said);
    }

    /** For the self-test: the time folding goes by, and no sweeper of its own. */
    static void clock(LongSupplier now) {
        ownClock = true;
        clock = now;
    }

    /** Folded lines for every event whose span is over. */
    static void flush() {
        long now = clock.getAsLong();
        for (Seen s : FOLDING) {
            s.flush(now, false);
        }
    }

    private static synchronized void tell(Spec s) {
        if (!told) {
            told = true;
            Log.info("[Witness] on: " + (s.all ? "every event" : "events of " + String.join(", ", s.names))
                    + "; an event heard more than " + SHOWN + " times a second is folded unless named");
        }
    }

    private static synchronized void sweep(Seen s) {
        if (!FOLDING.contains(s)) {
            FOLDING.add(s);
        }
        if (sweeper == null && !ownClock) {
            sweeper = Thread.ofPlatform().daemon().name("Miracle Witness").start(() -> {
                while (true) {
                    try {
                        Thread.sleep(1000);
                    } catch (InterruptedException e) {
                        return;
                    }
                    flush();
                }
            });
        }
    }

    /** What the switch says: every event, or those named. */
    private record Spec(boolean all, Set<String> names) {

        static Spec parse(String said) {
            if (said == null) {
                return null;
            }
            String s = said.strip();
            switch (s.toLowerCase(Locale.ROOT)) {
                case "", "0", "false", "off", "no" -> {
                    return null;
                }
                case "1", "true", "on", "yes", "all", "*" -> {
                    return new Spec(true, Set.of());
                }
                default -> {
                }
            }
            Set<String> names = new LinkedHashSet<>();
            boolean all = false;
            for (String n : s.split("[,\\s]+")) {
                if (n.equals("all") || n.equals("*")) {
                    all = true;
                } else if (!n.isEmpty()) {
                    names.add(n);
                }
            }
            return new Spec(all, Set.copyOf(names));
        }
    }

    /** One event as the witness sees it: its name, what was asked for of it, and its count this span. */
    static final class Seen {

        private final Event<?> event;
        private final Class<?> type;
        private final Method method;
        private final List<Class<?>> holders = new ArrayList<>();
        private volatile String name;
        private volatile Spec namedFor;
        private boolean namedWas;
        private long began = Long.MIN_VALUE / 2;     // when the span counted began; long ago if none
        private long span = 1000;
        private int heard;
        private int folded;
        private int listenersThen;

        private Seen(Event<?> event, Class<?> type, Class<?> creator) {
            this.event = event;
            this.type = type;
            Method single = null;
            for (Method m : type.getMethods()) {
                if (Modifier.isAbstract(m.getModifiers())) {
                    single = single == null ? m : single;
                }
            }
            this.method = single;
            if (creator != null) {
                holders.add(creator);
            }
            holders.add(type);
            if (type.getEnclosingClass() != null) {
                holders.add(type.getEnclosingClass());
            }
        }

        /** Whether the switch, as it says now, could mean this event: decided as the invoker is made. */
        boolean watching() {
            Spec s = spec;
            if (s == null) {
                return false;
            }
            if (s.all) {
                return true;
            }
            for (String n : s.names) {
                int dot = n.lastIndexOf('.');
                for (Class<?> c : holders) {
                    if (named(c, n) || dot > 0 && named(c, n.substring(0, dot))) {
                        return true;
                    }
                }
            }
            return false;
        }

        /** Whether this event was named itself (as a class of its, or by its field): then nothing is folded. */
        private boolean named(Spec s) {
            if (namedFor != s) {
                namedWas = names(s);
                namedFor = s;
            }
            return namedWas;
        }

        private boolean names(Spec s) {
            for (String n : s.names) {
                for (Class<?> c : holders) {
                    if (named(c, n)) {
                        return true;
                    }
                }
                if (n.equals(name()) || n.endsWith("." + name()) && fieldOf(n)) {
                    return true;
                }
            }
            return false;
        }

        private boolean fieldOf(String n) {
            for (Class<?> c : holders) {
                if (n.equals(c.getName().replace('$', '.') + name().substring(name().lastIndexOf('.')))) {
                    return true;
                }
            }
            return false;
        }

        private static boolean named(Class<?> c, String n) {
            if (n.equals(c.getName()) || n.equals(c.getName().replace('$', '.')) || n.equals(c.getSimpleName()) || n.equals(nested(c))) {
                return true;
            }
            Class<?> top = c;
            while (top.getEnclosingClass() != null) {
                top = top.getEnclosingClass();
            }
            return top != c && (n.equals(top.getSimpleName()) || n.equals(top.getName()));
        }

        /** The event's name: the static field holding it, found the first time it's needed; else its listener interface's. */
        String name() {
            String n = name;
            if (n == null) {
                n = nested(type);
                search:
                for (Class<?> c : holders) {
                    for (Field f : c.getDeclaredFields()) {
                        if (Modifier.isStatic(f.getModifiers()) && Event.class.isAssignableFrom(f.getType()) && f.trySetAccessible()) {
                            try {
                                if (f.get(null) == event) {
                                    n = nested(c) + "." + f.getName();
                                    break search;
                                }
                            } catch (IllegalAccessException | RuntimeException | LinkageError e) {
                                // not this one
                            }
                        }
                    }
                }
                name = n;
            }
            return n;
        }

        /** A listener, wrapped to say to the firing in progress that it was asked and what it answered. */
        @SuppressWarnings("unchecked")
        <T> T seat(T listener, int index) {
            return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, m, args) -> {
                if (m.getDeclaringClass() == Object.class) {
                    return object(proxy, listener, m, args);
                }
                Firing f = FIRING.get().peek();
                Firing mine = f != null && f.seen == this ? f : null;
                try {
                    Object got = call(m, listener, args);
                    if (mine != null) {
                        mine.asked.add(new Answer(index, listener, got, null));
                    }
                    return got;
                } catch (Throwable t) {
                    if (mine != null) {
                        mine.asked.add(new Answer(index, listener, null, t));
                    }
                    throw t;
                }
            });
        }

        /** The invoker, wrapped to open a firing, let it run, and say what happened. */
        @SuppressWarnings("unchecked")
        <T> T watch(T invoker, int listeners) {
            tell(spec);
            return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, m, args) -> {
                if (m.getDeclaringClass() == Object.class) {
                    return object(proxy, invoker, m, args);
                }
                Spec s = spec;
                if (s == null || !s.all && !named(s)) {
                    return call(m, invoker, args);
                }
                boolean shown = !s.all || named(s) || shown(listeners);
                String with = shown ? with(m, args) : null;      // as they were asked, before a listener changes them
                Firing f = new Firing(this);
                ArrayDeque<Firing> stack = FIRING.get();
                stack.push(f);
                Object got;
                try {
                    got = call(m, invoker, args);
                } catch (Throwable t) {
                    stack.pop();
                    Log.info(line(f, with != null ? with : with(m, args), m, listeners, null, t));
                    throw t;
                }
                stack.pop();
                if (shown) {
                    Log.info(line(f, with, m, listeners, got, null));
                }
                return got;
            });
        }

        /** Whether this firing gets its line: the first few of a span do, the rest are counted. */
        private synchronized boolean shown(int listeners) {
            flush(clock.getAsLong(), true);
            listenersThen = listeners;
            if (++heard > SHOWN) {
                folded++;
                sweep(this);
                return false;
            }
            return true;
        }

        private String with(Method m, Object[] args) {
            StringBuilder b = new StringBuilder(name());
            if (method != null && !m.equals(method)) {
                b.append('.').append(m.getName());
            }
            b.append('(');
            for (int i = 0; args != null && i < args.length; i++) {
                b.append(i == 0 ? "" : ", ").append(brief(args[i]));
            }
            return b.append(')').toString();
        }

        /** The span's folded firings in one line, once it's over; a new span begun if {@code firing}. */
        synchronized void flush(long now, boolean firing) {
            if (now - began < span) {
                return;
            }
            if (folded > 0) {
                Log.info("[Witness] " + name() + " fired " + heard + " times in the last " + (span == 1000 ? "second" : span / 1000 + " seconds")
                        + " (" + SHOWN + " shown, " + folded + " folded), " + listenersThen + " listener(s)");
                span = 10_000;                                  // once folded, a line each ten seconds is enough
            }
            folded = 0;
            heard = 0;
            began = firing ? now : Long.MIN_VALUE / 2;
        }

        private String line(Firing f, String with, Method m, int listeners, Object got, Throwable thrown) {
            StringBuilder b = new StringBuilder("[Witness] ").append(with);
            b.append(' ').append(listeners).append(listeners == 1 ? " listener" : " listeners");
            boolean voids = m.getReturnType() == void.class;
            if (!f.asked.isEmpty()) {
                b.append(": ");
                for (int i = 0; i < f.asked.size(); i++) {
                    Answer a = f.asked.get(i);
                    b.append(i == 0 ? "" : ", ").append('#').append(a.index).append(' ').append(listener(a.listener));
                    if (a.thrown != null) {
                        b.append(" threw ").append(thrown(a.thrown));
                    } else if (!voids) {
                        b.append(" -> ").append(brief(a.got));
                    }
                }
            }
            int skipped = listeners - f.asked.size();
            if (skipped > 0 && !f.asked.isEmpty() && thrown == null) {
                Answer last = f.asked.getLast();
                b.append("; stopped by #").append(last.index).append(", ").append(skipped).append(" not asked");
            }
            if (thrown != null) {
                Answer by = null;
                for (Answer a : f.asked) {
                    if (a.thrown == thrown) {
                        by = a;
                    }
                }
                b.append(" => threw ").append(thrown(thrown)).append(by == null ? " (the invoker's own)" : " (from #" + by.index + ", rethrown)");
            } else {
                b.append(" => ").append(voids ? "done" : brief(got));
            }
            return b.toString();
        }
    }

    /** One firing in progress: the listeners asked so far, by the event they belong to. */
    private static final class Firing {
        final Seen seen;
        final List<Answer> asked = new ArrayList<>(4);

        Firing(Seen seen) {
            this.seen = seen;
        }
    }

    private record Answer(int index, Object listener, Object got, Throwable thrown) {
    }

    /** {@code m} on {@code target}, its exception passed on as itself. */
    private static Object call(Method m, Object target, Object[] args) throws Throwable {
        try {
            m.trySetAccessible();
            return m.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    /** equals, hashCode and toString: the wrapper's identity, the wrapped one's words. */
    private static Object object(Object proxy, Object wrapped, Method m, Object[] args) throws Throwable {
        return switch (m.getName()) {
            case "equals" -> proxy == args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            default -> call(m, wrapped, args);
        };
    }

    /** A listener as a person looking for its mod wants it: its class, a lambda by the class it was written in. */
    static String listener(Object l) {
        String n = l.getClass().getName();
        int lambda = n.indexOf("$$Lambda");
        if (lambda > 0) {
            return n.substring(0, lambda) + " (lambda)";
        }
        if (Proxy.isProxyClass(l.getClass())) {
            return "a proxy, " + cut(String.valueOf(l));
        }
        return n;
    }

    private static String thrown(Throwable t) {
        return t.getClass().getName() + (t.getMessage() == null ? "" : ": " + cut(t.getMessage()));
    }

    /** An argument or an answer, short: the game's players and levels by name, the rest as they say, cut. */
    static String brief(Object o) {
        if (o == null) {
            return "null";
        }
        try {
            if (o instanceof CharSequence s) {
                return '"' + cut(s.toString()) + '"';
            }
            if (o instanceof Enum<?> e) {
                return e.name();
            }
            if (o.getClass().isArray()) {
                return o.getClass().getComponentType().getSimpleName() + "[" + java.lang.reflect.Array.getLength(o) + "]";
            }
            if (o.getClass().getName().startsWith("net.minecraft.")) {
                String g = Game.brief(o);
                if (g != null) {
                    return g;
                }
            }
            if (o instanceof Record && o.getClass().getRecordComponents().length == 0) {
                return o.getClass().getSimpleName();                    // InteractionResult's Pass, not Pass[]
            }
            String n = o.getClass().getName();
            if (n.contains("$$Lambda")) {
                return listener(o);
            }
            return cut(String.valueOf(o));
        } catch (RuntimeException | LinkageError e) {
            return o.getClass().getSimpleName();
        }
    }

    private static String cut(String s) {
        String one = s.replace('\n', ' ');
        return one.length() <= CUT ? one : one.substring(0, CUT - 3) + "...";
    }

    /** A class's name without its package, nested ones with dots: {@code ServerTickEvents.EndTick}. */
    static String nested(Class<?> c) {
        String n = c.getName();
        return n.substring(n.lastIndexOf('.') + 1).replace('$', '.');
    }

    /** The game's things by name; only loaded once an argument is one of the game's. No client classes here. */
    private static final class Game {

        static String brief(Object o) {
            if (o instanceof net.minecraft.world.entity.Entity e) {
                return o.getClass().getSimpleName() + " '" + e.getName().getString() + "'";
            }
            if (o instanceof net.minecraft.world.level.Level l) {
                return o.getClass().getSimpleName() + " " + l.dimension().identifier();
            }
            if (o instanceof net.minecraft.server.MinecraftServer) {
                return o.getClass().getSimpleName();
            }
            return null;
        }
    }
}
