package io.github.hronosin.miracle.api;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Who else is here: every mod the loader found, in load order, and which game is running.
 * Filled in by the loader before the first {@link MiracleMod#transform} call.
 */
public final class Mods {

    /**
     * One loaded mod. {@code library} is true for a mod without an entrypoint: it only brings
     * classes for other mods to use. {@code depends} holds the ids from its {@code depends}
     * (without version requirements). {@code icon} is the path of its icon inside the jar, or
     * null if it has none (with an icon table, the largest).
     *
     * <p>Since 1.47.0, what a mod says about itself for mod lists and launchers (3.2):
     * {@code description} (empty if none), {@code contributors} (with their roles),
     * {@code license} (or null), {@code links} (name to an http(s) address: {@code homepage},
     * {@code source}, {@code issues}, {@code discord}, {@code wiki} or any other), {@code icons}
     * (pixel size to path, smallest first; empty when {@code icon} was one path), {@code banner}
     * (a wide PNG's path, or null) and {@code color} ({@code "#rrggbb"}, or null).
     */
    public record Mod(String id, String name, String version, List<String> authors, Path jar, boolean library,
                      List<String> depends, String icon, String description, List<Contributor> contributors,
                      String license, Map<String, String> links, Map<Integer, String> icons, String banner,
                      String color) {

        public Mod {
            authors = authors == null ? List.of() : List.copyOf(authors);
            depends = depends == null ? List.of() : List.copyOf(depends);
            description = description == null ? "" : description;
            contributors = contributors == null ? List.of() : List.copyOf(contributors);
            links = links == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(links));
            icons = icons == null ? Map.of() : java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(icons));
        }

        /** The record as it was before 1.47.0: no description, contributors, license, links, banner or colour. */
        public Mod(String id, String name, String version, List<String> authors, Path jar, boolean library,
                   List<String> depends, String icon) {
            this(id, name, version, authors, jar, library, depends, icon, "", List.of(), null, Map.of(), Map.of(),
                    null, null);
        }

        /**
         * Whether this is a library's experimental channel ({@code channel = "experimental"}):
         * everything its stable channel has, plus what isn't stable yet, with no promises about that.
         *
         * @since 1.9.0
         */
        public boolean experimental() {
            return EXPERIMENTAL.contains(id);
        }

        /** The icon's bytes (a PNG), or null. Read from the jar each time; cache it if you show it often. */
        public byte[] iconBytes() {
            return read(icon);
        }

        /**
         * The path of the icon to show {@code size} pixels wide: the smallest in the icon table that
         * is at least that big, else the largest; {@link #icon()} when there's no table. Null if none.
         *
         * @since 1.47.0
         */
        public String icon(int size) {
            if (icons.isEmpty()) {
                return icon;
            }
            String largest = null;
            for (var e : icons.entrySet()) {       // smallest first
                if (e.getKey() >= size) {
                    return e.getValue();
                }
                largest = e.getValue();
            }
            return largest;
        }

        /**
         * The bytes of {@link #icon(int)}, or null.
         *
         * @since 1.47.0
         */
        public byte[] iconBytes(int size) {
            return read(icon(size));
        }

        /**
         * The banner's bytes (a wide PNG, for cards), or null.
         *
         * @since 1.47.0
         */
        public byte[] bannerBytes() {
            return read(banner);
        }

        private byte[] read(String path) {
            if (path == null || jar == null) {
                return null;
            }
            try (var jf = new java.util.jar.JarFile(jar.toFile())) {
                var e = jf.getJarEntry(path);
                if (e == null) {
                    return null;
                }
                try (var in = jf.getInputStream(e)) {
                    return in.readAllBytes();
                }
            } catch (java.io.IOException e) {
                return null;
            }
        }
    }

    /**
     * Someone who helped with a mod, and how ({@code role}, or null): {@code contributors =
     * ["Nerkin: the idea"]} in {@code miracle.mod.toml}.
     *
     * @since 1.47.0
     */
    public record Contributor(String name, String role) {

        public Contributor {
            java.util.Objects.requireNonNull(name, "name");
        }

        /** {@code Nerkin (the idea)}, or just the name. */
        @Override
        public String toString() {
            return role == null ? name : name + " (" + role + ")";
        }
    }

    /**
     * The running game. {@code obfuscated} is true for 1.21.11 and older; {@code client} is false
     * on a dedicated server, whose jar has no client classes at all.
     */
    public record Game(String version, boolean obfuscated, boolean client) {
    }

    private static volatile Map<String, Mod> mods;
    private static volatile Game game;
    private static volatile boolean launched;

    private Mods() {
    }

    /** Every mod, in the order the loader runs them (dependencies first). */
    public static List<Mod> all() {
        return List.copyOf(require().values());
    }

    /** The mod with this id, or (since 1.49) the one that {@code provides} it. */
    public static Optional<Mod> get(String id) {
        Map<String, Mod> all = require();
        return Optional.ofNullable(all.get(alsoKnown.getOrDefault(id, id)));
    }

    /** The mod with this id; throws if it isn't loaded. */
    public static Mod of(String id) {
        return get(id).orElseThrow(() -> new IllegalArgumentException("no mod '" + id + "' is loaded"));
    }

    public static boolean isLoaded(String id) {
        return get(id).isPresent();
    }

    private static volatile Map<String, String> alsoKnown = Map.of();

    /** Loader use only: the other ids mods answer to ({@code provides}), and whose each is. */
    @Internal
    public static void alsoKnown(Map<String, String> others) {
        alsoKnown = Map.copyOf(others);
    }

    public static Game game() {
        require();
        return game;
    }

    /**
     * True once every mod's {@code transform()} has run and RGCT is frozen: from here on, game
     * classes may be used freely, and no more patches can be registered.
     */
    public static boolean launched() {
        return launched;
    }

    /**
     * The mod whose jar a class came from (its baked variants included), or empty for classes of
     * the game, the JDK or the loader.
     */
    public static Optional<Mod> owner(Class<?> cls) {
        var domain = cls.getProtectionDomain();
        var source = domain == null ? null : domain.getCodeSource();
        if (source == null || source.getLocation() == null) {
            return Optional.empty();
        }
        String url = source.getLocation().toString();
        if (url.startsWith("jar:")) {
            int bang = url.indexOf("!/");
            url = url.substring(4, bang < 0 ? url.length() : bang);
        }
        Path where;
        try {
            where = Path.of(java.net.URI.create(url)).toAbsolutePath().normalize();
        } catch (RuntimeException e) {
            return Optional.empty();
        }
        where = STAND_INS.getOrDefault(where, where);
        for (Mod m : require().values()) {
            if (m.jar().toAbsolutePath().normalize().equals(where)) {
                return Optional.of(m);
            }
        }
        return Optional.empty();
    }

    private static volatile String backend = "none";

    /**
     * The graphics backend the game is set to use, as known before it starts: "opengl", "vulkan",
     * "default" (the game picks when it starts; 26.2 and later) or "none" (a server). From the
     * player's {@code -Dmiracle.backend}, or the game's own {@code options.txt}.
     *
     * @since 1.3.0
     */
    public static String graphicsBackend() {
        require();
        return backend;
    }

    /** Loader use only: the backend, once known. */
    @Internal
    public static void backend(String which) {
        backend = which;
    }

    private static volatile Map<String, List<String>> entangled = Map.of();
    private static volatile java.util.Set<String> EXPERIMENTAL = java.util.Set.of();

    private static volatile Map<String, List<String>> gameplay = Map.of();

    /** Loader use only: which mods change how the game plays (8.13), after the freeze. */
    @Internal
    public static void gameplay(Map<String, List<String>> changes) {
        gameplay = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(changes));
    }

    /**
     * Which mods change how the game plays, not only how it looks (something in the game's own
     * rules, {@code net.minecraft.world}, beyond looking): mod id to what, {@code Class#method}.
     * Read from what they patch, so it's a label, not a verdict. Known from {@code onLaunch()} on.
     *
     * @since 1.11.0
     */
    public static Map<String, List<String>> gameplay() {
        return gameplay;
    }

    /** Loader use only: the ids that came in their experimental channel, right after {@link #revealed}. */
    @Internal
    public static synchronized void experimental(java.util.Set<String> ids) {
        EXPERIMENTAL = java.util.Set.copyOf(ids);
    }

    /**
     * The mods {@code id} is entangled with: those its {@code entangles} lists that are here, in a
     * version it accepts, and that load before it. Empty for any other mod, or one that isn't here.
     *
     * @since 1.1.0
     */
    public static List<String> entangled(String id) {
        require();
        return entangled.getOrDefault(id, List.of());
    }

    /** Loader use only: who's entangled with whom, right after {@link #revealed}. */
    @Internal
    public static synchronized void entangle(Map<String, List<String>> links) {
        Map<String, List<String>> copy = new LinkedHashMap<>();
        links.forEach((k, v) -> copy.put(k, List.copyOf(v)));
        entangled = java.util.Collections.unmodifiableMap(copy);
    }

    private static final java.util.Map<Path, Path> STAND_INS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Loader use only: classes from {@code standIn} belong to the mod in {@code modJar}. The Java
     * agent copies a baked variant into a jar of its own, and its classes are still the mod's.
     */
    @Internal
    public static void standIn(Path standIn, Path modJar) {
        STAND_INS.put(standIn.toAbsolutePath().normalize(), modJar.toAbsolutePath().normalize());
    }

    private static final List<String> ALONGSIDE = new java.util.concurrent.CopyOnWriteArrayList<>();

    /**
     * Says what runs alongside MiracleLoader, for the title screen's version line, after
     * MiracleLoader's version (since 1.42): a bridge names itself, as OPWGB says "FabricMC via
     * OPWGB" when it runs a Fabric mod. Once each, in the order said; from transform() or later.
     */
    public static void alongside(String what) {
        java.util.Objects.requireNonNull(what, "what");
        if (!ALONGSIDE.contains(what)) {
            ALONGSIDE.add(what);
        }
    }

    /** What runs alongside MiracleLoader, as {@link #alongside(String)} was told. */
    public static List<String> alongside() {
        return List.copyOf(ALONGSIDE);
    }

    /** Loader use only: called once RGCT is frozen, right before the first onLaunch(). */
    @Internal
    public static void launch() {
        require();
        launched = true;
    }

    /** Loader use only: called once, before any mod code runs. */
    @Internal
    public static synchronized void revealed(List<Mod> loaded, Game running) {
        if (mods != null) {
            throw new IllegalStateException("Mods were already revealed. Nice try.");
        }
        Map<String, Mod> m = new LinkedHashMap<>();
        loaded.forEach(x -> m.put(x.id(), x));
        game = running;
        mods = m;
    }

    private static Map<String, Mod> require() {
        Map<String, Mod> m = mods;
        if (m == null) {
            throw new IllegalStateException("MiracleLoader hasn't discovered mods yet (or isn't running at all).");
        }
        return m;
    }
}
