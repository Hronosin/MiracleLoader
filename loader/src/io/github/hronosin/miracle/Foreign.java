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
        try (Stream<Path> s = Files.list(modsDir)) {
            for (Path jar : s.filter(p -> p.getFileName().toString().endsWith(".jar")).sorted().toList()) {
                if (isForeign(jar)) {
                    foreign.add(jar);
                } else if (opwgb == null && OPWGB.equals(idOf(jar))) {
                    opwgb = jar;
                } else if (embroidery == null && EMBROIDERY.equals(idOf(jar))) {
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
        String opwgbHash = hash(Files.readAllBytes(opwgb)).substring(0, 8)
                + (embroidery == null ? "" : hash(Files.readAllBytes(embroidery)).substring(0, 4));
        Function<String, byte[]> game = name -> bytes(host, name);
        List<Path> out = new ArrayList<>();
        List<String> refused = new ArrayList<>();
        Set<String> keep = new HashSet<>(Set.of("nested"));
        Method translate = null;
        URL[] translator = embroidery == null ? new URL[]{opwgb.toUri().toURL()}
                : new URL[]{opwgb.toUri().toURL(), embroidery.toUri().toURL()};
        try (URLClassLoader isolated = new URLClassLoader(translator, ClassLoader.getPlatformClassLoader())) {
            // jar-in-jar: what the mods carry inside, let out; Fabric mods among them translated too
            List<Path> nested = unpack(isolated, opwgb, foreign, cache.resolve("nested"));
            for (Path jar : nested) {
                if (isForeign(jar)) {
                    foreign.add(jar);
                } else {
                    out.add(jar);              // a plain library: a library mod already
                }
            }
            for (Path jar : foreign) {
                String base = jar.getFileName().toString().replaceFirst("\\.jar$", "");
                String key = base + "-" + hash(Files.readAllBytes(jar)).substring(0, 12) + "-" + opwgbHash + "-" + gameId.replaceAll("[^A-Za-z0-9._-]", "_");
                Path done = cache.resolve(key + ".jar");
                Path why = cache.resolve(key + ".why.txt");
                keep.add(done.getFileName().toString());
                keep.add(why.getFileName().toString());
                if (!Files.isRegularFile(done) && !Files.isRegularFile(why)) {
                    if (translate == null) {
                        try {
                            translate = Class.forName(TRANSLATOR, true, isolated)
                                    .getMethod("translate", Path.class, Path.class, Function.class);
                        } catch (ReflectiveOperationException e) {
                            throw new MiracleFailure(opwgb.getFileName() + " has no translator (" + TRANSLATOR
                                    + "): an OPWGB from before 1.21? Take a newer one.", e);
                        }
                    }
                    Log.info("OPWGB: translating " + jar.getFileName() + " (once; then it waits in " + cache + ")");
                    String problems;
                    try {
                        problems = (String) translate.invoke(null, jar, done, game);
                    } catch (ReflectiveOperationException e) {
                        Throwable cause = e.getCause() != null ? e.getCause() : e;
                        throw new MiracleFailure("OPWGB failed translating " + jar.getFileName(), cause);
                    }
                    if (problems != null) {
                        Files.writeString(why, problems + "\n", StandardCharsets.UTF_8);
                    }
                }
                if (Files.isRegularFile(done)) {
                    out.add(done);
                } else {
                    List<String> lines = Files.readAllLines(why, StandardCharsets.UTF_8);
                    refused.add(jar.getFileName() + ", for:\n      " + String.join("\n      ", lines.stream().filter(l -> !l.isBlank()).toList()));
                }
            }
        }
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
        if (url == null) {
            url = ClassLoader.getSystemResource(name + ".class");
        }
        if (url == null) {
            return null;
        }
        try (InputStream in = url.openStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            return null;
        }
    }

    private static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
