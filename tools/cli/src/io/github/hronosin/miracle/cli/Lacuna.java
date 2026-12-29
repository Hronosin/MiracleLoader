package io.github.hronosin.miracle.cli;

import io.github.hronosin.miracle.opwgb.read.Dig;
import io.github.hronosin.miracle.opwgb.read.Json;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.FieldRefEntry;
import java.lang.classfile.constantpool.InvokeDynamicEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.MethodTypeEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.reflect.AccessFlag;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * {@code miracle lacuna} (or {@code gap}): the gaps in the manuscript. Reads Fabric mods' jars (and
 * the jars nested in them) and says which of Fabric API's classes and members they use that Miracle
 * Embroidery hasn't got. A member is there when Embroidery's class or one of its supertypes declares
 * it; a supertype outside Embroidery's jar is the JDK's (looked into) or the game's (looked into with
 * the game's jar, {@code --minecraft}/{@code --game}, with what Embroidery injects into it; taken on
 * trust without). Only {@code net/fabricmc/fabric/api/} counts, and what Fabric API injects into the
 * game's classes: a mod compiled with Loom calls {@code FabricItem}'s methods on {@code Item} itself
 * ({@code Item.getCreatorNamespace}). Those are known from the table shipped with the CLI
 * ({@code lacuna/injected.txt}, from Fabric API's jar) and from the Fabric API modules named with the
 * mods; Embroidery's side from its {@code META-INF/embroidery/injects.txt} and its own interfaces.
 * Exit code: 0 when nothing is missing, 1 when something is, 2 when it couldn't look.
 */
final class Lacuna {

    static final String API = "net/fabricmc/fabric/api/";
    static final String USAGE = "miracle lacuna [--detail] [--embroidery miracle-embroidery.jar] [--minecraft 26.4.1 | --game client.jar]"
            + " <fabric mod jar or folder>...";
    /** Fabric API's injected interfaces, as the CLI ships them. */
    static final String TABLE = "/lacuna/injected.txt";
    /** Embroidery's: which of them it injects. */
    static final String EMBROIDERY_INJECTS = "META-INF/embroidery/injects.txt";

    private Lacuna() {
    }

    /** A class as far as resolving a member goes: its supertypes and what it declares (name + descriptor). */
    record Cls(String name, String sup, List<String> interfaces, Set<String> members) {
    }

    /** What one class of a mod asks of others: members ("f owner name desc" or "m ...") and classes. */
    record Uses(String name, Set<String> members, Set<String> classes, Cls cls) {
    }

    /** One mod: its label, and the classes of it and of the plain libraries it carries. */
    record Mod(String label, List<Uses> classes, List<Mod> nested) {
    }

    /**
     * What's missing: a class ("class", owner) or a member ("field"/"method", owner, name, desc);
     * {@code via}: for a method Fabric API injects into a game class (the owner), its interface, else "".
     */
    record Gap(String kind, String owner, String name, String desc, String via) implements Comparable<Gap> {
        Gap(String kind, String owner, String name, String desc) {
            this(kind, owner, name, desc, "");
        }

        String show() {
            String o = owner.replace('/', '.');
            return switch (kind) {
                case "class" -> o;
                case "field" -> o + "." + name + ":" + desc;
                default -> o + "." + name + desc
                        + (via.isEmpty() ? "" : " (" + via.substring(via.lastIndexOf('/') + 1).replace('$', '.') + ", injected)");
            };
        }

        /** The Fabric API package it belongs to: the owner's, or the injected interface's. */
        String api() {
            return via.isEmpty() ? owner : via;
        }

        @Override
        public int compareTo(Gap g) {
            int c = owner.compareTo(g.owner);
            if (c != 0) {
                return c;
            }
            c = order(kind) - order(g.kind);
            if (c != 0) {
                return c;
            }
            c = (name + desc).compareTo(g.name + g.desc);
            return c != 0 ? c : via.compareTo(g.via);
        }

        static int order(String kind) {
            return kind.equals("class") ? 0 : kind.equals("field") ? 1 : 2;
        }
    }

    static int run(List<String> args) throws IOException {
        List<String> rest = new ArrayList<>(args);
        boolean detail = rest.remove("--detail");
        String embroideryArg = null;
        int e = rest.indexOf("--embroidery");
        if (e >= 0) {
            if (e + 1 >= rest.size()) {
                return usage("--embroidery needs a jar");
            }
            embroideryArg = rest.get(e + 1);
            rest.remove(e + 1);
            rest.remove(e);
        }
        String minecraft = null;
        String gameArg = null;
        for (String opt : List.of("--minecraft", "--game")) {
            int i = rest.indexOf(opt);
            if (i < 0) {
                continue;
            }
            if (i + 1 >= rest.size()) {
                return usage(opt + " needs " + (opt.equals("--game") ? "a jar" : "a Minecraft version"));
            }
            if (opt.equals("--game")) {
                gameArg = rest.get(i + 1);
            } else {
                minecraft = rest.get(i + 1);
            }
            rest.remove(i + 1);
            rest.remove(i);
        }
        if (minecraft != null && gameArg != null) {
            return usage("--minecraft or --game: one game, not two");
        }
        for (String a : rest) {
            if (a.startsWith("--")) {
                return usage("lacuna doesn't know " + a);
            }
        }
        if (rest.isEmpty()) {
            return usage("lacuna in what? Name Fabric mods' jars, or a folder of them");
        }
        Set<Path> jars = new LinkedHashSet<>();         // a jar named twice is read once
        for (String a : rest) {
            Path p = Path.of(a);
            if (Files.isDirectory(p)) {
                try (Stream<Path> s = Files.list(p)) {
                    s.filter(x -> x.getFileName().toString().endsWith(".jar") && Files.isRegularFile(x)).sorted().forEach(x -> jars.add(x.toAbsolutePath().normalize()));
                }
            } else if (Files.isRegularFile(p)) {
                jars.add(p.toAbsolutePath().normalize());
            } else {
                return usage(a + " isn't there");
            }
        }
        Path embroideryJar;
        try {
            embroideryJar = embroideryArg != null ? Path.of(embroideryArg) : Miracle.embroideryJar();
        } catch (Miracle.Heresy h) {
            return usage(h.getMessage());
        }
        if (!Files.isRegularFile(embroideryJar)) {
            return usage("Miracle Embroidery isn't at " + embroideryJar);
        }

        Path gameJar = null;
        if (gameArg != null || minecraft != null) {
            try {
                gameJar = gameArg != null ? Path.of(gameArg) : Mojang.clientJar(Mojang.version(minecraft));
            } catch (Miracle.Heresy | IOException ex) {
                return usage("no Minecraft " + minecraft + " to look into: " + ex.getMessage());
            }
            if (!Files.isRegularFile(gameJar)) {
                return usage("the game isn't at " + gameJar);
            }
        }

        // Embroidery: every class it has, nested jars too, and the interfaces it injects into the game's classes
        Map<String, Cls> embroidery = new HashMap<>();
        Injections stitched = new Injections();
        try {
            read(Files.readAllBytes(embroideryJar), (name, bytes) -> {
                Cls c = cls(ClassFile.of().parse(bytes));
                embroidery.putIfAbsent(c.name(), c);
            }, text -> stitched.lines(text, false));
            variants(embroideryJar, embroidery);
        } catch (IOException | RuntimeException ex) {
            return usage("Miracle Embroidery at " + embroideryJar + " doesn't read: " + ex.getMessage());
        }
        // Fabric API's: the table shipped with the CLI, and the Fabric API modules named (below)
        Injections fabric = new Injections();
        try (InputStream in = Lacuna.class.getResourceAsStream(TABLE)) {
            if (in != null) {
                fabric.lines(new String(in.readAllBytes(), StandardCharsets.UTF_8), true);
            }
        }

        // the mods
        List<Mod> mods = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        boolean unreadable = false;
        for (Path p : jars) {
            String file = p.getFileName().toString();
            try {
                Mod m = mod(file, Files.readAllBytes(p), null, fabric);
                if (m == null) {
                    skipped.add(file + " (Fabric API's own)");
                } else if (m.label().isEmpty()) {
                    skipped.add(file + " (not a Fabric mod)");
                } else {
                    mods.add(m);
                }
            } catch (IOException | RuntimeException ex) {
                System.out.println(file + ": doesn't read: " + ex.getMessage());
                unreadable = true;
            }
        }
        if (!skipped.isEmpty()) {
            System.out.println("Skipped: " + String.join(", ", skipped));
        }

        Game game;
        try {
            game = gameJar == null ? null : new Game(gameJar);
        } catch (IOException ex) {
            return usage("the game at " + gameJar + " doesn't read: " + ex.getMessage());
        }
        Map<String, Cls> own = new HashMap<>();             // the mods' own classes: what they extend
        mods.forEach(top -> withNested(top).forEach(m -> m.classes().forEach(u -> own.putIfAbsent(u.name(), u.cls()))));
        Hierarchy hierarchy = new Hierarchy(own, game);
        Resolver resolver = new Resolver(embroidery, game, stitched);
        // gap -> mod label -> the mod's classes using it
        Map<Gap, Map<String, Set<String>>> gaps = new TreeMap<>();
        int satisfied = 0;
        for (Mod top : mods) {
            boolean needs = false;
            for (Mod m : withNested(top)) {
                for (Uses u : m.classes()) {
                    for (String c : u.classes()) {
                        if (c.startsWith(API) && !embroidery.containsKey(c)) {
                            gaps.computeIfAbsent(new Gap("class", c, "", ""), k -> new TreeMap<>())
                                    .computeIfAbsent(m.label(), k -> new TreeSet<>()).add(u.name());
                            needs = true;
                        }
                    }
                    for (String r : u.members()) {
                        String[] f = r.split(" ", 4);
                        Gap gap = null;
                        if (f[1].startsWith(API) && embroidery.containsKey(f[1]) && !resolver.has(f[1], f[2], f[3])) {
                            gap = new Gap(f[0].equals("f") ? "field" : "method", f[1], f[2], f[3]);
                        } else if (f[0].equals("m") && !f[1].startsWith("net/fabricmc/") && !f[1].startsWith("[")
                                && !f[2].startsWith("<") && resolver.jdk(f[1]) == null) {
                            gap = injected(f[1], f[2], f[3], hierarchy, fabric, stitched, embroidery, resolver);
                        }
                        if (gap != null) {
                            gaps.computeIfAbsent(gap, k -> new TreeMap<>()).computeIfAbsent(m.label(), k -> new TreeSet<>()).add(u.name());
                            needs = true;
                        }
                    }
                }
            }
            if (!needs) {
                satisfied++;
            }
        }

        // grouped by module-ish package
        Map<String, List<Gap>> groups = new TreeMap<>();
        gaps.keySet().forEach(g -> groups.computeIfAbsent(group(g.api()), k -> new ArrayList<>()).add(g));
        for (Map.Entry<String, List<Gap>> en : groups.entrySet()) {
            long classes = en.getValue().stream().filter(g -> g.kind().equals("class")).count();
            long members = en.getValue().size() - classes;
            System.out.println(en.getKey() + ": " + (classes > 0 ? classes + " class(es)" : "")
                    + (classes > 0 && members > 0 ? " and " : "") + (members > 0 ? members + " member(s)" : "") + " missing");
            List<Gap> sorted = new ArrayList<>(en.getValue());
            sorted.sort(Comparator.comparing((Gap g) -> !g.kind().equals("class")).thenComparing(Comparator.naturalOrder()));
            for (Gap g : sorted) {
                Map<String, Set<String>> users = gaps.get(g);
                System.out.println("  " + "%-6s ".formatted(g.kind()) + g.show() + "  (" + String.join(", ", users.keySet()) + ")");
                if (detail) {
                    users.forEach((mod, cs) -> System.out.println("         " + mod + ": "
                            + String.join(", ", cs.stream().map(c -> c.replace('/', '.')).toList())));
                }
            }
        }
        long classes = gaps.keySet().stream().filter(g -> g.kind().equals("class")).count();
        long injected = gaps.keySet().stream().filter(g -> !g.via().isEmpty()).count();
        long members = gaps.size() - classes - injected;
        long owners = gaps.keySet().stream().filter(g -> !g.kind().equals("class") && g.via().isEmpty()).map(Gap::owner).distinct().count();
        long targets = gaps.keySet().stream().filter(g -> !g.via().isEmpty()).map(Gap::owner).distinct().count();
        if (!gaps.isEmpty()) {
            System.out.println();
        }
        if (gaps.isEmpty()) {
            System.out.println(mods.size() + " mod(s): Miracle Embroidery has all of Fabric API they use");
        } else {
            List<String> parts = new ArrayList<>();
            if (classes > 0) {
                parts.add(classes + " class(es) of Fabric API missing");
            }
            if (members > 0) {
                parts.add(members + " member(s) missing of " + owners + " class(es) Embroidery has");
            }
            if (injected > 0) {
                parts.add(injected + " method(s) missing that Fabric API injects into " + targets + " game class(es)");
            }
            System.out.println(mods.size() + " mod(s): " + String.join(", and ", parts) + "; " + satisfied + " mod(s) need nothing more");
        }
        if (game == null) {
            System.out.println("(Not checked against the game: Fabric API's injected methods are matched on the class named and the mods'"
                    + " own subclasses, and what Embroidery's classes inherit from the game's is taken on trust. --minecraft 26.4.1"
                    + " or --game client.jar would look.)");
        } else {
            game.close();
        }
        if (unreadable) {
            return 2;
        }
        return gaps.isEmpty() ? 0 : 1;
    }

    static int usage(String why) {
        System.err.println("HERESY: " + why);
        System.err.println("usage: " + USAGE);
        return 2;
    }

    /** The module-ish group of a Fabric API class: its package after {@code api/}, up to the version ({@code v1}). */
    static String group(String owner) {
        String[] p = owner.substring(API.length()).split("/");
        List<String> out = new ArrayList<>();
        for (int i = 0; i < p.length - 1; i++) {
            out.add(p[i]);
            if (p[i].matches("v\\d+")) {
                break;
            }
        }
        return out.isEmpty() ? "(api)" : String.join("/", out);
    }

    static List<Mod> withNested(Mod m) {
        List<Mod> out = new ArrayList<>();
        out.add(m);
        m.nested().forEach(n -> out.addAll(withNested(n)));
        return out;
    }

    /**
     * One jar: null when it's Fabric API's own (a class under {@code net/fabricmc/fabric/}), a mod with
     * an empty label when it has no {@code fabric.mod.json} at the top. {@code outer}: the label of the
     * mod carrying it, for a nested jar; a nested jar without a {@code fabric.mod.json} is a plain
     * library, its classes counted as the carrying mod's. A Fabric API module's injected interfaces go
     * to {@code fabric}.
     */
    static Mod mod(String file, byte[] bytes, String outer, Injections fabric) throws IOException {
        Map<String, byte[]> classes = new LinkedHashMap<>();
        Map<String, byte[]> jars = new LinkedHashMap<>();
        byte[] meta = null;
        Set<String> carried = Dig.carried(bytes);
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                String n = e.getName();
                if (e.isDirectory()) {
                    continue;
                }
                // META-INF/: other copies of the jar's own classes (Java versions', MiracleLoader's baked ones)
                if (n.endsWith(".class") && !n.startsWith("META-INF/")) {
                    if (n.startsWith("net/fabricmc/fabric/")) {
                        fabric.module(bytes);
                        return null;
                    }
                    classes.put(n, z.readAllBytes());
                } else if (carried.contains(n)) {
                    jars.put(n, z.readAllBytes());
                } else if (n.equals("fabric.mod.json")) {
                    meta = z.readAllBytes();
                }
            }
        }
        String id = null;
        if (meta != null) {
            id = Json.str(Json.parse(new String(meta, StandardCharsets.UTF_8)), "id");
            if (id == null) {
                id = file;
            }
        }
        if (outer == null && id == null) {
            return new Mod("", List.of(), List.of());
        }
        String label = outer == null ? id : id == null ? outer : id + " (in " + outer.replaceAll(" \\(in .*", "") + ")";
        List<Uses> uses = new ArrayList<>();
        for (byte[] c : classes.values()) {
            try {
                uses.add(uses(ClassFile.of().parse(c)));
            } catch (RuntimeException ex) {
                // a class that doesn't parse (an obfuscator's trick): not ours to judge
            }
        }
        List<Mod> nested = new ArrayList<>();
        for (Map.Entry<String, byte[]> j : jars.entrySet()) {
            Mod n;
            try {
                n = mod(j.getKey().substring(j.getKey().lastIndexOf('/') + 1), j.getValue(), label, fabric);
            } catch (IOException | RuntimeException ex) {
                continue;           // not a jar after all
            }
            if (n == null) {
                continue;           // a Fabric API module the mod carries: Embroidery stands in for it
            }
            if (n.label().equals(label)) {
                uses.addAll(n.classes());       // a plain library: the mod's own
                nested.addAll(n.nested());
            } else {
                nested.add(n);
            }
        }
        return new Mod(label, uses, nested);
    }

    interface ClassSink {
        void accept(String name, byte[] bytes);
    }

    /**
     * Every class of a jar and of the jars in it, to {@code sink}; classes that don't parse are passed
     * over. Embroidery's list of the interfaces it injects, to {@code injects}.
     */
    static void read(byte[] jar, ClassSink sink, java.util.function.Consumer<String> injects) throws IOException {
        List<byte[]> nested = new ArrayList<>();
        Set<String> carried = Dig.carried(jar);
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                String n = e.getName();
                // META-INF/: other copies of the jar's own classes (Java versions', MiracleLoader's baked ones)
                if (n.endsWith(".class") && !n.startsWith("META-INF/")) {
                    byte[] b = z.readAllBytes();
                    try {
                        sink.accept(n, b);
                    } catch (RuntimeException ex) {
                        // not a class after all
                    }
                } else if (carried.contains(n)) {
                    nested.add(z.readAllBytes());
                } else if (n.equals(EMBROIDERY_INJECTS)) {
                    injects.accept(new String(z.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
        }
        for (byte[] b : nested) {
            read(b, sink, injects);
        }
    }

    /** What a jar's variants baked for other versions of the game have besides: a method whose types changed in 26.4 is only there. */
    private static void variants(Path jar, Map<String, Cls> into) throws IOException {
        String baked = "META-INF/miracle/baked/";
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(jar.toFile())) {
            for (ZipEntry e : java.util.Collections.list(z.entries())) {
                if (e.getName().startsWith(baked) && e.getName().endsWith(".class")) {
                    Cls c = cls(ClassFile.of().parse(z.getInputStream(e).readAllBytes()));
                    Cls main = into.putIfAbsent(c.name(), c);
                    if (main != null) {
                        main.members().addAll(c.members());
                    }
                }
            }
        }
    }

    static Cls cls(ClassModel cm) {
        Set<String> members = new HashSet<>();
        for (FieldModel f : cm.fields()) {
            members.add(f.fieldName().stringValue() + ":" + f.fieldType().stringValue());
        }
        for (MethodModel m : cm.methods()) {
            members.add(m.methodName().stringValue() + m.methodType().stringValue());
        }
        return new Cls(cm.thisClass().asInternalName(), cm.superclass().map(ClassEntry::asInternalName).orElse(null),
                cm.interfaces().stream().map(ClassEntry::asInternalName).toList(), members);
    }

    /** What a class refers to: its constant pool's members, and the classes it names (lambdas' interfaces too). */
    static Uses uses(ClassModel cm) {
        Set<String> members = new TreeSet<>();
        Set<String> classes = new TreeSet<>();
        for (PoolEntry pe : cm.constantPool()) {
            switch (pe) {
                case MemberRefEntry r -> members.add((r instanceof FieldRefEntry ? "f " : "m ") + r.owner().asInternalName()
                        + " " + r.name().stringValue() + " " + r.type().stringValue());
                case ClassEntry c -> classes.add(c.asInternalName().replaceAll("^\\[+L?|;$", ""));
                case MethodTypeEntry t -> named(t.descriptor().stringValue(), classes);
                case InvokeDynamicEntry d -> named(d.type().stringValue(), classes);
                default -> {
                }
            }
        }
        return new Uses(cm.thisClass().asInternalName(), members, classes, cls(cm));
    }

    /** The classes a descriptor names. */
    static void named(String desc, Set<String> out) {
        for (int i = desc.indexOf('L'); i >= 0; i = desc.indexOf('L', i)) {
            int end = desc.indexOf(';', i);
            if (end < 0) {
                return;
            }
            out.add(desc.substring(i + 1, end));
            i = end;
        }
    }

    /**
     * A use of what Fabric API injects into the game's classes: a method {@code owner} (a game class,
     * or a mod's own class extending one) hasn't, that an interface of Fabric API's injected into it or
     * into what it extends declares. Null when it isn't one (the mods' or the game's classes declare
     * it, or nobody injects it), or when Embroidery injects an interface with it there; else the gap,
     * on the game class Fabric API injects it into.
     */
    static Gap injected(String owner, String name, String desc, Hierarchy hierarchy, Injections fabric, Injections stitched,
                        Map<String, Cls> embroidery, Resolver resolver) {
        String member = name + desc;
        List<String> line = new ArrayList<>();
        if (hierarchy.walk(owner, member, new HashSet<>(), line)) {
            return null;                // the mod's own, or the game's
        }
        for (String c : line) {
            for (String iface : fabric.into(c)) {
                if (!fabric.members(iface).contains(member)) {
                    continue;
                }
                for (String d : line) {
                    for (String mine : stitched.into(d)) {
                        if (embroidery.containsKey(mine) && resolver.has(mine, name, desc)) {
                            return null;
                        }
                    }
                }
                return new Gap("method", c, name, desc, iface);
            }
        }
        return null;
    }

    /**
     * Interfaces injected into the game's classes: which into which, and each one's instance methods
     * (name + descriptor, its superinterfaces' folded in). Read from {@code inject}/{@code member}
     * lines (the CLI's table, Embroidery's list), and from Fabric API's module jars: their class
     * tweakers' {@code transitive-inject-interface} lines (what a mod compiled with Loom sees) and
     * their {@code fabric.mod.json}'s {@code custom."loom:injected_interfaces"}.
     */
    static final class Injections {
        final Map<String, Set<String>> into = new HashMap<>();
        final Map<String, Set<String>> listed = new HashMap<>();        // from member lines
        final Map<String, Cls> classes = new HashMap<>();               // from module jars: instance methods only
        final Map<String, Set<String>> folded = new HashMap<>();

        Set<String> into(String cls) {
            return into.getOrDefault(cls, Set.of());
        }

        void inject(String cls, String iface) {
            int lt = iface.indexOf('<');            // FabricModel<TS;>: the class alone
            into.computeIfAbsent(cls, k -> new TreeSet<>()).add(lt < 0 ? iface : iface.substring(0, lt));
        }

        /** {@code inject <class> <interface>} and, with {@code members}, {@code member <interface> <name> <desc>}. */
        void lines(String text, boolean members) {
            for (String line : text.lines().toList()) {
                String[] f = line.trim().split("\\s+");
                if (f.length == 3 && f[0].equals("inject")) {
                    inject(f[1], f[2]);
                } else if (members && f.length == 4 && f[0].equals("member")) {
                    listed.computeIfAbsent(f[1], k -> new HashSet<>()).add(f[2] + f[3]);
                }
            }
        }

        Set<String> members(String iface) {
            return folded.computeIfAbsent(iface, i -> {
                Set<String> out = new HashSet<>(listed.getOrDefault(i, Set.of()));
                fold(i, out, new HashSet<>());
                return out;
            });
        }

        private void fold(String iface, Set<String> out, Set<String> seen) {
            Cls c = classes.get(iface);
            if (c == null || !seen.add(iface)) {
                return;
            }
            out.addAll(c.members());
            c.interfaces().forEach(i -> fold(i, out, seen));
        }

        /** A Fabric API module (with a {@code fabric.mod.json}; the jars in it aren't looked into: they're read as mods are). */
        void module(byte[] jar) throws IOException {
            Map<String, byte[]> files = new HashMap<>();
            try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(jar))) {
                for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                    if (!e.isDirectory() && !e.getName().endsWith(".jar")) {
                        files.put(e.getName(), z.readAllBytes());
                    }
                }
            }
            byte[] meta = files.get("fabric.mod.json");
            if (meta == null) {
                return;                             // Fabric API's classes, but not a module of it (Embroidery's, say)
            }
            Object json = Json.parse(new String(meta, StandardCharsets.UTF_8));
            if (Json.get(json, "custom", "loom:injected_interfaces") instanceof Map<?, ?> m) {
                m.forEach((cls, ifaces) -> Json.arr(ifaces).forEach(i -> inject(cls.toString(), i.toString())));
            }
            String tweaker = Json.str(json, "accessWidener");
            if (tweaker != null && files.containsKey(tweaker)) {
                for (String line : new String(files.get(tweaker), StandardCharsets.UTF_8).lines().toList()) {
                    String[] f = line.trim().split("\\s+");
                    if (f.length >= 3 && f[0].equals("transitive-inject-interface")) {
                        inject(f[1], f[2]);
                    }
                }
            }
            for (Map.Entry<String, byte[]> f : files.entrySet()) {
                if (!f.getKey().endsWith(".class") || f.getKey().startsWith("META-INF/")) {
                    continue;
                }
                try {
                    ClassModel cm = ClassFile.of().parse(f.getValue());
                    Set<String> methods = new HashSet<>();
                    for (MethodModel mm : cm.methods()) {
                        if (!mm.flags().has(AccessFlag.STATIC) && !mm.flags().has(AccessFlag.PRIVATE)
                                && !mm.flags().has(AccessFlag.SYNTHETIC) && !mm.methodName().stringValue().startsWith("<")) {
                            methods.add(mm.methodName().stringValue() + mm.methodType().stringValue());
                        }
                    }
                    classes.put(cm.thisClass().asInternalName(), new Cls(cm.thisClass().asInternalName(), null,
                            cm.interfaces().stream().map(ClassEntry::asInternalName).toList(), methods));
                } catch (RuntimeException ex) {
                    // not a class after all
                }
            }
            folded.clear();
        }
    }

    /** The game's classes, from its jar, as asked for. */
    static final class Game {
        final ZipFile zip;
        final Map<String, Cls> parsed = new HashMap<>();

        Game(Path jar) throws IOException {
            zip = new ZipFile(jar.toFile());
        }

        Cls get(String name) {
            if (parsed.containsKey(name)) {
                return parsed.get(name);
            }
            Cls c = null;
            ZipEntry e = zip.getEntry(name + ".class");
            if (e != null) {
                try (InputStream in = zip.getInputStream(e)) {
                    c = cls(ClassFile.of().parse(in.readAllBytes()));
                } catch (IOException | RuntimeException ex) {
                    c = null;
                }
            }
            parsed.put(name, c);
            return c;
        }

        void close() throws IOException {
            zip.close();
        }
    }

    /** What the mods' own classes and the game's (when it's known) extend and implement. */
    record Hierarchy(Map<String, Cls> own, Game game) {
        /**
         * {@code cls} and its supertypes, as far as they're known, into {@code line} (the class first);
         * true when one of them declares {@code member}.
         */
        boolean walk(String cls, String member, Set<String> seen, List<String> line) {
            if (cls == null || !seen.add(cls)) {
                return false;
            }
            line.add(cls);
            Cls c = own.get(cls);
            if (c == null && game != null) {
                c = game.get(cls);
            }
            if (c == null) {
                return false;
            }
            if (c.members().contains(member)) {
                return true;
            }
            if (walk(c.sup(), member, seen, line)) {
                return true;
            }
            for (String i : c.interfaces()) {
                if (walk(i, member, seen, line)) {
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * Whether a member is Embroidery's, its supertypes walked as the JVM resolves it: through the
     * JDK's classes and, when it's known, the game's (with the interfaces Embroidery injects into them).
     */
    static final class Resolver {
        final Map<String, Cls> embroidery;
        final Map<String, Cls> jdk = new HashMap<>();
        final Game game;
        final Injections stitched;

        Resolver(Map<String, Cls> embroidery, Game game, Injections stitched) {
            this.embroidery = embroidery;
            this.game = game;
            this.stitched = stitched;
        }

        boolean has(String owner, String name, String desc) {
            String member = desc.startsWith("(") ? name + desc : name + ":" + desc;
            return has(owner, member, new HashSet<>());
        }

        private boolean has(String owner, String member, Set<String> seen) {
            if (!seen.add(owner)) {
                return false;
            }
            Cls c = embroidery.get(owner);
            boolean game = false;
            if (c == null) {
                c = jdk(owner);
                if (c == null && this.game != null && !owner.startsWith("net/fabricmc/")) {
                    c = this.game.get(owner);
                    game = c != null;
                }
                if (c == null) {
                    return true;        // the game's, unread (or another library's): not Embroidery's to bring
                }
            }
            if (c.members().contains(member)) {
                return true;
            }
            if (c.sup() != null && has(c.sup(), member, seen)) {
                return true;
            }
            for (String i : c.interfaces()) {
                if (has(i, member, seen)) {
                    return true;
                }
            }
            if (game) {
                for (String i : stitched.into(owner)) {         // what Embroidery injects into the game's class
                    if (embroidery.containsKey(i) && has(i, member, seen)) {
                        return true;
                    }
                }
            }
            return false;
        }

        /** A JDK class, read from the running JDK; null when it isn't one. */
        Cls jdk(String name) {
            if (jdk.containsKey(name)) {
                return jdk.get(name);
            }
            Cls c = null;
            if (!name.startsWith("net/fabricmc/")) {
                try (InputStream in = ClassLoader.getPlatformClassLoader().getResourceAsStream(name + ".class")) {
                    if (in != null) {
                        c = cls(ClassFile.of().parse(in.readAllBytes()));
                    }
                } catch (IOException | RuntimeException ex) {
                    c = null;
                }
            }
            jdk.put(name, c);
            return c;
        }
    }
}
