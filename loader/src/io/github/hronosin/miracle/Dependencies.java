package io.github.hronosin.miracle;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * {@code depends = ["miracle-toolchain", "other-mod>=1.2"]} in {@code miracle.mod.toml}: every
 * mod listed must be there (and new enough), and runs before the mod that needs it. The id
 * {@code miracle} means the loader itself.
 *
 * <p>{@code entangles = ["other-mod>=1.2"]} is the soft kind: the other mod may be missing. If
 * it's there, in a version that's new enough, it runs first and the two are entangled
 * ({@code Mods.entangled}); if it's too old, a warning says so and they aren't. An entanglement
 * that would close a circle (the other mod already needs this one) is dropped, with a warning:
 * someone has to go first.
 *
 * <p>{@code provides = ["old-id"]}: other ids a mod answers to, for a mod renamed or standing in
 * for another. What asks for one gets it; a mod whose own id that is comes before.
 */
final class Dependencies {

    /**
     * One entry of {@code depends}: an id, optionally {@code @experimental} (the library's
     * experimental channel, not the stable one), and optionally a minimum version.
     */
    record Requirement(String id, String atLeast, boolean experimental) {

        static Requirement parse(String s) {
            String t = s.strip();
            int ge = t.indexOf(">=");
            String id = (ge < 0 ? t : t.substring(0, ge)).strip();
            String min = ge < 0 ? null : t.substring(ge + 2).strip();
            boolean experimental = id.endsWith("@experimental");
            if (experimental) {
                id = id.substring(0, id.length() - "@experimental".length()).strip();
            }
            if (!id.matches("[a-z][a-z0-9_-]{1,63}")) {
                throw new IllegalArgumentException("'" + s + "' is not a mod id (optionally followed by @experimental, then >=version)");
            }
            if (min != null && !min.matches("\\d+(\\.\\d+)*([-+].*)?")) {
                throw new IllegalArgumentException("'" + s + "': the version after >= should look like 1.2.3");
            }
            if (experimental && id.equals("miracle")) {
                throw new IllegalArgumentException("'" + s + "': the loader has no experimental channel");
            }
            return new Requirement(id, min, experimental);
        }

        @Override
        public String toString() {
            String who = experimental ? id + " (experimental)" : id;
            return atLeast == null ? who : who + " >= " + atLeast;
        }
    }

    private Dependencies() {
    }

    /**
     * Checks every requirement and returns the mods in load order: dependencies first,
     * otherwise alphabetical (the order discovery already produced).
     */
    static List<ModDiscovery.ModInfo> resolve(List<ModDiscovery.ModInfo> mods, String loaderVersion) {
        Map<String, ModDiscovery.ModInfo> byId = new LinkedHashMap<>();
        mods.forEach(m -> byId.put(m.id(), m));
        Map<String, String> also = new LinkedHashMap<>();
        for (ModDiscovery.ModInfo m : mods) {
            for (String other : m.provides()) {
                if (byId.putIfAbsent(other, m) == null) {
                    also.put(other, m.id());
                } else if (also.containsKey(other)) {
                    // two stand-ins for one id (1.50: the second was dropped without a word)
                    Log.warn(also.get(other) + " and " + m.id() + " both provide '" + other + "': " + also.get(other)
                            + " answers to it (the first by id). If that's the wrong one, take the other out.");
                }
            }
        }
        ALSO = also;

        List<String> problems = new ArrayList<>();
        for (ModDiscovery.ModInfo m : mods) {
            for (Requirement r : m.depends()) {
                String have;
                if (r.id().equals("miracle")) {
                    have = loaderVersion;
                } else if (byId.containsKey(r.id())) {
                    have = byId.get(r.id()).version();
                } else {
                    problems.add(m.id() + " needs " + r + ", which is not in the mods folder."
                            + hint(r.id()));
                    continue;
                }
                if (r.atLeast() != null && compare(have, r.atLeast()) < 0) {
                    problems.add(m.id() + " needs " + r + ", but " + r.id() + " " + have + " is here. Update it.");
                }
                if (r.experimental() && !byId.get(r.id()).experimental()) {
                    problems.add(m.id() + " needs " + r + ", but the stable " + r.id() + " is here: it uses what only the"
                            + " experimental one has yet. Swap in " + r.id() + "-experimental-*.jar (it has all the stable one has).");
                }
                if (r.id().equals(m.id())) {
                    problems.add(m.id() + " depends on itself. Bold, but no.");
                } else if (byId.get(r.id()) == m) {
                    // 1.50: was "a circle: m -> m"
                    problems.add(m.id() + " depends on " + r.id() + ", which it provides itself: it depends on itself."
                            + " Bold, but no.");
                }
            }
        }
        for (ModDiscovery.ModInfo m : mods) {
            for (Requirement r : m.entangles()) {
                if (r.id().equals(m.id())) {
                    problems.add(m.id() + " entangles itself. Quantum physics doesn't work like that either.");
                }
                if (r.id().equals("miracle")) {
                    problems.add(m.id() + " entangles 'miracle', the loader, which is always here: depends on it instead.");
                }
            }
        }
        if (!problems.isEmpty()) {
            throw new MiracleFailure("Some mods came without what they need:\n    " + String.join("\n    ", problems));
        }

        // Hard edges first: a circle there is an error, as before.
        Map<String, List<String>> after = new LinkedHashMap<>();
        for (ModDiscovery.ModInfo m : mods) {
            List<String> needs = new ArrayList<>();
            for (Requirement r : m.depends()) {
                if (byId.containsKey(r.id())) {
                    needs.add(byId.get(r.id()).id());
                }
            }
            after.put(m.id(), needs);
        }
        List<ModDiscovery.ModInfo> hard = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (ModDiscovery.ModInfo m : mods) {
            visit(m, byId, after, seen, new ArrayList<>(), hard);
        }

        // Then the soft ones, each only if it closes no circle.
        Map<String, List<String>> entangled = new LinkedHashMap<>();
        for (ModDiscovery.ModInfo m : mods) {
            List<String> mine = new ArrayList<>();
            for (Requirement r : m.entangles()) {
                ModDiscovery.ModInfo other = byId.get(r.id());
                if (other == null) {
                    continue;
                }
                if (r.atLeast() != null && compare(other.version(), r.atLeast()) < 0) {
                    Log.warn(m.id() + " entangles " + r + ", but " + r.id() + " " + other.version()
                            + " is here: not entangled with it.");
                    continue;
                }
                if (r.experimental() && !other.experimental()) {
                    Log.warn(m.id() + " entangles " + r + ", but the stable " + r.id() + " is here: not entangled with it.");
                    continue;
                }
                if (reaches(other.id(), m.id(), after)) {
                    Log.warn(m.id() + " entangles " + r.id() + ", but " + r.id() + " already needs " + m.id()
                            + " (directly or through others): " + r.id() + " goes after it, not before.");
                    continue;
                }
                after.get(m.id()).add(other.id());
                mine.add(other.id());
            }
            entangled.put(m.id(), List.copyOf(mine));
        }
        ENTANGLED = entangled;

        List<ModDiscovery.ModInfo> order = new ArrayList<>();
        Set<String> done = new LinkedHashSet<>();
        for (ModDiscovery.ModInfo m : mods) {
            visit(m, byId, after, done, new ArrayList<>(), order);
        }
        return order;
    }

