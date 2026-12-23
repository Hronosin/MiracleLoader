package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.Log;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * One of the {@link Sacraments}' books: what each mod said about each thing, and what stands. A
 * mod's word on a thing itself beats its word on a group holding it (a tag); of two words of the
 * same kind, the later counts. When mods disagree, the first by mod id stands and the
 * disagreement is reported once, so the outcome never depends on the order mods load in. Knows
 * nothing of the game: things, groups and values are resolved by the functions it's given.
 */
final class Ledger<V> {

    /** A mod's word on a thing, and when it was said: of two words on one thing, the later counts. */
    private record Word<V>(V value, long when) {
    }

    /** A disagreement, as reported: each is said once. */
    private record Quarrel(Object key, String first, String other, Object firstValue, Object otherValue) {
    }

    private final String what;
    private final Consumer<String> report;
    private final Predicate<Object> isGroup;
    private final Map<Object, TreeMap<String, Word<V>>> said = new LinkedHashMap<>();
    private final Set<Quarrel> reported = new HashSet<>();
    private long clock;

    // what's resolved, until the next word: things by key, and the groups' words as said
    private Map<Object, V> standing;
    private Map<Object, TreeMap<String, Word<V>>> byKey;
    private List<Map.Entry<Object, TreeMap<String, Word<V>>>> groups;

    /** Reports to the log, as MiracleToolChain says things. */
    static final Consumer<String> LOG = m -> Log.warn("MiracleToolChain: " + m);

    Ledger(String what) {
        this(what, LOG, t -> false);
    }

    Ledger(String what, Consumer<String> report) {
        this(what, report, t -> false);
    }

    Ledger(String what, Consumer<String> report, Predicate<Object> isGroup) {
        this.what = what;
        this.report = report;
        this.isGroup = isGroup;
    }

    synchronized void say(String mod, Object thing, V value) {
        said.computeIfAbsent(Objects.requireNonNull(thing, what + " of null"), k -> new TreeMap<>())
                .put(Objects.requireNonNull(mod, "a word of no mod"), new Word<>(value, ++clock));
        changed();
    }

    /** Takes back {@code mod}'s word on {@code thing}: what the others said, or the game's, stands again. */
    synchronized void unsay(String mod, Object thing) {
        TreeMap<String, Word<V>> words = said.get(thing);
        if (words != null && words.remove(mod) != null) {
            if (words.isEmpty()) {
                said.remove(thing);
            }
            changed();
        }
    }

    private void changed() {
        anyGroup = null;
        standing = null;
        byKey = null;
        groups = null;
    }

    synchronized boolean isEmpty() {
        return said.isEmpty();
    }

    /** Whether any word is on a group: then what stands depends on who's in it, asked thing by thing ({@link #of}). */
    boolean hasGroups() {
        Boolean known = anyGroup;
        if (known != null) {
            return known;
        }
        synchronized (this) {
            boolean any = false;
            for (Object thing : said.keySet()) {
                if (isGroup.test(thing)) {
                    any = true;
                    break;
                }
            }
            anyGroup = any;
            return any;
        }
    }

    /** {@link #hasGroups}, until the next word; asked of every item as its components are bound. */
    private volatile Boolean anyGroup;

    /** What stands, by the thing {@code keyOf} makes of each subject: words on things only, groups aside. */
    Map<Object, V> standing(Function<Object, Object> keyOf) {
        return standing(keyOf, v -> v);
    }

    /** What stands of words on things (not groups), by {@code keyOf}, values by {@code valueOf}; cached until the next word. */
    synchronized Map<Object, V> standing(Function<Object, Object> keyOf, Function<V, V> valueOf) {
        if (standing != null) {
            return standing;
        }
        resolve(keyOf);
        Map<Object, V> out = new HashMap<>();
        for (Map.Entry<Object, TreeMap<String, Word<V>>> e : byKey.entrySet()) {
            TreeMap<String, V> words = new TreeMap<>();
            e.getValue().forEach((mod, w) -> {
                V value = valueOf.apply(w.value());
                if (value != null) {
                    words.put(mod, value);
                }
            });
            V v = settle(e.getKey(), words);
            if (v != null) {
                out.put(e.getKey(), v);
            }
        }
        standing = out;
        return out;
    }

