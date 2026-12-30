package io.github.hronosin.miracle;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.jar.JarFile;
import java.util.stream.Stream;

/**
 * Mods of other loaders (since 1.21): a jar in {@code mods/} without {@code miracle.mod.toml} but
 * with {@code fabric.mod.json} is a Fabric mod. With OPWGB in {@code mods/} (Old Problems Will Go
 * Back), its translator makes a MiracleLoader mod of it, once: the result waits in
 * {@code .miracle/translated/} next to {@code mods/}, until the jar, OPWGB or the game changes. The
 * translator runs in a class loader of its own, before any mod's classes can load.
 */
final class Foreign {

    static final String FABRIC = "fabric.mod.json";
    static final String OPWGB = "opwgb";
    static final String EMBROIDERY = "miracle-embroidery";
    private static final String TRANSLATOR = "io.github.hronosin.miracle.opwgb.translate.Translator";
    private static final String NESTED = "io.github.hronosin.miracle.opwgb.translate.Nested";

    private Foreign() {
    }

    /** Whether a jar is another loader's mod: Fabric's file, and not ours. */
    static boolean isForeign(Path jar) {
        try (JarFile jf = new JarFile(jar.toFile())) {
            return jf.getJarEntry(ModDiscovery.METADATA_FILE) == null && jf.getJarEntry(FABRIC) != null;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * The Fabric mods of {@code mods/}, translated: their jars, for discovery to read as any
     * other mod's. Without OPWGB, none, with a word for each. A mod that can't be translated
     * (yet) stops the start, naming what's in the way, as every other mod that can't run does.
     */
    static List<Path> translate(Path modsDir, Host host, String gameId) throws IOException {
        if (!Files.isDirectory(modsDir)) {
            return List.of();
        }
        List<Path> foreign = new ArrayList<>();
        Path opwgb = null;
        Path embroidery = null;             // Fabric API's stand-ins: the translator sees what they bring
        for (Path jar : ModDiscovery.jarsIn(modsDir, false)) {
            if (isForeign(jar)) {
                foreign.add(jar);
            } else {
                String id = idOf(jar);
                if (opwgb == null && OPWGB.equals(id)) {
                    opwgb = jar;
                } else if (embroidery == null && EMBROIDERY.equals(id)) {
                    embroidery = jar;
                }
            }
        }
        if (foreign.isEmpty()) {
            return List.of();
        }
        if (opwgb == null) {
            for (Path jar : foreign) {
                Log.warn(jar.getFileName() + " is a Fabric mod. MiracleLoader runs it through OPWGB (Old Problems Will Go Back):"
                        + " put opwgb.jar in mods/ too. Until then, skipping it.");
            }
            return List.of();
        }

        Path cache = modsDir.toAbsolutePath().normalize().resolveSibling(".miracle").resolve("translated");
        Files.createDirectories(cache);
        // the loader's own RGCT judges what translates (since 1.40), so a newer loader makes its refusals again (1.50)
        String opwgbHash = hashOf(opwgb).substring(0, 8)
                + (embroidery == null ? "" : hashOf(embroidery).substring(0, 4)) + loaderStamp();
        Function<String, byte[]> game = name -> bytes(host, name);
        List<Path> out = new ArrayList<>();
        List<String> refused = new ArrayList<>();
        Set<String> keep = new HashSet<>(Set.of("nested"));
        List<URL> urls = new ArrayList<>(List.of(opwgb.toUri().toURL()));
        if (embroidery != null) {
            // its variant for this game first, as the game will load it (since 1.49): what changed shape is the running version's
            urls.add(java.net.URI.create("jar:" + embroidery.toUri() + "!/META-INF/miracle/baked/" + gameId + "/").toURL());
            urls.add(embroidery.toUri().toURL());
        }
        // and the loader's own RGCT, a copy of its own: the translator puts the plan it writes to it, as the game
        // will (since 1.40), so what RGCT refuses is refused when translating
        java.security.CodeSource own = Foreign.class.getProtectionDomain().getCodeSource();
        if (own != null) {
            urls.add(own.getLocation());
        }
        URL[] translator = urls.toArray(URL[]::new);
        List<Path> modules = new ArrayList<>();            // Fabric API's own modules, borrowed (since 1.29.1)
        try (URLClassLoader unpacking = new URLClassLoader(translator, ClassLoader.getPlatformClassLoader())) {
            // jar-in-jar: what the mods carry inside, let out; Fabric mods among them translated too
            List<Path> nested = unpack(unpacking, opwgb, foreign, cache.resolve("nested"));
            for (Path jar : nested) {
                if (isForeign(jar)) {
                    foreign.add(jar);
                } else {
                    out.add(jar);              // a plain library: a library mod already
                }
            }
            // Fabric API's whole is only what it carries; its modules Embroidery leaves to it come first
            List<Path> containers = new ArrayList<>();
            for (Path jar : foreign) {
                if (call(unpacking, "container", jar)) {
                    containers.add(jar);
                } else if (call(unpacking, "module", jar)) {
                    modules.add(jar);
                }
            }
            foreign.removeAll(containers);
            foreign.removeAll(modules);
        }
        // The other Fabric mods' classes in sight too (since 1.43): a mixin of one into another's
        // (Iris into Sodium) is translated against them, as Mixin applies it when both are there
        List<Path> seen = new ArrayList<>(foreign);
        seen.addAll(out);
        Others others = new Others(seen);
        // The modules, translated with each other's classes in sight; one that can't be is left
        // out with a word (a mod needing it says so itself), and the rest again without it
        Translation t = new Translation(opwgb, game, cache, gameId, keep, others);
        List<Path> borrowed = new ArrayList<>(modules);
        Map<Path, Path> modulesDone = new java.util.LinkedHashMap<>();
        for (boolean again = true; again && !borrowed.isEmpty(); ) {
            again = false;
            modulesDone.clear();
            String set = opwgbHash + "+" + setHash(borrowed);
            try (URLClassLoader isolated = loader(translator, borrowed)) {
                for (Path jar : List.copyOf(borrowed)) {
                    Path done = t.run(isolated, jar, set);
                    if (done == null) {
                        borrowed.remove(jar);
                        again = true;
                    } else {
                        modulesDone.put(jar, done);
                    }
                }
            }
        }
        for (Path jar : modules) {
            if (!borrowed.contains(jar)) {
                Log.warn("OPWGB: Fabric API's " + jar.getFileName().toString().replaceFirst("-[0-9a-f]{12}\\.jar$", "")
                        + " can't come back yet (" + t.firstWhy(jar) + "); left out");
            }
        }
        out.addAll(modulesDone.values());
        String set = borrowed.isEmpty() ? opwgbHash : opwgbHash + "+" + setHash(borrowed);
        try (URLClassLoader isolated = loader(translator, borrowed)) {
            for (Path jar : foreign) {
                Path done = t.run(isolated, jar, set);
                if (done != null) {
                    out.add(done);
                } else {
                    refused.add(jar.getFileName() + ", for:\n      " + String.join("\n      ", t.why(jar)));
                }
            }
        }
        others.close();
        try (Stream<Path> s = Files.list(cache)) {
            for (Path old : s.filter(p -> !keep.contains(p.getFileName().toString())).toList()) {
                Files.deleteIfExists(old);   // translations of jars that are gone, or of an older OPWGB
            }
        }
        if (!refused.isEmpty()) {
            throw new MiracleFailure((refused.size() == 1 ? "A Fabric mod" : refused.size() + " Fabric mods")
                    + " can't come back yet (OPWGB's translator can't do everything they ask). Take "
                    + (refused.size() == 1 ? "it" : "them") + " out of mods/, or wait for a newer OPWGB:\n  - "
                    + String.join("\n  - ", refused));
        }
        return out;
    }

    /** The translator's class loader: OPWGB's (and Embroidery's) jars, and the borrowed modules'. */
    private static URLClassLoader loader(URL[] translator, List<Path> borrowed) throws IOException {
        List<URL> urls = new ArrayList<>(List.of(translator));
        for (Path p : borrowed) {
            urls.add(p.toUri().toURL());
        }
        return new URLClassLoader(urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader());
    }

    /** A short hash of which modules are borrowed: a translation made with other ones is made again. */
    private static String setHash(List<Path> borrowed) {
        return hash(borrowed.stream().map(p -> p.getFileName().toString()).sorted()
                .reduce("", (a, b) -> a + "\n" + b).getBytes(StandardCharsets.UTF_8)).substring(0, 6);
    }

    /** Translating one jar, once: its result waits in the cache under a key of the jar, OPWGB, what it sees and the game. */
    private static final class Translation {
        private final Path opwgb;
        private final Function<String, byte[]> game;
        private final Path cache;
        private final String gameId;
        private final Set<String> keep;
        private final Map<Path, Path> whys = new java.util.HashMap<>();
        private final Others others;

        Translation(Path opwgb, Function<String, byte[]> game, Path cache, String gameId, Set<String> keep, Others others) {
            this.opwgb = opwgb;
            this.game = game;
            this.cache = cache;
            this.gameId = gameId;
            this.keep = keep;
            this.others = others;
        }

        /** The translated jar, or null when it can't be ({@link #why}). */
        Path run(ClassLoader isolated, Path jar, String seen) throws IOException {
            String base = jar.getFileName().toString().replaceFirst("\\.jar$", "");
            String key = base + "-" + hashOf(jar).substring(0, 12) + "-" + seen + "-" + gameId.replaceAll("[^A-Za-z0-9._-]", "_");
            Path done = cache.resolve(key + ".jar");
            Path why = cache.resolve(key + ".why.txt");
            Path sees = cache.resolve(key + ".sees.txt");
            keep.add(done.getFileName().toString());
            keep.add(why.getFileName().toString());
            keep.add(sees.getFileName().toString());
            if ((Files.isRegularFile(done) || Files.isRegularFile(why)) && !others.same(sees, jar)) {
                // made against other mods that changed, or without one that's here now: made again
                Files.deleteIfExists(done);
                Files.deleteIfExists(why);
            }
            if (!Files.isRegularFile(done) && !Files.isRegularFile(why)) {
                Set<String> hits = new java.util.TreeSet<>();
                Set<String> misses = new java.util.TreeSet<>();
                Function<String, byte[]> game = name -> {
                    byte[] b = this.game.apply(name);
                    return b != null ? b : others.bytes(name, jar, hits, misses);
                };
                Method translate;
                try {
                    translate = Class.forName(TRANSLATOR, true, isolated).getMethod("translate", Path.class, Path.class, Function.class);
                } catch (ReflectiveOperationException e) {
                    throw new MiracleFailure(opwgb.getFileName() + " has no translator (" + TRANSLATOR
                            + "): an OPWGB from before 1.21? Take a newer one.", e);
                }
                Log.info("OPWGB: translating " + jar.getFileName() + " (once; then it waits in " + cache + ")");
                String problems;
                // made under another name, and named the cache's only once what it saw is written too (1.50): a start
                // stopped halfway leaves nothing that looks finished, and no translation without its .sees.txt
                Path part = cache.resolve(key + ".part");
                try {
                    problems = (String) translate.invoke(null, jar, part, game);
                } catch (ReflectiveOperationException e) {
                    Throwable cause = e.getCause() != null ? e.getCause() : e;
                    throw new MiracleFailure("OPWGB failed translating " + jar.getFileName(), cause);
                }
                Files.deleteIfExists(sees);
                if (!hits.isEmpty() || !misses.isEmpty()) {
                    List<String> lines = new ArrayList<>();
                    hits.forEach(h -> lines.add("hit " + h));
                    misses.forEach(m -> lines.add("miss " + m));
                    settle(sees, String.join("\n", lines) + "\n");
                }
                if (problems != null) {
                    Files.deleteIfExists(part);
                    settle(why, problems + "\n");
                } else if (Files.isRegularFile(part)) {
                    Files.move(part, done, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                            java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                }
            }
            if (Files.isRegularFile(done)) {
                return done;
            }
            whys.put(jar, why);
            return null;
        }

        /** Why a jar can't be translated, a reason a line. */
        List<String> why(Path jar) throws IOException {
            Path why = whys.get(jar);
            return why == null ? List.of() : Files.readAllLines(why, StandardCharsets.UTF_8).stream().filter(l -> !l.isBlank()).toList();
        }

        String firstWhy(Path jar) throws IOException {
            List<String> w = why(jar);
            String first = w.isEmpty() ? "?" : w.getFirst();
            return first.length() > 160 ? first.substring(0, 160) + "..." : first;
        }
    }

    /**
     * The Fabric mods' classes (and their libraries'), for the translator to see beside the game's
     * (since 1.43). A translation notes what it found in which other jar ({@code hit} and the jar's
     * hash) and what it looked for in vain ({@code miss} and the class), in {@code <key>.sees.txt}:
     * it's made again when one of those jars is gone or changed, or a missing class is here now.
     */
    static final class Others implements AutoCloseable {
        private final Map<String, Path> where = new java.util.HashMap<>();
        private final Map<Path, String> hashes = new java.util.HashMap<>();
        private final Map<Path, java.util.zip.ZipFile> open = new java.util.HashMap<>();

        Others(List<Path> jars) throws IOException {
            for (Path jar : jars) {
                hashes.put(jar, hashOf(jar).substring(0, 12));
                try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(jar.toFile())) {
                    z.stream().map(java.util.zip.ZipEntry::getName)
                            .filter(n -> n.endsWith(".class") && !n.startsWith("META-INF/") && !n.endsWith("module-info.class"))
                            .forEach(n -> where.putIfAbsent(n.substring(0, n.length() - ".class".length()), jar));
                }
            }
        }

        /** Fabric's, Mixin's and MixinExtras' classes: OPWGB's own, whatever another jar nests of them. */
        private static boolean opwgbs(String name) {
            return name.startsWith("org/spongepowered/") || name.startsWith("com/llamalad7/mixinextras/")
                    || name.startsWith("net/fabricmc/");
        }

        /** Another jar's class, noted as a hit; or null, a class no jar has noted as a miss ({@code asking}'s own: neither). */
        byte[] bytes(String name, Path asking, Set<String> hits, Set<String> misses) {
            if (opwgbs(name)) {
                return null;
            }
            Path jar = where.get(name);
            if (jar == null) {
                misses.add(name);
                return null;
            }
            if (jar.equals(asking)) {
                return null;
            }
            try {
                java.util.zip.ZipFile z = open.get(jar);
                if (z == null) {
                    z = new java.util.zip.ZipFile(jar.toFile());
                    open.put(jar, z);
                }
                java.util.zip.ZipEntry e = z.getEntry(name + ".class");
                try (InputStream in = z.getInputStream(e)) {
                    byte[] b = in.readAllBytes();
                    hits.add(hashes.get(jar));
                    return b;
                }
            } catch (IOException e) {
                return null;
            }
        }

        /** Whether what a translation saw of the other jars ({@code sees}) is as it was. */
        boolean same(Path sees, Path asking) throws IOException {
            if (!Files.isRegularFile(sees)) {
                return true;        // it saw nothing but the game: none of these can change it
            }
            java.util.Collection<String> now = hashes.values();
            for (String line : Files.readAllLines(sees, StandardCharsets.UTF_8)) {
                if (line.startsWith("hit ") && !now.contains(line.substring(4))) {
                    return false;
                }
                if (line.startsWith("miss ")) {
                    Path jar = where.get(line.substring(5));
                    if (jar != null && !jar.equals(asking)) {
                        return false;
                    }
                }
            }
            return true;
        }

        @Override
        public void close() {
            for (java.util.zip.ZipFile z : open.values()) {
                try {
                    z.close();
                } catch (IOException e) {
                    // read-only; nothing to lose
                }
            }
            open.clear();
        }
    }

    /** OPWGB's {@code Nested.<what>(jar)}: false for an OPWGB without it. */
    private static boolean call(ClassLoader isolated, String what, Path jar) {
        try {
            return (Boolean) Class.forName(NESTED, true, isolated).getMethod(what, Path.class).invoke(null, jar);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Path> unpack(ClassLoader isolated, Path opwgb, List<Path> jars, Path dir) throws IOException {
        Method unpack;
        try {
            unpack = Class.forName(NESTED, true, isolated).getMethod("unpack", List.class, Path.class);
        } catch (ReflectiveOperationException e) {
            return List.of();                   // an OPWGB from before jar-in-jar: it says so itself, mod by mod
        }
        try {
            return (List<Path>) unpack.invoke(null, List.copyOf(jars), dir);
        } catch (ReflectiveOperationException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new MiracleFailure(opwgb.getFileName() + " failed letting out the jars inside the Fabric mods", cause);
        }
    }

    /** A mod jar's id from its miracle.mod.toml, or null. */
    private static String idOf(Path jar) {
        try (JarFile jf = new JarFile(jar.toFile())) {
            var e = jf.getJarEntry(ModDiscovery.METADATA_FILE);
            if (e == null) {
                return null;
            }
            try (InputStream in = jf.getInputStream(e)) {
                Map<String, Object> toml = MiniToml.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                return toml.get("id") instanceof String id ? id : null;
            }
        } catch (IOException | MiniToml.ParseException e) {
            return null;
        }
    }

    /** A class's bytes, by internal name: the game's and its libraries', else the JDK's. */
    private static byte[] bytes(Host host, String name) {
        URL url = host.findResource(name + ".class");
        boolean game = url != null;
        if (url == null) {
            url = ClassLoader.getSystemResource(name + ".class");
        }
        if (url == null) {
            return null;
        }
        try {
            if (game) {
                return host.read(url);
            }
            try (InputStream in = url.openStream()) {
                return in.readAllBytes();
            }
        } catch (IOException e) {
            return null;
        }
    }

    /** Written beside, then moved in place: a reader sees the old file or the whole new one. */
    private static void settle(Path file, String text) throws IOException {
        Path tmp = file.resolveSibling(file.getFileName() + ".part");
        Files.writeString(tmp, text, StandardCharsets.UTF_8);
        Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
    }

    /** Each jar's SHA-256, read once a start (1.50: it was read twice, for the key and for what others see). */
    private static final Map<String, String> HASHES = new java.util.concurrent.ConcurrentHashMap<>();

    static String hashOf(Path jar) throws IOException {
        Path p = jar.toAbsolutePath().normalize();
        String key = p + "|" + Files.size(p) + "|" + Files.getLastModifiedTime(p).toMillis();
        String h = HASHES.get(key);
        if (h == null) {
            h = hash(Files.readAllBytes(p));
            HASHES.put(key, h);
        }
        return h;
    }

    /** Four hex digits of the loader's own jar (of its version, run from classes). */
    static String loaderStamp() {
        try {
            java.security.CodeSource own = Foreign.class.getProtectionDomain().getCodeSource();
            if (own != null) {
                Path p = Path.of(own.getLocation().toURI());
                if (Files.isRegularFile(p)) {
                    return hashOf(p).substring(0, 4);
                }
            }
        } catch (IOException | java.net.URISyntaxException | RuntimeException e) {
            // fall back to the version
        }
        return hash(MiracleMain.VERSION.getBytes(StandardCharsets.UTF_8)).substring(0, 4);
    }

    private static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