    /** Who each mod ended up entangled with, after the last {@link #resolve}. */
    static Map<String, List<String>> ENTANGLED = Map.of();

    /** The other ids mods answer to, and whose each is, after the last {@link #resolve}. */
    static Map<String, String> ALSO = Map.of();

    /** Whether {@code from} needs {@code to}, directly or through others. */
    private static boolean reaches(String from, String to, Map<String, List<String>> after) {
        List<String> stack = new ArrayList<>(List.of(from));
        Set<String> been = new LinkedHashSet<>();
        while (!stack.isEmpty()) {
            String x = stack.removeLast();
            if (x.equals(to)) {
                return true;
            }
            if (been.add(x)) {
                stack.addAll(after.getOrDefault(x, List.of()));
            }
        }
        return false;
    }

    private static void visit(ModDiscovery.ModInfo m, Map<String, ModDiscovery.ModInfo> byId, Map<String, List<String>> after,
                              Set<String> done, List<String> path, List<ModDiscovery.ModInfo> order) {
        if (done.contains(m.id())) {
            return;
        }
        if (path.contains(m.id())) {
            List<String> cycle = new ArrayList<>(path.subList(path.indexOf(m.id()), path.size()));
            cycle.add(m.id());
            throw new MiracleFailure("These mods depend on each other in a circle: " + String.join(" -> ", cycle)
                    + ". Someone has to go first, and none of them will.");
        }
        path.add(m.id());
        for (String id : after.getOrDefault(m.id(), List.of())) {
            ModDiscovery.ModInfo dep = byId.get(id);
            if (dep != null) {
                visit(dep, byId, after, done, path, order);
            }
        }
        path.removeLast();
        done.add(m.id());
        order.add(m);
    }

    private static String hint(String id) {
        if (id.equals("miracle-toolchain")) {
            return " It's the MiracleToolChain library: miracle-toolchain-*.jar, from the same place you got the loader.";
        }
        if (id.startsWith("apocrypha-")) {
            return " It's a book of Apocrypha: something Java took away, back as a library (" + id + "-*.jar).";
        }
        return "";
    }

    /** 1.10 > 1.9; missing parts count as 0; anything after - or + is ignored. */
    static int compare(String a, String b) {
        String[] x = a.split("[-+]", 2)[0].split("\\.");
        String[] y = b.split("[-+]", 2)[0].split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            long p = i < x.length ? number(x[i]) : 0;
            long q = i < y.length ? number(y[i]) : 0;
            if (p != q) {
                return Long.compare(p, q);
            }
        }
        return 0;
    }

    private static long number(String s) {
        try {
            return Long.parseLong(s.strip());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
