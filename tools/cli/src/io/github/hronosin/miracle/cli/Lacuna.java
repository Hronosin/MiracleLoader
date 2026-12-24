package io.github.hronosin.miracle.cli;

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
import java.util.zip.ZipInputStream;

/**
 * {@code miracle lacuna} (or {@code gap}): the gaps in the manuscript. Reads Fabric mods' jars (and
 * the jars nested in them) and says which of Fabric API's classes and members they use that Miracle
 * Embroidery hasn't got. A member is there when Embroidery's class or one of its supertypes declares
 * it; a supertype outside Embroidery's jar is the JDK's (looked into) or the game's (taken on trust:
 * not Embroidery's to bring). Only {@code net/fabricmc/fabric/api/} counts: the rest is someone else's.
 * Exit code: 0 when nothing is missing, 1 when something is, 2 when it couldn't look.
 */
final class Lacuna {

    static final String API = "net/fabricmc/fabric/api/";
    static final String USAGE = "miracle lacuna [--detail] [--embroidery miracle-embroidery.jar] <fabric mod jar or folder>...";

    private Lacuna() {
    }

    /** A class as far as resolving a member goes: its supertypes and what it declares (name + descriptor). */
    record Cls(String name, String sup, List<String> interfaces, Set<String> members) {
    }

    /** What one class of a mod asks of others: members ("f owner name desc" or "m ...") and classes. */
    record Uses(String name, Set<String> members, Set<String> classes) {
    }

    /** One mod: its label, and the classes of it and of the plain libraries it carries. */
    record Mod(String label, List<Uses> classes, List<Mod> nested) {
    }

    /** What's missing: a class ("class", owner) or a member ("field"/"method", owner, name, desc). */
    record Gap(String kind, String owner, String name, String desc) implements Comparable<Gap> {
        String show() {
            String o = owner.replace('/', '.');
            return switch (kind) {
                case "class" -> o;
                case "field" -> o + "." + name + ":" + desc;
                default -> o + "." + name + desc;
            };
        }

        @Override
        public int compareTo(Gap g) {
            int c = owner.compareTo(g.owner);
            if (c != 0) {
                return c;
            }
            c = order(kind) - order(g.kind);
            return c != 0 ? c : (name + desc).compareTo(g.name + g.desc);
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

        // Embroidery: every class it has, nested jars too
        Map<String, Cls> embroidery = new HashMap<>();
        try {
            read(Files.readAllBytes(embroideryJar), (name, bytes) -> {
                Cls c = cls(ClassFile.of().parse(bytes));
                embroidery.putIfAbsent(c.name(), c);
            });
        } catch (IOException | RuntimeException ex) {
            return usage("Miracle Embroidery at " + embroideryJar + " doesn't read: " + ex.getMessage());
        }

        // the mods
        List<Mod> mods = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        boolean unreadable = false;
        for (Path p : jars) {
            String file = p.getFileName().toString();
            try {
                Mod m = mod(file, Files.readAllBytes(p), null);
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

        Resolver resolver = new Resolver(embroidery);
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
                        if (f[1].startsWith(API) && embroidery.containsKey(f[1]) && !resolver.has(f[1], f[2], f[3])) {
                            gaps.computeIfAbsent(new Gap(f[0].equals("f") ? "field" : "method", f[1], f[2], f[3]), k -> new TreeMap<>())
                                    .computeIfAbsent(m.label(), k -> new TreeSet<>()).add(u.name());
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
        gaps.keySet().forEach(g -> groups.computeIfAbsent(group(g.owner()), k -> new ArrayList<>()).add(g));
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
        long members = gaps.size() - classes;
        long owners = gaps.keySet().stream().filter(g -> !g.kind().equals("class")).map(Gap::owner).distinct().count();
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
            System.out.println(mods.size() + " mod(s): " + String.join(", and ", parts) + "; " + satisfied + " mod(s) need nothing more");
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
     * library, its classes counted as the carrying mod's.
     */
    static Mod mod(String file, byte[] bytes, String outer) throws IOException {
        Map<String, byte[]> classes = new LinkedHashMap<>();
        Map<String, byte[]> jars = new LinkedHashMap<>();
        byte[] meta = null;
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                String n = e.getName();
                if (e.isDirectory()) {
                    continue;
                }
                // META-INF/: other copies of the jar's own classes (Java versions', MiracleLoader's baked ones)
                if (n.endsWith(".class") && !n.startsWith("META-INF/")) {
                    if (n.startsWith("net/fabricmc/fabric/")) {
                        return null;
                    }
                    classes.put(n, z.readAllBytes());
                } else if (n.startsWith("META-INF/jars/") && n.endsWith(".jar")) {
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
                n = mod(j.getKey().substring("META-INF/jars/".length()), j.getValue(), label);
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

    /** Every class of a jar and of the jars in it, to {@code sink}; classes that don't parse are passed over. */
    static void read(byte[] jar, ClassSink sink) throws IOException {
        List<byte[]> nested = new ArrayList<>();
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
                } else if (n.startsWith("META-INF/jars/") && n.endsWith(".jar")) {
                    nested.add(z.readAllBytes());
                }
            }
        }
        for (byte[] b : nested) {
            read(b, sink);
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
        return new Uses(cm.thisClass().asInternalName(), members, classes);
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

    /** Whether a member is Embroidery's, its supertypes walked as the JVM resolves it. */
    static final class Resolver {
        final Map<String, Cls> embroidery;
        final Map<String, Cls> jdk = new HashMap<>();

        Resolver(Map<String, Cls> embroidery) {
            this.embroidery = embroidery;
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
            if (c == null) {
                c = jdk(owner);
                if (c == null) {
                    return true;        // the game's (or another library's): not Embroidery's to bring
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
            return false;
        }

        /** A JDK class, read from the running JDK; null when it isn't one. */
        private Cls jdk(String name) {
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
