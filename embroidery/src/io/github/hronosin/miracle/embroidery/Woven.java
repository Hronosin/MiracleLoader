package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.event.Event;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * An event, as Embroidery weaves it: listeners kept by phase, and the invoker made again from all
 * of them, in order, each time one comes. Phases go as {@link #addPhaseOrdering} says, the rest in
 * the order they were first named; a cycle (which Fabric refuses to order) is broken there.
 */
public final class Woven<T> extends Event<T> {

    private final Class<? super T> type;
    private final T empty;
    private final Function<T[], T> factory;
    private final Map<Identifier, List<T>> phases = new LinkedHashMap<>();
    private final List<Identifier[]> orderings = new ArrayList<>();
    /** The witness's view of this event; null unless it was on when the event was made (then nothing is wrapped). */
    private final Witness.Seen seen;

    public Woven(Class<? super T> type, T empty, Function<T[], T> factory, Identifier[] defaultPhases) {
        this.type = Objects.requireNonNull(type, "type");
        this.empty = empty;
        this.factory = Objects.requireNonNull(factory, "invoker factory");
        this.seen = Witness.seen(this, type);
        for (Identifier p : defaultPhases) {
            phases.computeIfAbsent(p, k -> new ArrayList<>());
        }
        for (int i = 1; i < defaultPhases.length; i++) {
            orderings.add(new Identifier[]{defaultPhases[i - 1], defaultPhases[i]});
        }
        rebuild();
    }

    @Override
    public void register(T listener) {
        register(DEFAULT_PHASE, listener);
    }

    @Override
    public synchronized void register(Identifier phase, T listener) {
        Objects.requireNonNull(phase, "phase");
        Objects.requireNonNull(listener, "listener");
        phases.computeIfAbsent(phase, k -> new ArrayList<>()).add(listener);
        rebuild();
    }

    @Override
    public synchronized void addPhaseOrdering(Identifier first, Identifier second) {
        Objects.requireNonNull(first, "first phase");
        Objects.requireNonNull(second, "second phase");
        if (first.equals(second)) {
            throw new IllegalArgumentException("A phase can't come before itself: " + first);
        }
        phases.computeIfAbsent(first, k -> new ArrayList<>());
        phases.computeIfAbsent(second, k -> new ArrayList<>());
        orderings.add(new Identifier[]{first, second});
        rebuild();
    }

    @SuppressWarnings("unchecked")
    private void rebuild() {
        List<T> all = new ArrayList<>();
        for (Identifier p : order()) {
            all.addAll(phases.get(p));
        }
        boolean watched = seen != null && seen.watching();
        if (all.isEmpty() && empty != null) {
            invoker = watched ? seen.watch(empty, 0) : empty;
            return;
        }
        T[] array = (T[]) Array.newInstance(type, all.size());
        if (watched) {
            for (int i = 0; i < all.size(); i++) {
                array[i] = seen.seat(all.get(i), i);
            }
            invoker = seen.watch(factory.apply(array), array.length);
        } else {
            invoker = factory.apply(all.toArray(array));
        }
    }

    /** The phases sorted: each after those ordered before it, else in the order they were named. */
    private List<Identifier> order() {
        List<Identifier> out = new ArrayList<>();
        Set<Identifier> left = new LinkedHashSet<>(phases.keySet());
        while (!left.isEmpty()) {
            Identifier next = null;
            for (Identifier p : left) {
                boolean ready = true;
                for (Identifier[] o : orderings) {
                    if (o[1].equals(p) && left.contains(o[0])) {
                        ready = false;
                        break;
                    }
                }
                if (ready) {
                    next = p;
                    break;
                }
            }
            if (next == null) {
                next = left.iterator().next();          // a cycle: broken at the first named
            }
            left.remove(next);
            out.add(next);
        }
        return out;
    }
}
