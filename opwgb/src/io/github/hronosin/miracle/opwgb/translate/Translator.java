package io.github.hronosin.miracle.opwgb.translate;

import io.github.hronosin.miracle.opwgb.read.Dig;
import io.github.hronosin.miracle.opwgb.read.Json;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * OPWGB's translator: a Fabric mod's jar in, a MiracleLoader mod's jar out. Its mixins become
 * grafts and a plan of RGCT hooks ({@link Mixins}), its {@code fabric.mod.json} a
 * {@code miracle.mod.toml} whose entrypoint is OPWGB's, and its signature goes (the jar is no
 * longer what was signed). Everything else stays as it was. A mod with anything the translator
 * can't do yet isn't translated at all: half a mod is worse than none.
 */
public final class Translator {

    /** Changes whenever what comes out changes: the loader translates again. */
    public static final String VERSION = "1";

    /** A class Miracle Embroidery's jar has: given to the translator, Fabric API's stand-ins are there. */
    static final String EMBROIDERY_MARK = "io/github/hronosin/miracle/embroidery/Embroidery.class";
    static final String EMBROIDERY_INJECTS = "META-INF/embroidery/injects.txt";

    /** Miracle Embroidery's list of what Fabric API injects into the game, or null without it. */
    private static String injects(ClassLoader own) {
        try (java.io.InputStream in = own.getResourceAsStream(EMBROIDERY_INJECTS)) {
            return in == null ? null : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            return null;
        }
    }

    /** The entrypoint of every translated mod. */
    static final String ENTRYPOINT = "io.github.hronosin.miracle.opwgb.run.Translated";

    private Translator() {
    }

    /** What came out: the mod's id, the translated jar's entries, and what's in the way (empty when translated). */
    public record Result(String id, String name, String version, Map<String, byte[]> entries, List<String> problems) {
    }

