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
        return translate(file, bytes, game, null, null);
    }

    /**
     * The reader's word on a jar, made the translator's: each of the translator's own problems put
     * where it is (the mixin's item it's about turned "not yet", or a new item), so that what exhume
     * says can't drift from what translating finds. What Fabric API and the stand-ins lack stays
     * the reader's to say (its API lines). Nested jars are each agreed on by {@link Dig#jar}.
     */
    public static Dig.Jar agree(Dig.Jar read, String file, byte[] bytes, Function<String, byte[]> game) throws IOException {
        if (standIns() == null) {
            return read;                        // without OPWGB's stand-ins, translating would find what isn't so
        }
        List<Mixins.Problem> own = new ArrayList<>();
        translate(file, bytes, game, read, own);
        if (own.isEmpty()) {
            return read;
        }
        List<Dig.Item> issues = new ArrayList<>(read.issues());
        List<Dig.Mixin> mixins = new ArrayList<>();
        for (Dig.Mixin m : read.mixins()) {
            String internal = m.name().replace('.', '/');
            List<Dig.Item> items = new ArrayList<>(m.items());
            for (Mixins.Problem p : own) {
                if (internal.equals(p.mixin())) {
                    place(items, p.text());
                }
            }
            mixins.add(new Dig.Mixin(m.name(), m.side(), m.targets(), m.accessor(), List.copyOf(items)));
        }
        for (Mixins.Problem p : own) {
            if (p.mixin() == null || read.mixins().stream().noneMatch(m -> m.name().replace('.', '/').equals(p.mixin()))) {
                Dig.Item i = new Dig.Item("translating", p.mixin() == null ? "" : p.mixin().replace('/', '.'), "", Dig.Verdict.NEEDS, p.text());
                if (!issues.contains(i)) {
                    issues.add(i);
                }
            }
        }
        return new Dig.Jar(read.file(), read.id(), read.version(), read.minecraft(), read.depends(), read.entrypoints(), read.configs(),
                List.copyOf(mixins), read.apis(), read.accessWidener(), read.intermediary(), List.copyOf(issues), read.nested());
    }

    /**
     * A translator's problem put on the item it's about: "@Kind handler: why" on the handler's items,
     * "abstract method name ..." and "static name ..." on the method's; those not yet already keep
     * the reader's why. None: a new item.
     */
    private static void place(List<Dig.Item> items, String text) {
        String head = text.startsWith("@") && text.contains(": ") ? text.substring(0, text.indexOf(": ")) : text;
        String why = head.equals(text) ? text : text.substring(head.length() + 2);
        java.util.regex.Matcher method = java.util.regex.Pattern.compile("^(?:abstract method|static) (\\S+) ").matcher(text);
        String name = text.startsWith("@") ? head.substring(head.indexOf(' ') + 1).strip() : method.find() ? method.group(1) : null;
        boolean placed = false;
        for (int k = 0; k < items.size(); k++) {
            Dig.Item i = items.get(k);
            boolean kind = text.startsWith("@") ? kind(text, head, i.what()) : i.what().endsWith("method");
            if (name != null && kind && name.equals(i.member())) {
                placed = true;
                if (i.verdict() != Dig.Verdict.NEEDS) {
                    items.set(k, new Dig.Item(i.what(), i.member(), i.target(), Dig.Verdict.NEEDS, why));
                }
            }
        }
        if (!placed) {
            items.add(new Dig.Item("translating", "", "", Dig.Verdict.NEEDS, text));
        }
    }

    /**
     * Whether a mod (nested or not) is translated, as the loader goes: not Fabric Loader, MixinExtras
     * or Fabric API's modules that Miracle Embroidery stands in for (only those it leaves to Fabric API).
     */
    public static boolean translated(String id, byte[] bytes) throws IOException {
        return !Nested.provided(id) || Nested.fabricApiModule(id) && Nested.borrowed(id, bytes);
    }

    /** Whether OPWGB's jar has a class (a stand-in): {@link Dig#STAND_INS}' word when the jar isn't in sight. */
    public static boolean standsIn(String internal) {
        ClassLoader l = standIns();
        return l != null ? l.getResource(internal + ".class") != null
                : Dig.STAND_INS.contains(internal) || internal.startsWith("org/objectweb/asm/");     // ASM: in OPWGB's jar whole, since 1.42
    }

    /** A class OPWGB's jar has, and the translator's own copy elsewhere (miracle.jar's, for exhume) hasn't. */
    private static final String OPWGB_MARK = "io/github/hronosin/miracle/opwgb/run/Translated.class";
    private static volatile Object standIns;
    private static volatile String forGame;

    /** Which version of the game exhume reads mods against: Miracle Embroidery's variant for it comes first, as the loader has it. */
    public static void forGame(String version) {
        forGame = version;
        standIns = null;
    }

    /**
     * Where the stand-ins are, that translating checks a mod against: the translator's own class
     * loader, in OPWGB's jar; elsewhere (exhume, in miracle.jar) OPWGB's and Miracle Embroidery's
     * jars next to the one it's loaded from. Null when there are none to be found.
     */
    static ClassLoader standIns() {
        Object s = standIns;
        if (s == null) {
            ClassLoader own = Translator.class.getClassLoader();
            s = own.getResource(OPWGB_MARK) != null ? own : Boolean.FALSE;
            try {
                if (s == Boolean.FALSE && Translator.class.getProtectionDomain().getCodeSource() != null) {
                    Path self = Path.of(Translator.class.getProtectionDomain().getCodeSource().getLocation().toURI());
                    Path opwgb = self.resolveSibling("opwgb.jar");
                    Path embroidery = self.resolveSibling("miracle-embroidery.jar");
                    if (Files.isRegularFile(opwgb)) {
                        List<java.net.URL> urls = new ArrayList<>(List.of(opwgb.toUri().toURL()));
                        if (Files.isRegularFile(embroidery)) {
                            if (forGame != null) {
                                urls.add(java.net.URI.create("jar:" + embroidery.toUri() + "!/META-INF/miracle/baked/" + forGame + "/").toURL());
                            }
                            urls.add(embroidery.toUri().toURL());
                        }
                        s = new java.net.URLClassLoader(urls.toArray(java.net.URL[]::new), ClassLoader.getPlatformClassLoader());
                    }
                }
            } catch (java.net.URISyntaxException | IOException | RuntimeException e) {
                // nowhere to look: no stand-ins
            }
            standIns = s;
        }
        return s instanceof ClassLoader l ? l : null;
    }

    /** Whether the item is of the problem's kind: "@Inject x" is an "@Inject@HEAD ..." item's. */
    private static boolean kind(String text, String head, String what) {
        if (head.indexOf(' ') < 0) {
            return true;
        }
        String k = head.substring(0, head.indexOf(' '));
        k = k.indexOf('@', 1) > 0 ? k.substring(0, k.indexOf('@', 1)) : k;
        return what.equals(k) || what.startsWith(k + "@") || what.startsWith(k + " ");
    }

    static Result translate(String file, byte[] bytes, Function<String, byte[]> game, Dig.Jar read, List<Mixins.Problem> located)
            throws IOException {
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
        Dig.Jar dug = read != null ? read : Dig.read(file, bytes, game);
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
        ClassLoader own = standIns() != null ? standIns() : Translator.class.getClassLoader();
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
        // Indigo's insides (since 1.46): never Embroidery's; the reader says whether the mod asks for Indigo first
        fabricApiMissing.removeIf(c -> c.startsWith(Dig.INDIGO.replace('/', '.')));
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
                if (located != null) {
                    located.add(new Mixins.Problem(null, problems.getLast()));
                }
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
                    // the language adapter that makes it (since 1.46): Fabric's default, or one a mod brings (languageAdapters)
                    String adapter = v instanceof Map<?, ?> m && m.get("adapter") instanceof String a ? a : "default";
                    plan.add(adapter.equals("default") ? String.join("\t", "entry", side, value)
                            : String.join("\t", "entry", side, value, adapter));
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
                if (l.how().equals("extend-enum")) {
                    // the constant's field; an enum mixin makes it (its own plan line, after its mixin line)
                    plan.add(String.join("\t", "enum", cls, l.member(), "-", "-", "-"));
                } else if (l.how().equals("inject")) {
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
            // a target that isn't there stops the game, under Fabric, for a required config of a mod of Fabric Loader 0.19.4 on
            // (Mixin's MixinInfo.handleTargetError); else Mixin warns (since 1.44)
            boolean strict = Boolean.TRUE.equals(Json.get(conf, "required")) && Compat.strictTargets(Json.get(mod, "depends"));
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
                    todo.add(new Object[]{"mixin", internal, cb, side, dm, defaultRequire, cfgFile, strict});
                }
            }
        }
        // Fabric API's own classes an accessor reaches into (since OPWGB 1.15): Miracle Embroidery's, where it has them
        Set<String> reached = new java.util.HashSet<>();
        todo.stream().filter(t -> t[0].equals("mixin") && ((Dig.Mixin) t[4]).accessor())
                .forEach(t -> ((Dig.Mixin) t[4]).targets().stream().filter(x -> x.startsWith("net/fabricmc/")).forEach(reached::add));
        ClassLoader there = standIns();
        Function<String, byte[]> sees = game == null || reached.isEmpty() || there == null ? game : n -> {
            byte[] b = game.apply(n);
            if (b != null || !reached.contains(n)) {
                return b;
            }
            try (java.io.InputStream in = there.getResourceAsStream(n + ".class")) {
                return in == null ? null : in.readAllBytes();
            } catch (IOException e) {
                return null;
            }
        };
        Mixins mixins = new Mixins(new Game(entries, sees), id, grafts);
        mixins.mixinNames(todo.stream().filter(t -> t[0].equals("mixin")).map(t -> (String) t[1]).toList());
        for (Object[] t : todo) {
            if (t[0].equals("mixin") && !((Dig.Mixin) t[4]).accessor()) {
                mixins.known((String) t[1], (byte[]) t[2], ((Dig.Mixin) t[4]).targets());      // a mixin may extend another
            }
        }
        for (Object[] t : todo) {
            // what each class mixin adds to its targets, first: another's injection may go into it, as under Mixin
            if (t[0].equals("mixin") && !((Dig.Mixin) t[4]).accessor()) {
                mixins.grafting((String) t[1], (byte[]) t[2], ((Dig.Mixin) t[4]).targets());
            }
        }
        for (Object[] t : todo) {
            if (t[0].equals("config")) {
                mixins.plan.add(String.join("\t", "config", (String) t[1], (String) t[2], t[3] == null ? "-" : (String) t[3]));
                continue;
            }
            Dig.Mixin dm = (Dig.Mixin) t[4];
            mixins.from((String) t[6], (Boolean) t[7]);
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
        if (located != null) {
            located.addAll(mixins.located);
        }
        plan.addAll(mixins.opens);
        plan.addAll(mixins.plan);
        // the plan put to a scratch RGCT, as the game will put it: what RGCT refuses is a problem now, not in the game
        Map<String, byte[]> classes = new LinkedHashMap<>(entries);
        classes.putAll(mixins.classes);
        for (Mixins.Problem p : Install.problems(Install.check(id, plan, classes))) {
            String m = p.mixin() == null ? "" : p.mixin().substring(p.mixin().lastIndexOf('/') + 1) + ": ";
            problems.add(m + p.text());
            if (located != null) {
                located.add(p);
            }
        }
        if (!problems.isEmpty()) {
            return new Result(id, name, version, entries, problems.stream().distinct().toList());
        }

        // the jar that comes out
        Set<String> carried = Dig.carried(mod);
        Map<String, byte[]> out = new LinkedHashMap<>();
        out.put("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\nCreated-By: OPWGB (MiracleLoader)\r\n\r\n".getBytes(StandardCharsets.UTF_8));
        for (var e : entries.entrySet()) {
            String n = e.getKey();
            if (n.equals("META-INF/MANIFEST.MF") || n.startsWith("META-INF/") && n.indexOf('/', 9) < 0
                    && (n.endsWith(".SF") || n.endsWith(".RSA") || n.endsWith(".DSA") || n.endsWith(".EC") || n.startsWith("META-INF/SIG-"))) {
                continue;                       // the signature: the jar isn't what was signed any more
            }
            if (carried.contains(n)) {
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
        List<String> provides = Json.arr(Json.get(mod, "provides")).stream().map(String::valueOf)
                .filter(p -> p.matches("[a-z][a-z0-9_-]{1,63}") && !p.equals(id) && !p.equals("miracle")).toList();
        if (!provides.isEmpty()) {
            s.append("provides = [").append(String.join(", ", provides.stream().map(Translator::q).toList())).append("]\n");
        }
        if (Json.get(mod, "icon") instanceof Map<?, ?> sizes) {
            Map<String, String> icons = new LinkedHashMap<>();
            sizes.forEach((k, v) -> {
                if (v != null && String.valueOf(k).matches("[0-9]{1,5}")) {
                    icons.put(String.valueOf(k), String.valueOf(v));
                }
            });
            if (!icons.isEmpty()) {
                s.append("icon = ").append(table(icons)).append('\n');
            }
        } else if (icon != null) {
            s.append("icon = ").append(q(icon)).append('\n');
        }
        // what Fabric's metadata shows besides (since 1.47): under the keys' boring names
        if (Json.get(mod, "description") instanceof String d && !d.isBlank()) {
            s.append("description = ").append(q(d)).append('\n');
        }
        List<String> contributors = new ArrayList<>();
        for (Object c : Json.arr(Json.get(mod, "contributors") instanceof List<?> l ? l : null)) {
            String n = c instanceof Map<?, ?> m ? (m.get("name") instanceof String x ? x : null) : c instanceof String x ? x : null;
            if (n != null && !n.isBlank()) {
                contributors.add(n);
            }
        }
        if (!contributors.isEmpty()) {
            s.append("contributors = [").append(String.join(", ", contributors.stream().map(Translator::q).toList())).append("]\n");
        }
        String license = license(Json.get(mod, "license"));
        if (license != null) {
            s.append("license = ").append(q(license)).append('\n');
        }
        Map<String, String> links = links(Json.get(mod, "contact"));
        if (!links.isEmpty()) {
            s.append("links = ").append(table(links)).append('\n');
        }
        return s.toString();
    }

    /** A {@code license}: one, or several joined by ", "; of an object (not Fabric's, but met), its id or name. */
    static String license(Object o) {
        List<String> out = new ArrayList<>();
        for (Object l : o instanceof List<?> list ? list : o == null ? List.of() : List.of(o)) {
            Object one = l instanceof Map<?, ?> m ? (m.get("id") != null ? m.get("id") : m.get("name")) : l;
            if (one instanceof String x && !x.isBlank()) {
                out.add(x.strip());
            }
        }
        return out.isEmpty() ? null : String.join(", ", out);
    }

    /**
     * {@code contact}'s links: {@code homepage}, {@code sources} as {@code source}, {@code issues}
     * first, then the rest in their order; only http(s) URLs (an email or IRC address isn't a link).
     */
    static Map<String, String> links(Object contact) {
        Map<String, String> out = new LinkedHashMap<>();
        if (!(contact instanceof Map<?, ?> m)) {
            return out;
        }
        for (String k : List.of("homepage", "sources", "issues")) {
            if (m.get(k) instanceof String url && url.strip().matches("(?i)https?://\\S+")) {
                out.put(k.equals("sources") ? "source" : k, url.strip());
            }
        }
        m.forEach((k, v) -> {
            String key = String.valueOf(k);
            if (!List.of("homepage", "sources", "issues", "source").contains(key) && v instanceof String url
                    && url.strip().matches("(?i)https?://\\S+")) {
                out.putIfAbsent(key, url.strip());
            }
        });
        return out;
    }

    /** An inline table of strings: bare keys where TOML lets them be, quoted otherwise. */
    private static String table(Map<String, String> map) {
        List<String> items = new ArrayList<>();
        map.forEach((k, v) -> items.add((k.matches("[A-Za-z0-9_-]+") ? k : q(k)) + " = " + q(v)));
        return "{ " + String.join(", ", items) + " }";
    }

    /**
     * A TOML basic string: backslashes, quotes, newlines and tabs escaped; a carriage return before
     * a newline dropped (alone, a newline); other control characters dropped (MiracleLoader's TOML
     * reads only those four escapes); the rest, unicode included, as it is.
     */
    static String q(String s) {
        StringBuilder b = new StringBuilder("\"");
        String t = s.replace("\r\n", "\n").replace('\r', '\n');
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            switch (c) {
                case '\\' -> b.append("\\\\");
                case '"' -> b.append("\\\"");
                case '\n' -> b.append("\\n");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c >= 0x20 && c != 0x7f) {
                        b.append(c);
                    }
                }
            }
        }
        return b.append('"').toString();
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
