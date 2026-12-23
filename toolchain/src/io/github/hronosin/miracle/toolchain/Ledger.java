package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.Log;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * One of the {@link Sacraments}' books: what each mod said about each thing, and what stands. A
 * mod's last word about a thing is its word. When mods disagree, the first by mod id stands and
 * the disagreement is reported once, so the outcome never depends on the order mods load in.
 * Knows nothing of the game: things and values are resolved by the functions it's given, when
 * first asked after a change.
 */
final class Ledger<V> {

    private final String what;
    private final Consumer<String> report;
    private final Map<Object, TreeMap<String, V>> said = new LinkedHashMap<>();
    private final Set<String> reported = new HashSet<>();
    private Map<Object, V> standing;

    Ledger(String what) {
        this(what, m -> Log.warn("MiracleToolChain: " + m));
    }

    Ledger(String what, Consumer<String> report) {
        this.what = what;
        this.report = report;
    }

    synchronized void say(String mod, Object thing, V value) {
        said.computeIfAbsent(Objects.requireNonNull(thing, what + " of null"), k -> new TreeMap<>()).put(mod, value);
        standing = null;
    }

    synchronized boolean isEmpty() {
        return said.isEmpty();
    }

    /** What stands, by the thing {@code keyOf} makes of each subject. */
    Map<Object, V> standing(Function<Object, Object> keyOf) {
        return standing(keyOf, v -> v);
    }

    /** What stands, things by {@code keyOf}, values by {@code valueOf}; cached until the next word. */
    synchronized Map<Object, V> standing(Function<Object, Object> keyOf, Function<V, V> valueOf) {
        if (standing != null) {
            return standing;
        }
        Map<Object, TreeMap<String, V>> byKey = new LinkedHashMap<>();
        for (Map.Entry<Object, TreeMap<String, V>> e : said.entrySet()) {
            Object key = keyOf.apply(e.getKey());
            if (key == null) {
                continue; // a thing the game doesn't have (the resolver said so)
            }
            TreeMap<String, V> words = byKey.computeIfAbsent(key, k -> new TreeMap<>());
            e.getValue().forEach((mod, v) -> {
                V value = valueOf.apply(v);
                if (value != null) {
                    words.put(mod, value);
                }
            });
        }
        Map<Object, V> out = new HashMap<>();
        for (Map.Entry<Object, TreeMap<String, V>> e : byKey.entrySet()) {
            if (e.getValue().isEmpty()) {
                continue;
            }
            Map.Entry<String, V> first = e.getValue().firstEntry();
            for (Map.Entry<String, V> other : e.getValue().entrySet()) {
                if (!Objects.equals(other.getValue(), first.getValue())) {
                    String m = first.getKey() + " and " + other.getKey() + " disagree on the " + what + " of " + e.getKey()
                            + ": " + first.getValue() + " and " + other.getValue() + ". " + first.getKey()
                            + "'s stands (the first by mod id, so load order doesn't matter)";
                    if (reported.add(m)) {
                        report.accept(m);
                    }
                }
            }
            out.put(e.getKey(), first.getValue());
        }
        standing = out;
        return out;
    }
}