    /**
     * Translates the Fabric mod at {@code in} into a MiracleLoader mod at {@code out}. Returns
     * null when done, or why not, one reason a line. {@code game}: a class's bytes by internal
     * name (the game's, its libraries', the JDK's), or null.
     */
    public static String translate(Path in, Path out, Function<String, byte[]> game) throws IOException {
        Result r = translate(in.getFileName().toString(), Files.readAllBytes(in), game);
        if (!r.problems().isEmpty()) {
            return String.join("\n", r.problems());
        }
        Path tmp = out.resolveSibling(out.getFileName() + ".tmp");
        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.write(tmp, zip(r.entries()));
        Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING);
        return null;
    }

    public static Result translate(String file, byte[] bytes, Function<String, byte[]> game) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                if (!e.isDirectory()) {
                    entries.put(e.getName(), z.readAllBytes());
                }
            }
        }
        byte[] meta = entries.get("fabric.mod.json");
        if (meta == null) {
            throw new IOException(file + " has no fabric.mod.json: not a Fabric mod");
        }
        Object mod = Json.parse(new String(meta, StandardCharsets.UTF_8));
        String id = Json.str(mod, "id");
        String name = Json.str(mod, "name") != null ? Json.str(mod, "name") : id;
        String version = Json.str(mod, "version") != null ? Json.str(mod, "version") : "0.0.0";
        List<String> problems = new ArrayList<>();
        if (id != null && "client".equals(Json.str(mod, "environment")) && Dig.dedicatedServer(game)) {
            // a client mod on a dedicated server: Fabric leaves it out, and so does its translation
            Map<String, byte[]> out = new LinkedHashMap<>();
            out.put("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\nCreated-By: OPWGB (MiracleLoader)\r\n\r\n".getBytes(StandardCharsets.UTF_8));
            out.put("miracle.mod.toml", toml(mod, id, name, version, false).getBytes(StandardCharsets.UTF_8));
            out.put("META-INF/opwgb/plan.txt", ("# OPWGB " + VERSION + ": " + file + " is a client mod (environment: client),"
                    + " left out on a dedicated server as under Fabric\nclient-only\n").getBytes(StandardCharsets.UTF_8));
            return new Result(id, name, version, out, List.of());
        }
        if (id == null || !id.matches("[a-z][a-z0-9_-]{1,63}")) {
            problems.add("its id '" + id + "' isn't one MiracleLoader takes");
            return new Result(id, name, version, entries, problems);
        }

        // what the reader says is missing
        Dig.Jar dug = Dig.jar(file, bytes, game);
        for (Dig.Item i : dug.issues()) {
            if (i.verdict() == Dig.Verdict.NEEDS) {
                problems.add(i.what() + " " + i.member() + ": " + i.rgct());
            }
        }
        for (Dig.Mixin m : dug.mixins()) {
            for (Dig.Item i : m.items()) {
                if (i.verdict() == Dig.Verdict.NEEDS) {
                    problems.add(m.name().substring(m.name().lastIndexOf('.') + 1) + ": " + i.what()
                            + (i.member().isEmpty() ? "" : " " + i.member()) + ": " + i.rgct());
                }
            }
        }
        // what of Fabric Loader, Mixin's runtime and Fabric API it names: OPWGB's and Miracle Embroidery's
        // stand-ins (whichever this translator was given) must have each class, and each member it calls
        Set<String> fabricApi = new TreeSet<>();
        Set<String> fabricApiMissing = new TreeSet<>();
        Set<String> missing = new TreeSet<>();
        ClassLoader own = Translator.class.getClassLoader();
        boolean embroidery = own.getResource(EMBROIDERY_MARK) != null;
        dug.apis().forEach((who, classes) -> {
            boolean api = who.startsWith("Fabric API");
            if (api) {
                fabricApi.add(who.substring(who.indexOf(':') + 1).strip());
            }
            for (String c : classes) {
                if (own.getResource(c + ".class") == null) {
                    (api ? fabricApiMissing : missing).add(c.replace('/', '.'));
                }
            }
        });
        if (!fabricApi.isEmpty() && !embroidery) {
            problems.add("it needs Fabric API (" + String.join(", ", fabricApi) + "), which is Miracle Embroidery's to bring:"
                    + " put miracle-embroidery.jar into mods/ too");
        } else if (!fabricApiMissing.isEmpty()) {
            problems.add("it needs of Fabric API what Miracle Embroidery doesn't bring yet: " + String.join(", ", fabricApiMissing));
        }
        if (!missing.isEmpty()) {
            problems.add("it names " + String.join(", ", missing) + ", which OPWGB doesn't stand in for yet");
        }
        if (fabricApi.isEmpty() || embroidery) {
            Set<String> members = Members.missing(entries, own);
            if (!members.isEmpty()) {
                problems.add("it calls " + String.join(", ", members) + ", which " + (fabricApi.isEmpty() ? "OPWGB" : "OPWGB and Miracle Embroidery")
                        + " don't stand in for yet");
            }
        }
        if (embroidery) {
            Set<String> injected = Members.injected(entries, new Game(entries, game), injects(own), own);
            if (!injected.isEmpty()) {
                problems.add("it calls " + String.join(", ", injected) + ", which Fabric API adds to the game and Miracle"
                        + " Embroidery doesn't yet");
            }
        }

        // entrypoints
        List<String> plan = new ArrayList<>();
        plan.add("# OPWGB " + VERSION + ": what " + file + "'s mixins became");
        if (Json.get(mod, "entrypoints") instanceof Map<?, ?> eps) {
            for (var e : eps.entrySet()) {
                String side = String.valueOf(e.getKey());
                for (Object v : Json.arr(e.getValue())) {
                    String value = v instanceof Map<?, ?> m ? String.valueOf(m.get("value")) : String.valueOf(v);
                    plan.add(String.join("\t", "entry", side, value));
                }
            }
        }

        // the access widener: what of the game it opens, and interfaces put on game classes
        String awFile = Json.str(mod, "accessWidener");
        if (awFile != null && entries.get(awFile) != null) {
            io.github.hronosin.miracle.opwgb.read.Widener.Result w =
                    io.github.hronosin.miracle.opwgb.read.Widener.read(new String(entries.get(awFile), StandardCharsets.UTF_8));
            for (io.github.hronosin.miracle.opwgb.read.Widener.Line l : w.lines()) {
                String cls = l.cls().replace('/', '.');
                if (l.how().equals("inject")) {
                    boolean gameOwn = !entries.containsKey(l.member() + ".class") && game != null && game.apply(l.member()) != null;
                    plan.add(String.join("\t", gameOwn ? "implement" : "inject-interface", cls, l.member().replace('/', '.')));
                } else {
                    plan.add(String.join("\t", "sesame", l.how(), cls, l.member() == null ? "-" : l.member(),
                            l.desc() == null ? "-" : l.desc()));
                }
            }
        }

        // mixins
        Set<String> grafts = new LinkedHashSet<>();
        List<Object[]> todo = new ArrayList<>();
        for (Object c : Json.arr(Json.get(mod, "mixins"))) {
            String cfgFile = c instanceof Map<?, ?> m ? String.valueOf(m.get("config")) : String.valueOf(c);
            String env = c instanceof Map<?, ?> m && m.get("environment") != null ? String.valueOf(m.get("environment")) : "*";
            byte[] cfg = entries.get(cfgFile);
            if (cfg == null) {
                continue;                       // the reader said so
            }
            Object conf = Json.parse(new String(cfg, StandardCharsets.UTF_8));
            String pkg = Json.str(conf, "package") == null ? "" : Json.str(conf, "package");
            String plugin = Json.str(conf, "plugin");
            int defaultRequire = Json.get(conf, "injectors", "defaultRequire") instanceof Number n ? n.intValue() : 0;
            todo.add(new Object[]{"config", cfgFile, pkg, plugin});
            for (String list : List.of("mixins", "client", "server")) {
                for (Object n : Json.arr(Json.get(conf, list))) {
                    String cls = (pkg.isEmpty() ? "" : pkg + ".") + n;
                    String internal = cls.replace('.', '/');
                    String side = list.equals("mixins") ? (env.equals("*") ? "common" : env) : list;
                    byte[] cb = entries.get(internal + ".class");
                    if (cb == null) {
                        continue;               // the reader said so
                    }
                    Dig.Mixin dm = dug.mixins().stream().filter(x -> x.name().equals(cls)).findFirst().orElse(null);
                    if (dm == null) {
                        continue;
                    }
                    for (int i = 0; i < dm.targets().size(); i++) {
                        grafts.add(Mixins.graftName(internal, i, dm.targets().size()));
                    }
                    todo.add(new Object[]{"mixin", internal, cb, side, dm, defaultRequire});
                }
            }
        }
        Mixins mixins = new Mixins(new Game(entries, game), id, grafts);
        for (Object[] t : todo) {
            if (t[0].equals("config")) {
                mixins.plan.add(String.join("\t", "config", (String) t[1], (String) t[2], t[3] == null ? "-" : (String) t[3]));
                continue;
            }
            Dig.Mixin dm = (Dig.Mixin) t[4];
            if (dm.accessor()) {
                mixins.accessor((String) t[1], (byte[]) t[2], (String) t[3], dm.targets(), (Integer) t[5]);
            } else {
                mixins.classMixin((String) t[1], (byte[]) t[2], (String) t[3], dm.targets(), (Integer) t[5]);
            }
        }
        entries.forEach((n, b) -> {
            if (n.endsWith(".class") && !n.startsWith("META-INF/")) {
                mixins.others(n, b);
            }
        });
        problems.addAll(mixins.problems);
        plan.addAll(mixins.opens);
        plan.addAll(mixins.plan);
        if (!problems.isEmpty()) {
            return new Result(id, name, version, entries, problems.stream().distinct().toList());
        }

        // the jar that comes out
        Map<String, byte[]> out = new LinkedHashMap<>();
        out.put("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\nCreated-By: OPWGB (MiracleLoader)\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        for (var e : entries.entrySet()) {
            String n = e.getKey();
            if (n.equals("META-INF/MANIFEST.MF") || n.startsWith("META-INF/") && n.indexOf('/', 9) < 0
                    && (n.endsWith(".SF") || n.endsWith(".RSA") || n.endsWith(".DSA") || n.endsWith(".EC") || n.startsWith("META-INF/SIG-"))) {
                continue;                       // the signature: the jar isn't what was signed any more
            }
            if (n.startsWith("META-INF/jars/") && n.endsWith(".jar")) {
                continue;                       // jar-in-jar: let out by the loader (Nested), each its own mod
            }
            out.put(n, mixins.classes.getOrDefault(n, e.getValue()));
        }
        mixins.classes.forEach(out::putIfAbsent);
        out.put("miracle.mod.toml", toml(mod, id, name, version, !fabricApi.isEmpty()).getBytes(StandardCharsets.UTF_8));
        out.put("META-INF/opwgb/plan.txt", (String.join("\n", plan) + "\n").getBytes(StandardCharsets.UTF_8));
        return new Result(id, name, version, out, List.of());
    }

    /** The mod's {@code miracle.mod.toml}: who it is, from {@code fabric.mod.json}, run by OPWGB. */
    static String toml(Object mod, String id, String name, String version, boolean embroidery) {
        List<String> authors = new ArrayList<>();
        for (Object a : Json.arr(Json.get(mod, "authors"))) {
            authors.add(a instanceof Map<?, ?> m ? String.valueOf(m.get("name")) : String.valueOf(a));
        }
        List<String> depends = new ArrayList<>(List.of("opwgb"));
        if (embroidery) {
            depends.add("miracle-embroidery");                  // what it calls of Fabric API is there
        }
        if (Json.get(mod, "depends") instanceof Map<?, ?> d) {
            for (Object k : d.keySet()) {
                String dep = String.valueOf(k);
                if (!Set.of("minecraft", "fabricloader", "java", "fabric", "fabric-api", "mixinextras").contains(dep)
                        && !Nested.fabricApiModule(dep)) {
                    depends.add(dep);
                }
            }
        }
        String icon = Json.str(mod, "icon");
        StringBuilder s = new StringBuilder();
        s.append("# Translated from fabric.mod.json by OPWGB ").append(VERSION).append(": Old Problems Will Go Back\n");
        s.append("id = ").append(q(id)).append('\n');
        s.append("name = ").append(q(name)).append('\n');
        s.append("version = ").append(q(version)).append('\n');
        s.append("authors = [").append(String.join(", ", authors.stream().map(Translator::q).toList())).append("]\n");
        s.append("entrypoint = ").append(q(ENTRYPOINT)).append('\n');
        s.append("depends = [").append(String.join(", ", depends.stream().map(Translator::q).toList())).append("]\n");
        if (icon != null) {
            s.append("icon = ").append(q(icon)).append('\n');
        }
        return s.toString();
    }

    private static String q(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    static byte[] zip(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(bytes)) {
            Set<String> dirs = new LinkedHashSet<>();
            for (var e : entries.entrySet()) {
                String n = e.getKey();
                for (int i = n.indexOf('/'); i >= 0; i = n.indexOf('/', i + 1)) {
                    String dir = n.substring(0, i + 1);
                    if (dirs.add(dir)) {
                        z.putNextEntry(new ZipEntry(dir));
                        z.closeEntry();
                    }
                }
                z.putNextEntry(new ZipEntry(n));
                z.write(e.getValue());
                z.closeEntry();
            }
        }
        return bytes.toByteArray();
    }
}