    /**
     * What stands for {@code key}: each mod's word on it (by {@code keyOf}) or, lacking one, its
     * latest word on a group that holds it ({@code holds(group, key)}), values by {@code valueOf};
     * null when nobody's word stands.
     */
    synchronized V of(Object key, Function<Object, Object> keyOf, Function<V, V> valueOf, BiPredicate<Object, Object> holds) {
        Map<Object, V> direct = standing(keyOf, valueOf);
        if (groups.isEmpty()) {
            return direct.get(key);
        }
        TreeMap<String, V> words = new TreeMap<>();
        Set<String> decided = new HashSet<>();
        TreeMap<String, Word<V>> own = byKey.get(key);
        if (own != null) {
            own.forEach((mod, w) -> {
                decided.add(mod);                       // a word on the thing itself, even one that resolves to nothing
                V value = valueOf.apply(w.value());
                if (value != null) {
                    words.put(mod, value);
                }
            });
        }
        Map<String, Word<V>> fromGroups = new HashMap<>();
        for (Map.Entry<Object, TreeMap<String, Word<V>>> g : groups) {
            boolean in = false;
            boolean asked = false;
            for (Map.Entry<String, Word<V>> w : g.getValue().entrySet()) {
                if (decided.contains(w.getKey())) {
                    continue;
                }
                if (!asked) {
                    in = holds.test(g.getKey(), key);
                    asked = true;
                }
                if (!in) {
                    break;
                }
                Word<V> before = fromGroups.get(w.getKey());
                if (before == null || before.when() < w.getValue().when()) {
                    fromGroups.put(w.getKey(), w.getValue());
                }
            }
        }
        fromGroups.forEach((mod, w) -> {
            V value = valueOf.apply(w.value());
            if (value != null) {
                words.put(mod, value);
            }
        });
        return settle(key, words);
    }

    /** Things by key (two names of one thing are one: a mod's later word counts), groups apart. */
    private void resolve(Function<Object, Object> keyOf) {
        if (byKey != null) {
            return;
        }
        Map<Object, TreeMap<String, Word<V>>> keys = new LinkedHashMap<>();
        List<Map.Entry<Object, TreeMap<String, Word<V>>>> gs = new ArrayList<>();
        for (Map.Entry<Object, TreeMap<String, Word<V>>> e : said.entrySet()) {
            if (isGroup.test(e.getKey())) {
                gs.add(Map.entry(e.getKey(), new TreeMap<>(e.getValue())));
                continue;
            }
            Object key = keyOf.apply(e.getKey());
            if (key == null) {
                continue; // a thing the game doesn't have (the resolver said so)
            }
            TreeMap<String, Word<V>> words = keys.computeIfAbsent(key, k -> new TreeMap<>());
            e.getValue().forEach((mod, w) -> {
                Word<V> before = words.get(mod);
                if (before == null || before.when() < w.when()) {
                    words.put(mod, w);
                }
            });
        }
        byKey = keys;
        groups = gs;
    }

    /** The first mod's word, by id; each disagreement with it reported once. */
    private V settle(Object key, TreeMap<String, V> words) {
        if (words.isEmpty()) {
            return null;
        }
        Map.Entry<String, V> first = words.firstEntry();
        for (Map.Entry<String, V> other : words.entrySet()) {
            if (!Objects.equals(other.getValue(), first.getValue())
                    && reported.add(new Quarrel(key, first.getKey(), other.getKey(), first.getValue(), other.getValue()))) {
                report.accept(first.getKey() + " and " + other.getKey() + " disagree on the " + what + " of " + key
                        + ": " + first.getValue() + " and " + other.getValue() + ". " + first.getKey()
                        + "'s stands (the first by mod id, so load order doesn't matter)");
            }
        }
        return first.getValue();
    }
}
