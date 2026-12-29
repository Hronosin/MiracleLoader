package io.github.hronosin.miracle.opwgb.translate;

import io.github.hronosin.miracle.opwgb.read.Dig;
import io.github.hronosin.miracle.opwgb.read.Json;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Jar-in-jar: the jars a Fabric mod carries inside (those its {@code fabric.mod.json} lists, wherever they are in it), out where the loader
 * can see them, as Fabric Loader would. A nested Fabric mod is translated like any other; a plain
 * library (no {@code fabric.mod.json}) becomes a MiracleLoader library mod as it is. Each id once,
 * its newest version, unless a jar of {@code mods/} has it already. What Miracle Embroidery is to
 * bring (Fabric API's modules) and what OPWGB stands in for (MixinExtras) stay inside.
 */
public final class Nested {

    private Nested() {
    }

    /**
     * In the folder of the jars let out: which mod carries each (since 1.47), "{@code <jar name
     * without .jar> <id>}" a line; a translation of one is named starting with its name.
     */
    public static final String PARENTS = "parents.txt";

    /** What Fabric Loader accepts as a mod id. */
    private static final String FABRIC_ID = "[a-z][a-z0-9_-]{1,63}";

    /** One jar found inside another: its id and version, whether it's a Fabric mod, and its bytes. */
    private record Found(String id, String version, boolean fabric, byte[] bytes, String from) {
    }

    /**
     * The jars {@code jars} carry inside, each id's newest, written to {@code dir} (named by their
     * content: unchanged ones aren't written again). Fabric mods are for translating, the rest are
     * library mods already. Jars of {@code dir} no longer needed are deleted.
     */
    public static List<Path> unpack(List<Path> jars, Path dir) throws IOException {
        Map<String, Found> best = new LinkedHashMap<>();
        Set<String> top = new java.util.HashSet<>();
        Map<Path, String> ids = new LinkedHashMap<>();
        for (Path jar : jars) {
            Found self = found(jar.getFileName().toString(), Files.readAllBytes(jar), "mods/");
            if (self != null) {
                top.add(self.id());
                ids.put(jar, self.id());
            }
        }
        for (Path jar : jars) {
            // from: the mod carrying it, by its id (since 1.47: what Fabric's getContainingMod answers)
            dig(Files.readAllBytes(jar), ids.getOrDefault(jar, jar.getFileName().toString()), best, 0);
        }
        Files.createDirectories(dir);
        List<Path> out = new ArrayList<>();
        Set<String> keep = new java.util.HashSet<>(Set.of(PARENTS));
        StringBuilder parents = new StringBuilder("# OPWGB: which mod carries each jar let out here (the jar's name, without .jar; the mod's id)\n");
        for (Found f : best.values()) {
            if (top.contains(f.id())) {
                continue;                               // mods/ has it: that one
            }
            byte[] bytes = f.fabric() ? f.bytes() : library(f);
            Path p = dir.resolve(f.id() + "-" + hash(bytes).substring(0, 12) + ".jar");
            keep.add(p.getFileName().toString());
            if (!Files.isRegularFile(p)) {
                Path tmp = dir.resolve(p.getFileName() + ".tmp");
                Files.write(tmp, bytes);
                Files.move(tmp, p, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            out.add(p);
            if (f.from().matches(FABRIC_ID)) {
                parents.append(p.getFileName().toString().replaceFirst("\\.jar$", "")).append(' ').append(f.from()).append('\n');
            }
        }
        Path list = dir.resolve(PARENTS);
        if (!Files.isRegularFile(list) || !Files.readString(list).contentEquals(parents)) {
            Files.writeString(list, parents);
        }
        try (var s = Files.list(dir)) {
            for (Path old : s.filter(p -> !keep.contains(p.getFileName().toString())).toList()) {
                Files.deleteIfExists(old);
            }
        }
        return out;
    }

    private static void dig(byte[] jar, String from, Map<String, Found> best, int depth) throws IOException {
        if (depth > 8) {
            return;
        }
        Set<String> carried = Dig.carried(jar);
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                String n = e.getName();
                if (!carried.contains(n)) {
                    continue;
                }
                byte[] inner = z.readAllBytes();
                Found f = found(n.substring(n.lastIndexOf('/') + 1), inner, from);
                if (f == null || provided(f.id()) && !(fabricApiModule(f.id()) && borrowed(f.id(), inner))) {
                    continue;
                }
                Found had = best.get(f.id());
                if (had == null || newer(f.version(), had.version())) {
                    best.put(f.id(), f);
                }
                dig(inner, f.id(), best, depth + 1);
            }
        }
    }

    /** What isn't for OPWGB to bring: Fabric API (Miracle Embroidery's), Fabric Loader, MixinExtras (OPWGB stands in). */
    static boolean provided(String id) {
        return id.equals("fabricloader") || id.equals("fabric-api") || fabricApiModule(id) || id.equals("fabric")
                || id.equals("mixinextras") || id.startsWith("mixinextras-");
    }

    /**
     * Fabric API's modules Miracle Embroidery leaves to Fabric API itself (since OPWGB 1.7): with
     * Embroidery given, one none of whose API classes ({@code net/fabricmc/fabric/api/}) Embroidery
     * has is translated like any mod, so the mods that need it find it, Fabric API's own code
     * running on RGCT. Not the ones whose role Embroidery takes as a whole, or that a game has no
     * use for: registry sync (Embroidery freezes the registries), Indigo (Embroidery's Applique is
     * the renderer), data generation, crash report info. Without Embroidery: none.
     */
    static boolean borrowed(String id, byte[] module) throws IOException {
        if (UNBORROWED.contains(id)) {
            return false;
        }
        ClassLoader own = Translator.standIns() != null ? Translator.standIns() : Nested.class.getClassLoader();
        if (own.getResource(Translator.EMBROIDERY_MARK) == null) {
            return false;
        }
        boolean any = false;
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(module))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                String n = e.getName();
                if (n.startsWith("net/fabricmc/fabric/api/") && n.endsWith(".class")) {
                    any = true;
                    if (own.getResource(n) != null) {
                        return false;                   // Embroidery's, if only in part
                    }
                }
            }
        }
        return any;
    }

    private static final Set<String> UNBORROWED = Set.of("fabric-registry-sync-v0", "fabric-renderer-indigo",
            "fabric-data-generation-api-v1", "fabric-crash-report-info-v1", "fabric-api-base");

    /** Whether a jar of mods/ is Fabric API's whole ({@code fabric-api}): only what it carries is for translating. */
    public static boolean container(Path jar) throws IOException {
        Found f = found(jar.getFileName().toString(), Files.readAllBytes(jar), "mods/");
        return f != null && f.id().equals("fabric-api");
    }

    /** Whether a jar is one of Fabric API's modules, by its {@code fabric.mod.json}'s id: the translator's class path takes it. */
    public static boolean module(Path jar) throws IOException {
        Found f = found(jar.getFileName().toString(), Files.readAllBytes(jar), "mods/");
        return f != null && f.fabric() && fabricApiModule(f.id());
    }

    /** One of Fabric API's modules ({@code fabric-networking-api-v1}, {@code fabric-api-base}), not another mod named fabric-something (Fabric Language Kotlin). */
    static boolean fabricApiModule(String id) {
        return id.startsWith("fabric-") && (id.matches("fabric-.*-v\\d+") || id.equals("fabric-api-base")
                || id.equals("fabric-renderer-indigo"));
    }

    /** A jar's id and version: its {@code fabric.mod.json}'s, or, for a plain library, its file name's. */
    private static Found found(String file, byte[] bytes, String from) throws IOException {
        byte[] meta = null;
        boolean miracle = false;
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                if (e.getName().equals("fabric.mod.json")) {
                    meta = z.readAllBytes();
                } else if (e.getName().equals("miracle.mod.toml")) {
                    miracle = true;
                }
            }
        }
        if (miracle) {
            return null;                                // ours already: nothing to say about it
        }
        if (meta != null) {
            Object mod = Json.parse(new String(meta, StandardCharsets.UTF_8));
            String id = Json.str(mod, "id");
            String version = Json.str(mod, "version");
            if (id == null || !id.matches(FABRIC_ID)) {
                // Fabric refuses such an id too. Ours names a file: "../../x" would write anywhere.
                return null;
            }
            return new Found(id, version == null ? "0" : version, true, bytes, from);
        }
        String base = file.replaceFirst("\\.jar$", "");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(.*?)-(\\d[\\w.+-]*)$").matcher(base);
        String name = m.matches() ? m.group(1) : base;
        String version = m.matches() ? m.group(2) : "0";
        String id = name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_-]", "-");
        if (!id.matches("[a-z].*")) {
            id = "lib-" + id;
        }
        if (id.length() > 64) {
            id = id.substring(0, 64);
        }
        return new Found(id, version, false, bytes, from);
    }

    /** A plain library, as a MiracleLoader library mod: the same jar, with a {@code miracle.mod.toml}. */
    private static byte[] library(Found f) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(f.bytes()))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                String n = e.getName();
                boolean signature = n.startsWith("META-INF/") && n.indexOf('/', 9) < 0
                        && (n.endsWith(".SF") || n.endsWith(".RSA") || n.endsWith(".DSA") || n.endsWith(".EC"));
                if (!e.isDirectory() && !signature) {
                    entries.put(n, z.readAllBytes());
                }
            }
        }
        entries.put("miracle.mod.toml", ("# A library " + f.from() + " carried inside (jar-in-jar), let out by OPWGB\n"
                + "id = \"" + f.id() + "\"\n"
                + "name = \"" + f.id() + "\"\n"
                + "version = \"" + f.version().replace("\"", "") + "\"\n"
                + "library = true\n").getBytes(StandardCharsets.UTF_8));
        return Translator.zip(entries);
    }

    /** Whether version {@code a} is newer than {@code b}: by their numbers, part by part. */
    static boolean newer(String a, String b) {
        String[] x = a.split("[^0-9]+");
        String[] y = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            long p = i < x.length && !x[i].isEmpty() ? parse(x[i]) : 0;
            long q = i < y.length && !y[i].isEmpty() ? parse(y[i]) : 0;
            if (p != q) {
                return p > q;
            }
        }
        return false;
    }

    private static long parse(String digits) {
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException e) {
            return Long.MAX_VALUE;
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
