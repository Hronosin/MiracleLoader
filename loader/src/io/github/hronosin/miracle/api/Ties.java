package io.github.hronosin.miracle.api;

import io.github.hronosin.miracle.Log;
import io.github.hronosin.miracle.MiniToml;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * Ties between {@code set}s (since 1.45.0): the one rule set RGCT's layers, MiracleToolChain's
 * Blessings and Event Horizon's Penrose use when two mods set one value to different things at
 * the same priority. Before, such a tie was always a conflict; now these settle it, in this
 * order, the same in any load order, and each says so in the log and in {@link #report()}:
 *
 * <ol>
 *   <li><b>Strength.</b> A {@link Strength#SUGGEST suggestion} is taken only when nobody sets;
 *       a {@link Strength#INSIST} wins a tie against plain sets. Two insists that disagree still
 *       conflict: no yield or merge settles them, only the player's pick.</li>
 *   <li><b>Yielding.</b> A mod that yields to another in the tie steps out: one that said
 *       {@code yieldTo("other")} (RGCT's {@code Rgct#yieldTo}, a Penrose touch's {@code yieldTo}), and
 *       a mod that another in the tie depends on (directly or not): the dependent goes after it, so
 *       its word stands. A circle of yields settles nothing.</li>
 *   <li><b>A merge</b> the value declares ({@link Merge}): a number's max, min or mean, a flag's any or
 *       all, a list's union. Penrose's owner picks it for its value, the library for a Blessing, and
 *       RGCT's hooks give one with their set (all of a tie's must give the same).</li>
 *   <li><b>The player.</b> A tie nothing above settles is written to {@code config/miracle/ties.toml}
 *       with both values; the mod id the player writes in its {@code pick} settles it from the next
 *       start on. Until then it's what it was: a conflict (RGCT stops the game, saying where to choose;
 *       Penrose's base stays), unless every mod in the tie asked for {@link #diceOnTies dice} (two insists excepted): then
 *       the dice settle it, by the start's seed, never by the load order.</li>
 * </ol>
 *
 * Where nothing new is declared (no suggest, insist, yield, merge, dependency or pick), a tie is a
 * conflict exactly as before.
 */
public final class Ties {

    /** How firmly a mod means its value. */
    public enum Strength {
        /** Taken only if nobody sets (at any priority). */
        SUGGEST,
        /** The ordinary set. */
        SET,
        /** A set that asks to win ties at its priority; two insists that disagree still tie. */
        INSIST
    }

    /** How a value folds a tie into one: declared for the value, never guessed. */
    public enum Merge {
        /** The biggest number. */
        MAX,
        /** The smallest number. */
        MIN,
        /** The mean of the numbers, each mod's value once (summed smallest first, so in any order the same bits). */
        MEAN,
        /** True if any says true. */
        ANY,
        /** True only if all say true. */
        ALL,
        /** Every element of every list (or set), each once, in the order of the mods' ids. */
        UNION,
        /**
         * Two blows at once, as the game takes them (since 1.45): inside an entity's invulnerability
         * frames a second hit only deals what goes past the first, so of the two the bigger one is
         * what's taken. For damage, neither kinder nor crueler than the game itself.
         */
        HURT,
        /**
         * A roll of the dice (since 1.45): one of the values, picked by the start's seed and the tie
         * itself, not by the order the mods loaded in: the same seed, the same pick, in any order.
         * Random as a start, never as a load order. The seed is said in the log; {@code
         * -Dmiracle.ties.seed=<number>} gives one, to play a start again.
         */
        DICE;

        /** Lower case, as the report says it. */
        public String word() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /**
     * One mod's word in a tie. {@code merge} is the merge its set gives (RGCT's hooks), or null;
     * {@code yieldsTo} the mods this word yields to, besides the mod's own {@link #yieldTo yields}.
     */
    public record Candidate(String mod, Object value, int priority, Strength strength, Merge merge, Set<String> yieldsTo) {

        public Candidate {
            Objects.requireNonNull(mod);
            Objects.requireNonNull(strength);
            yieldsTo = yieldsTo == null ? Set.of() : Set.copyOf(yieldsTo);
        }

        public Candidate(String mod, Object value, int priority) {
            this(mod, value, priority, Strength.SET, null, Set.of());
        }
    }

    /**
     * What came of it. {@code value} is the winner's (or the merge's) value when {@code settled};
     * {@code rule} says what settled a tie ({@code null} when there was none: one value at the top);
     * {@code candidates} are those that tied (empty with no tie); {@code message} is the line the
     * report shows, or, unsettled, the sentence to end the conflict's message with (where the
     * player picks, or why their pick doesn't count).
     */
    public record Outcome(boolean settled, Object value, String rule, List<Candidate> candidates, String message) {

        /** True when two or more different values met and something (or nothing) had to settle it. */
        public boolean tie() {
            return !candidates.isEmpty();
        }
    }

    private static final Map<String, Set<String>> YIELDS = new ConcurrentHashMap<>();
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();
    private static final List<String> SETTLED = new CopyOnWriteArrayList<>();
    private static final Map<String, String> UNSETTLED = new ConcurrentHashMap<>();
    private static final String INSISTS = "two or more insist";
    private static final Set<String> DICE_MODS = ConcurrentHashMap.newKeySet();
    private static volatile Long seed;
    private static volatile Map<String, String> picks;
    private static volatile boolean unreadable;
    private static volatile long changes;

    private Ties() {
    }

    // --- yields ----------------------------------------------------------------------------------

    /**
     * Loader use only (mods call {@code Rgct#yieldTo}): {@code mod} yields every tie to {@code other},
     * in RGCT's layers, Blessings and Penrose alike.
     */
    @Internal
    public static void yieldTo(String mod, String other) {
        if (mod.equals(other)) {
            throw new IllegalArgumentException("'" + mod + "' can't yield to itself.");
        }
        YIELDS.computeIfAbsent(mod, k -> ConcurrentHashMap.newKeySet()).add(other);
        changes++;
    }

    /**
     * Loader use only (mods call {@code Rgct#diceOnTies}): a tie of {@code mod}'s that nothing else
     * settles is rolled for ({@link Merge#DICE}) instead of stopping the game, when every mod in the
     * tie said so. The player's pick still comes first.
     */
    @Internal
    public static void diceOnTies(String mod) {
        DICE_MODS.add(mod);
        changes++;
    }

    /** Whether {@code mod} asked for dice on its ties. */
    public static boolean rollsDice(String mod) {
        return DICE_MODS.contains(mod);
    }

    /** This start's seed for the dice: {@code -Dmiracle.ties.seed}, else a new one, said once in the log. */
    public static long seed() {
        Long s = seed;
        if (s == null) {
            synchronized (Ties.class) {
                s = seed;
                if (s == null) {
                    Long given = Long.getLong("miracle.ties.seed");
                    s = given != null ? given : new java.security.SecureRandom().nextLong();
                    seed = s;
                }
            }
        }
        return s;
    }

    /**
     * Counts what could settle a tie differently from now on (a yield, the picks read again): a
     * value cached by its layers alone (Penrose's) is stale when this has moved.
     */
    public static long changes() {
        return changes;
    }

    /** The mods {@code mod} yields its ties to, sorted: those it named, not those it depends on. */
    public static List<String> yields(String mod) {
        return List.copyOf(new TreeSet<>(YIELDS.getOrDefault(mod, Set.of())));
    }

    /** Whether {@code a} steps out of a tie with {@code b}: it yields to it, or {@code b} depends on it. */
    public static boolean stepsAside(Candidate a, String b) {
        if (a.mod().equals(b)) {
            return false;
        }
        return a.yieldsTo().contains(b) || YIELDS.getOrDefault(a.mod(), Set.of()).contains(b) || dependsOn(b, a.mod());
    }

    /** Whether {@code mod} depends on {@code on}, directly or through others; false outside a game. */
    static boolean dependsOn(String mod, String on) {
        Map<String, Mods.Mod> all = new LinkedHashMap<>();
        try {
            Mods.all().forEach(m -> all.put(m.id(), m));
        } catch (RuntimeException notRunning) {
            return false;
        }
        Set<String> seen = new LinkedHashSet<>();
        ArrayDeque<String> todo = new ArrayDeque<>(List.of(mod));
        while (!todo.isEmpty()) {
            Mods.Mod m = all.get(todo.poll());
            if (m == null) {
                continue;
            }
            for (String d : m.depends()) {
                if (d.equals(on)) {
                    return true;
                }
                if (seen.add(d)) {
                    todo.add(d);
                }
            }
        }
        return false;
    }

    // --- settling ------------------------------------------------------------------------------

    /**
     * Settles the words on one value. {@code where} names it, the same each start (it's the key in
     * {@code ties.toml}); {@code declared} is the value's own merge, or null. Never throws for a tie:
     * an unsettled one comes back with {@code settled} false, written to {@code ties.toml}.
     */
    public static Outcome settle(String where, Collection<Candidate> words, Merge declared) {
        if (words.isEmpty()) {
            throw new IllegalArgumentException("nothing to settle at " + where);
        }
        List<Candidate> all = new ArrayList<>(words);
        all.sort(ORDER);
        boolean anySet = all.stream().anyMatch(c -> c.strength() != Strength.SUGGEST);
        List<Candidate> tier = anySet ? all.stream().filter(c -> c.strength() != Strength.SUGGEST).toList() : all;
        int top = tier.stream().mapToInt(Candidate::priority).max().orElseThrow();
        List<Candidate> atTop = tier.stream().filter(c -> c.priority() == top).toList();
        List<Candidate> group = atTop;
        if (distinct(group) == 1) {
            if (anySet) {
                List<Candidate> outvoted = all.stream().filter(c -> c.strength() == Strength.SUGGEST
                        && !same(c.value(), atTop.getFirst().value())).toList();
                if (!outvoted.isEmpty()) {
                    List<Candidate> both = new ArrayList<>(group);
                    both.addAll(outvoted);
                    return settled(where, "a set over a suggestion", group.getFirst().value(), both,
                            () -> mods(atTop) + " set" + (atTop.size() == 1 ? "s " : " ") + show(atTop.getFirst().value())
                                    + "; " + words(outvoted) + " only suggested");
                }
            }
            return new Outcome(true, group.getFirst().value(), null, List.of(), null);
        }
        List<Candidate> tied = group;
        List<Candidate> insisting = group.stream().filter(c -> c.strength() == Strength.INSIST).toList();
        if (!insisting.isEmpty()) {
            if (insisting.size() < group.size() && distinct(insisting) == 1) {
                List<Candidate> g = group;
                return settled(where, "insist", insisting.getFirst().value(), tied,
                        () -> mods(insisting) + " insist" + (insisting.size() == 1 ? "s" : "") + " on "
                                + show(insisting.getFirst().value()) + "; " + words(without(g, insisting)) + " only set");
            }
            group = insisting;
            if (distinct(group) > 1) {
                return open(where, group, tied, INSISTS);   // two insists still conflict: only the player
            }
        }
        List<Candidate> staying = new ArrayList<>();
        List<String> why = new ArrayList<>();
        for (Candidate c : group) {
            String to = group.stream().map(Candidate::mod).filter(o -> stepsAside(c, o)).findFirst().orElse(null);
            if (to == null) {
                staying.add(c);
            } else {
                why.add("'" + c.mod() + "' " + (c.yieldsTo().contains(to) || YIELDS.getOrDefault(c.mod(), Set.of()).contains(to)
                        ? "yields to" : "is a dependency of") + " '" + to + "'");
            }
        }
        if (!staying.isEmpty() && staying.size() < group.size()) {
            if (distinct(staying) == 1) {
                return settled(where, "yield", staying.getFirst().value(), tied,
                        () -> String.join(", ", why) + ": " + mods(staying) + "'s " + show(staying.getFirst().value()) + " stands");
            }
            group = staying;
        }
        Merge merge = declared;
        String mergeWhy = "declared";
        if (merge == null) {
            Set<Merge> given = new LinkedHashSet<>();
            boolean everyone = true;
            for (Candidate c : group) {
                everyone &= c.merge() != null;
                if (c.merge() != null) {
                    given.add(c.merge());
                }
            }
            if (everyone && given.size() == 1) {
                merge = given.iterator().next();
                mergeWhy = "given by each";
            }
        }
        String mergeProblem = null;
        if (merge != null) {
            Object merged = merge(merge, group, where);
            if (merged != null) {
                Merge m = merge;
                String how = mergeWhy;
                List<Candidate> g = group;
                if (m == Merge.DICE) {
                    Candidate won = roll(g, where);
                    return settled(where, "dice", merged, tied,
                            () -> words(g) + "; the dice (" + how + ", seed " + seed() + ") gave '" + won.mod() + "''s " + show(merged));
                }
                if (m == Merge.HURT) {
                    return settled(where, "merge hurt", merged, tied,
                            () -> words(g) + "; as two blows inside the invulnerability frames (" + how + "), the bigger, "
                                    + show(merged) + ", is taken");
                }
                return settled(where, "merge " + m.word(), merged, tied,
                        () -> words(g) + "; the " + m.word() + " (" + how + ") is " + show(merged));
            }
            mergeProblem = "a " + merge.word() + " doesn't fit these values";
        }
        return open(where, group, tied, mergeProblem);
    }

    /** What nothing but the player settles: their pick, or the tie written down for one. */
    private static Outcome open(String where, List<Candidate> group, List<Candidate> tied, String problem) {
        String key = key(where, group);
        String pick = picks().get(key);
        if (pick != null && !pick.isBlank()) {
            List<Candidate> chosen = group.stream().filter(c -> c.mod().equals(pick.strip())).toList();
            if (!chosen.isEmpty() && distinct(chosen) == 1) {
                return settled(where, "the player", chosen.getFirst().value(), tied,
                        () -> words(group) + "; the player picked '" + pick.strip() + "' in " + file());
            }
        }
        if (!INSISTS.equals(problem) && group.stream().allMatch(c -> DICE_MODS.contains(c.mod()))) {   // insists aren't rolled for
            Candidate won = roll(group, where);
            return settled(where, "dice", won.value(), tied,
                    () -> words(group) + "; every one of them asked for dice, and the dice (seed " + seed() + ") gave '"
                            + won.mod() + "''s " + show(won.value()));
        }
        String message = (problem != null ? "Nothing settles it (" + problem + "). " : "")
                + (pick != null && !pick.isBlank()
                ? "The player's pick in " + file() + ", '" + pick.strip() + "', isn't one of them: pick one of "
                        + group.stream().map(c -> "'" + c.mod() + "'").distinct().sorted().collect(Collectors.joining(", ")) + "."
                : "Or the player picks the winner in " + file() + " (the tie is written there), from the next start on.");
        record(where, group, key);
        return new Outcome(false, null, null, tied, message);
    }

    /** {@link #settle(String, Collection, Merge)} for a value that declares no merge. */
    public static Outcome settle(String where, Collection<Candidate> words) {
        return settle(where, words, null);
    }

    private static Outcome settled(String where, String rule, Object value, List<Candidate> tied,
                                   java.util.function.Supplier<String> what) {
        String once = where + "|" + rule + "|" + tied.stream().map(Candidate::mod).sorted().distinct().collect(Collectors.joining(","));
        String line = where + ": settled by " + rule + ": " + what.get() + ".";
        if (REPORTED.add(once)) {
            SETTLED.add(line);
            Log.info("Ties: " + line);
        }
        return new Outcome(true, value, rule, tied, line);
    }

    // --- merges ----------------------------------------------------------------------------------

    /** The merged value, or null when the values don't fit the merge. */
    static Object merge(Merge m, List<Candidate> group, String where) {
        List<Object> values = group.stream().map(Candidate::value).toList();
        switch (m) {
            case DICE -> {
                return roll(group, where).value();
            }
            case MAX, MIN, MEAN, HURT -> {
                if (!values.stream().allMatch(v -> v instanceof Number)) {
                    return null;
                }
                List<Number> ns = values.stream().map(v -> (Number) v)
                        .sorted(Comparator.comparingDouble(Number::doubleValue)).toList();
                if (m == Merge.MAX || m == Merge.HURT) {
                    return ns.getLast();
                }
                if (m == Merge.MIN) {
                    return ns.getFirst();
                }
                double sum = 0;
                for (Number n : ns) {
                    sum += n.doubleValue();
                }
                return like(ns.getFirst(), ns, sum / ns.size());
            }
            case ANY, ALL -> {
                if (!values.stream().allMatch(v -> v instanceof Boolean)) {
                    return null;
                }
                return m == Merge.ANY ? values.contains(Boolean.TRUE) : !values.contains(Boolean.FALSE);
            }
            case UNION -> {
                if (!values.stream().allMatch(v -> v instanceof Collection<?>)) {
                    return null;
                }
                LinkedHashSet<Object> out = new LinkedHashSet<>();
                values.forEach(v -> out.addAll((Collection<?>) v));
                if (values.stream().allMatch(v -> v instanceof Set<?>)) {
                    return java.util.Collections.unmodifiableSet(out);
                }
                return List.copyOf(out);
            }
            default -> {
                return null;
            }
        }
    }

    /**
     * The dice: one of the tied values, each distinct value once, picked by the start's seed and the
     * tie (where it is and the values themselves): not by which mod said which, nor by the order they
     * loaded in; the same every time it's asked during a start. The mod named is the first by id that
     * said the value picked.
     */
    static Candidate roll(List<Candidate> group, String where) {
        // the values alone, sorted as shown: who said which, and the order they loaded in, can't matter
        TreeMap<String, Candidate> byValue = new TreeMap<>();
        List<Candidate> sorted = new ArrayList<>(group);
        sorted.sort(ORDER);
        for (Candidate c : sorted) {
            byValue.putIfAbsent(show(c.value()), c);
        }
        String key = where + "|" + String.join("|", byValue.keySet());
        long h = 1125899906842597L;
        for (int i = 0; i < key.length(); i++) {
            h = 31 * h + key.charAt(i);
        }
        java.util.SplittableRandom r = new java.util.SplittableRandom(seed() ^ h);
        return new ArrayList<>(byValue.values()).get(r.nextInt(byValue.size()));
    }


    /** A mean in the values' own type, when they share one: an int stays an int (rounded). */
    private static Number like(Number sample, List<Number> all, double v) {
        Class<?> k = sample.getClass();
        if (!all.stream().allMatch(n -> n.getClass() == k)) {
            return v;
        }
        if (k == Integer.class) {
            return (int) Math.round(v);
        }
        if (k == Long.class) {
            return Math.round(v);
        }
        if (k == Float.class) {
            return (float) v;
        }
        if (k == Short.class) {
            return (short) Math.round(v);
        }
        if (k == Byte.class) {
            return (byte) Math.round(v);
        }
        return v;
    }

    // --- the player's picks: config/miracle/ties.toml ---------------------------------------------

    /** Where the player picks: {@code <miracle.configDir, else config>/miracle/ties.toml}. */
    public static Path file() {
        return Path.of(System.getProperty("miracle.configDir", "config")).resolve("miracle").resolve("ties.toml");
    }

    /** The key of a tie in ties.toml: where, and who tied (sorted). */
    static String key(String where, List<Candidate> group) {
        return where + " | " + group.stream().map(Candidate::mod).distinct().sorted().collect(Collectors.joining(", "));
    }

    /** Tie key to the mod the player picked (blank: not yet), read once per start. */
    static synchronized Map<String, String> picks() {
        if (picks == null) {
            Map<String, String> out = new LinkedHashMap<>();
            Path f = file();
            if (Files.isRegularFile(f)) {
                try {
                    Map<String, Object> toml = MiniToml.parse(Files.readString(f, StandardCharsets.UTF_8));
                    for (var e : toml.entrySet()) {
                        if (e.getKey().startsWith("tie-") && e.getValue() instanceof String tie) {
                            Object pick = toml.get("pick-" + e.getKey().substring(4));
                            out.put(tie, pick instanceof String s ? s : "");
                        }
                    }
                } catch (IOException | MiniToml.ParseException e) {
                    unreadable = true;
                    Log.warn("Ties: " + f + " can't be read (" + e.getMessage() + "), so no pick in it counts,"
                            + " and no new tie is written to it. Fix it, or delete it to start afresh.");
                }
            }
            picks = out;
        }
        return picks;
    }

    /**
     * Tests only: forget what was read of ties.toml and which ties were written, as a new start
     * would (the game reads the file once per start).
     */
    @Internal
    public static synchronized void reread() {
        picks = null;
        unreadable = false;
        changes++;
        UNSETTLED.clear();
        REPORTED.clear();
        SETTLED.clear();
    }

    /** Writes an unsettled tie to ties.toml (once), with every value, for the player to pick. */
    private static void record(String where, List<Candidate> group, String key) {
        if (UNSETTLED.containsKey(key)) {
            return;                 // a tie read again (Penrose reads values all the time)
        }
        write(where, group, key);
    }

    private static synchronized void write(String where, List<Candidate> group, String key) {
        String line = where + ": " + words(group);
        if (UNSETTLED.putIfAbsent(key, line) != null) {
            return;
        }
        Map<String, String> known = picks();
        if (known.containsKey(key) || unreadable) {
            return;
        }
        known.put(key, "");
        Path f = file();
        try {
            Files.createDirectories(f.getParent());
            String text = Files.isRegularFile(f) ? Files.readString(f, StandardCharsets.UTF_8) : HEADER;
            int n = 1;
            while (text.contains("\ntie-" + n + " =")) {
                n++;
            }
            StringBuilder sb = new StringBuilder(text);
            if (!text.endsWith("\n")) {
                sb.append('\n');
            }
            sb.append('\n').append("# ").append(oneLine(where)).append('\n');
            for (Candidate c : group) {
                sb.append("#   '").append(c.mod()).append("' ").append(verb(c)).append(' ').append(oneLine(show(c.value()))).append('\n');
            }
            sb.append("# Pick one of: ").append(group.stream().map(Candidate::mod).distinct().sorted()
                    .map(m -> "\"" + m + "\"").collect(Collectors.joining(", "))).append('\n');
            sb.append("tie-").append(n).append(" = ").append(quote(key)).append('\n');
            sb.append("pick-").append(n).append(" = \"\"\n");
            Files.writeString(f, sb.toString(), StandardCharsets.UTF_8);
            Log.warn("Ties: written to " + f + ": " + line + ". Pick the winner there (pick-" + n + "); it counts from the next start.");
        } catch (IOException e) {
            Log.warn("Ties: couldn't write " + f + ": " + e.getMessage());
        }
    }

    private static final String HEADER = """
            # MiracleLoader's ties: two mods set one value to different things at the same priority, and
            # nothing settled it (no insist, no yield, no merge). Each tie below names the value and who
            # said what. Write the id of the mod whose value should win as its pick, e.g. pick-1 = "some-mod",
            # and start the game again: the pick settles that tie from then on, and the log says so.
            # A tie between other mods, or more of them, is another tie, written here when it happens.
            """;

    // --- the report ------------------------------------------------------------------------------

    /** Every tie settled so far (one line each, as logged), then every one still open. For the Telescope. */
    public static List<String> report() {
        List<String> out = new ArrayList<>(SETTLED);
        new TreeMap<>(UNSETTLED).values().forEach(u -> out.add(u + ". Not settled: pick in " + file() + "."));
        return out;
    }

    /** The ties settled so far, one line each. */
    public static List<String> settled() {
        return List.copyOf(SETTLED);
    }

    // --- helpers -----------------------------------------------------------------------------------

    private static final Comparator<Candidate> ORDER = Comparator.comparing(Candidate::mod)
            .thenComparing(c -> c.strength().ordinal())
            .thenComparingInt(Candidate::priority)
            .thenComparing(c -> String.valueOf(c.value()));

    private static int distinct(List<Candidate> cs) {
        List<Object> seen = new ArrayList<>();
        for (Candidate c : cs) {
            if (seen.stream().noneMatch(s -> same(s, c.value()))) {
                seen.add(c.value());
            }
        }
        return seen.size();
    }

    /** Numbers by value (3 and 3.0 agree), anything else by equals. */
    public static boolean same(Object a, Object b) {
        if (a instanceof Number x && b instanceof Number y) {
            return Double.compare(x.doubleValue(), y.doubleValue()) == 0;
        }
        return Objects.equals(a, b);
    }

    private static List<Candidate> without(List<Candidate> all, List<Candidate> some) {
        return all.stream().filter(c -> !some.contains(c)).toList();
    }

    private static String mods(List<Candidate> cs) {
        return cs.stream().map(c -> "'" + c.mod() + "'").distinct().collect(Collectors.joining(", "));
    }

    private static String words(List<Candidate> cs) {
        return cs.stream().map(c -> "'" + c.mod() + "' " + verb(c) + " " + show(c.value())).collect(Collectors.joining(", "));
    }

    private static String verb(Candidate c) {
        return switch (c.strength()) {
            case SUGGEST -> "suggests";
            case SET -> "sets";
            case INSIST -> "insists on";
        };
    }

    /** How a value reads in messages: strings quoted, numbers as they are. */
    public static String show(Object v) {
        return v instanceof String s ? "\"" + s + "\"" : String.valueOf(v);
    }

    private static String oneLine(String s) {
        return s.replace('\n', ' ').replace('\r', ' ');
    }

    private static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\t", "\\t") + "\"";
    }
}
