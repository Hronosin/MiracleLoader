package io.github.hronosin.miracle.cli;

import io.github.hronosin.miracle.opwgb.read.Dig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * {@code miracle exhume} (or {@code opwgb}): digs up Fabric mods' jars and says what of them OPWGB
 * would bring back. Old problems will go back; this tells which ones, and what's still missing.
 */
final class Exhume {

    private Exhume() {
    }

    static int run(List<String> args, String minecraft, boolean detail) throws IOException {
        return run(args, minecraft, null, detail);
    }

    /**
     * {@code gameJar}: check against that jar's classes instead of a Minecraft version's (a class
     * path: the game's jar, then its libraries').
     */
    static int run(List<String> args, String minecraft, String gameJar, boolean detail) throws IOException {
        if (args.isEmpty()) {
            throw new Miracle.Heresy("exhume what? miracle exhume some-fabric-mod.jar [--detail] [--minecraft 26.3]");
        }
        Function<String, byte[]> game = null;
        List<ZipFile> zips = new ArrayList<>();
        ZipFile client = null;
        if (minecraft != null || gameJar != null) {
            // what the translator is given in the game: the game's classes, its libraries', the JDK's
            List<Path> cp = new ArrayList<>();
            if (gameJar != null) {
                for (String j : gameJar.split(java.io.File.pathSeparator)) {
                    cp.add(Path.of(j));         // the game's jar, and its libraries' if named after it
                }
            } else {
                Mojang.Version v = Mojang.version(minecraft);
                io.github.hronosin.miracle.opwgb.translate.Translator.forGame(minecraft);
                cp.add(Mojang.clientJar(v));
                cp.addAll(Mojang.compileLibraries(v));
            }
            for (Path p : cp) {
                zips.add(new ZipFile(p.toFile()));
            }
            client = zips.getFirst();
            game = name -> {
                for (ZipFile zip : zips) {
                    ZipEntry e = zip.getEntry(name + ".class");
                    if (e != null) {
                        try {
                            return zip.getInputStream(e).readAllBytes();
                        } catch (IOException ex) {
                            return null;
                        }
                    }
                }
                try (java.io.InputStream in = ClassLoader.getPlatformClassLoader().getResourceAsStream(name + ".class")) {
                    return in == null ? null : in.readAllBytes();
                } catch (IOException ex) {
                    return null;
                }
            };
        }
        try {
            List<Dig.Jar> all = new ArrayList<>();
            List<Path> jars = jars(args);
            lingo = Lingo.scan(jars);
            // the other jars' classes in sight, as the translator has them in the game (since 1.44): a mixin into
            // another mod's class is judged against it, and one whose mod isn't here is said so
            Others others = game == null ? null : new Others(jars);
            for (Path p : jars) {
                Dig.Jar jar;
                try {
                    Function<String, byte[]> g = game;
                    Function<String, byte[]> sees = others == null ? g : name -> {
                        byte[] b = g.apply(name);
                        return b != null ? b : others.bytes(name);
                    };
                    jar = Dig.jar(p.getFileName().toString(), Files.readAllBytes(p), sees);
                } catch (IOException | RuntimeException e) {
                    System.out.println(p.getFileName() + ": " + e.getMessage());
                    System.out.println();
                    continue;
                }
                print(jar, detail, "", others == null ? null : others.ids);
                all.add(jar);
            }
            if (all.size() > 1) {
                totals(all);
            }
            if (client == null) {
                System.out.println("(Not checked against the game: --minecraft 26.3 would, and judge TAIL exactly.)");
            }
        } finally {
            for (ZipFile z : zips) {
                z.close();
            }
        }
        return 0;
    }

    /** The jars named, a folder's ({@code mods/}) each, in its order. */
    static List<Path> jars(List<String> args) throws IOException {
        List<Path> out = new ArrayList<>();
        for (String a : args) {
            Path p = Path.of(a);
            if (Files.isDirectory(p)) {
                try (var s = Files.list(p)) {
                    s.filter(x -> x.getFileName().toString().endsWith(".jar") && Files.isRegularFile(x)).sorted().forEach(out::add);
                }
            } else {
                out.add(p);
            }
        }
        return out;
    }

    /**
     * The classes of the jars given (and of the jars they nest, as the game lets them out), for
     * each jar's dig, as the translator sees the other mods in the game (Mixin's, MixinExtras' and Fabric's own are OPWGB's,
     * whatever a jar nests). And the mod ids among them.
     */
    static final class Others {
        private final Map<String, byte[]> classes = new java.util.HashMap<>();
        final java.util.Set<String> ids = new java.util.HashSet<>();

        Others(List<Path> jars) {
            for (Path p : jars) {
                try {
                    read(Files.readAllBytes(p));
                } catch (IOException | RuntimeException e) {
                    // said when it's dug
                }
            }
        }

        private void read(byte[] bytes) throws IOException {
            java.util.Set<String> carried = Dig.carried(bytes);
            try (java.util.zip.ZipInputStream z = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(bytes))) {
                for (java.util.zip.ZipEntry e; (e = z.getNextEntry()) != null; ) {
                    String n = e.getName();
                    if (n.endsWith(".class") && !n.startsWith("META-INF/") && !n.endsWith("module-info.class")) {
                        String c = n.substring(0, n.length() - ".class".length());
                        if (!classes.containsKey(c)) {
                            classes.put(c, z.readAllBytes());
                        }
                    } else if (carried.contains(n)) {
                        read(z.readAllBytes());
                    } else if (n.equals("fabric.mod.json")) {
                        try {
                            Object id = io.github.hronosin.miracle.opwgb.read.Json.str(io.github.hronosin.miracle.opwgb.read.Json.parse(
                                    new String(z.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)), "id");
                            if (id != null) {
                                ids.add(String.valueOf(id));
                            }
                        } catch (RuntimeException ex) {
                            // not one to read: no id
                        }
                    }
                }
            }
        }

        /** A class of the jars given (OPWGB's own aside). */
        byte[] bytes(String name) {
            if (name.startsWith("org/spongepowered/") || name.startsWith("com/llamalad7/mixinextras/") || name.startsWith("net/fabricmc/")) {
                return null;
            }
            return classes.get(name);       // its own too: a nested jar's mixins reach into the jar it's in
        }
    }

    static void print(Dig.Jar jar, boolean detail, String indent) {
        print(jar, detail, indent, null);
    }

    /** The language adapters of the jars given: which each mod's entrypoints name, and which mod brings each. */
    private static Lingo lingo = new Lingo(Map.of(), Map.of());

    /**
     * Language adapters (since 1.46): an entrypoint's {@code "adapter"} (Fabric Language Kotlin's
     * {@code "kotlin"}), and the mods that bring them ({@code "languageAdapters"}), among the jars given and those they nest.
     */
    record Lingo(Map<String, java.util.Set<String>> used, Map<String, String> provided) {
        static Lingo scan(List<Path> jars) {
            Map<String, java.util.Set<String>> used = new TreeMap<>();
            Map<String, String> provided = new TreeMap<>();
            for (Path p : jars) {
                try {
                    read(Files.readAllBytes(p), used, provided, 0);
                } catch (IOException | RuntimeException e) {
                    // said when it's dug
                }
            }
            return new Lingo(used, provided);
        }

        private static void read(byte[] jar, Map<String, java.util.Set<String>> used, Map<String, String> provided, int depth)
                throws IOException {
            if (depth > 8) {
                return;
            }
            java.util.Set<String> carried = Dig.carried(jar);
            try (java.util.zip.ZipInputStream z = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(jar))) {
                for (java.util.zip.ZipEntry e; (e = z.getNextEntry()) != null; ) {
                    String n = e.getName();
                    if (carried.contains(n)) {
                        read(z.readAllBytes(), used, provided, depth + 1);
                    } else if (n.equals("fabric.mod.json")) {
                        Object mod = io.github.hronosin.miracle.opwgb.read.Json.parse(new String(z.readAllBytes(),
                                java.nio.charset.StandardCharsets.UTF_8));
                        String id = io.github.hronosin.miracle.opwgb.read.Json.str(mod, "id");
                        if (id == null) {
                            continue;
                        }
                        if (io.github.hronosin.miracle.opwgb.read.Json.get(mod, "languageAdapters") instanceof Map<?, ?> m) {
                            m.keySet().forEach(k -> provided.putIfAbsent(String.valueOf(k), id));
                        }
                        if (io.github.hronosin.miracle.opwgb.read.Json.get(mod, "entrypoints") instanceof Map<?, ?> eps) {
                            for (Object list : eps.values()) {
                                for (Object v : io.github.hronosin.miracle.opwgb.read.Json.arr(list)) {
                                    if (v instanceof Map<?, ?> m && m.get("adapter") instanceof String a && !a.equals("default")) {
                                        used.computeIfAbsent(id, k -> new java.util.TreeSet<>()).add(a);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** {@code given}: the mod ids of the jars given, when other jars are in sight: a mod it needs is said to be among them, or not. */
    static void print(Dig.Jar jar, boolean detail, String indent, java.util.Set<String> given) {
        long ok = jar.count(Dig.Verdict.OK);
        long caveat = jar.count(Dig.Verdict.CAVEAT);
        long needs = jar.count(Dig.Verdict.NEEDS);
        System.out.println(indent + jar.id() + " " + jar.version() + " (" + jar.file() + ")"
                + (jar.minecraft() == null ? "" : ", for Minecraft " + jar.minecraft()));
        if (!jar.mixins().isEmpty() || needs > 0) {
            System.out.println(indent + "  " + jar.mixins().size() + " mixin(s): " + ok + " translate, " + caveat + " with a caveat, "
                    + needs + " not yet");
        }
        // what's missing, grouped
        Map<String, Integer> missing = new TreeMap<>();
        Map<String, Integer> caveats = new TreeMap<>();
        for (Dig.Item i : jar.items()) {
            if (i.verdict() == Dig.Verdict.NEEDS) {
                missing.merge(i.rgct(), 1, Integer::sum);
            } else if (i.verdict() == Dig.Verdict.CAVEAT) {
                caveats.merge(i.rgct().replaceAll(" \\(the same when there's one\\)", ""), 1, Integer::sum);
            }
        }
        if (!missing.isEmpty()) {
            System.out.println(indent + "  not yet:");
            missing.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue())
                    .forEach(e -> System.out.println(indent + "    " + e.getValue() + "x " + e.getKey()));
        }
        if (!caveats.isEmpty() && detail) {
            System.out.println(indent + "  caveats:");
            caveats.forEach((k, v) -> System.out.println(indent + "    " + v + "x " + k));
        }
        // who'd provide the loader API it calls
        Map<String, Integer> fabricApi = new TreeMap<>();
        Map<String, Integer> other = new LinkedHashMap<>();
        jar.apis().forEach((k, v) -> {
            if (k.startsWith("Fabric API")) {
                fabricApi.put(k.substring("Fabric API: ".length()), v.size());
            } else {
                other.put(k, v.size());
            }
        });
        List<String> unknown = new ArrayList<>();
        other.forEach((k, v) -> {
            List<String> ours = new ArrayList<>();
            List<String> notYet = new ArrayList<>();
            for (String c : jar.apis().get(k)) {
                (Dig.standIn(c) ? ours : notYet).add(c.substring(c.lastIndexOf('/') + 1));
            }
            jar.apis().get(k).stream().filter(c -> !Dig.standIn(c)).forEach(c -> unknown.add(c.replace('/', '.')));
            System.out.println(indent + "  " + k + ": " + v + " class(es), " + (notYet.isEmpty() ? "OPWGB's own"
                    : ours.isEmpty() ? "not in OPWGB yet" : ours.size() + " OPWGB's own, " + notYet.size() + " not yet")
                    + (detail ? ": " + String.join(", ", ours) + (notYet.isEmpty() ? "" : (ours.isEmpty() ? "" : "; not yet: ")
                    + String.join(", ", notYet)) : ""));
        });
        if (!fabricApi.isEmpty()) {
            List<String> mods = new ArrayList<>();
            fabricApi.forEach((k, v) -> mods.add(k + " " + v));
            System.out.println(indent + "  Fabric API: " + String.join(", ", mods) + ": Miracle Embroidery's");
        }
        List<String> mods = new ArrayList<>();
        jar.depends().forEach((k, v) -> {
            if (!k.equals("minecraft") && !k.equals("java") && !k.equals("fabricloader") && !k.startsWith("fabric")
                    && !k.equals("mixinextras")) {
                mods.add(k);
            }
        });
        for (String a : lingo.used().getOrDefault(jar.id(), java.util.Set.of())) {
            String by = lingo.provided().get(a);
            System.out.println(indent + "  language adapter " + a + ": " + (by != null ? by + "'s (here)"
                    : "no mod given brings it (\"languageAdapters\"): without one, the game stops, as under Fabric (\"Could not find adapter\")"));
        }
        if (!mods.isEmpty()) {
            System.out.println(indent + "  needs mods: " + String.join(", ", given == null ? mods
                    : mods.stream().map(m -> m + (given.contains(m) ? " (here)" : " (not here)")).toList()));
        }
        System.out.println(indent + "  verdict: " + verdict(jar, needs + unknown.size(), !fabricApi.isEmpty(), mods));
        if (detail) {
            for (Dig.Item i : jar.issues()) {
                System.out.println(indent + "    " + mark(i) + " " + i.what() + " " + i.member() + ": " + i.rgct());
            }
            for (Dig.Mixin m : jar.mixins()) {
                System.out.println(indent + "  " + m.name() + " (" + m.side() + ") -> "
                        + String.join(", ", m.targets().stream().map(t -> t.replace('/', '.')).toList()));
                for (Dig.Item i : m.items()) {
                    System.out.println(indent + "    " + mark(i) + " " + i.what() + (i.member().isEmpty() ? "" : " " + i.member())
                            + (i.target().isEmpty() ? "" : " [" + i.target() + "]") + ": " + i.rgct());
                }
            }
        }
        System.out.println();
        for (Dig.Jar n : jar.nested()) {
            print(n, detail, indent + "  (in " + jar.id() + ") ", given);
        }
    }

    static String mark(Dig.Item i) {
        return switch (i.verdict()) {
            case OK -> "ok   ";
            case CAVEAT -> "ok*  ";
            case NEEDS -> "NOT  ";
        };
    }

    static String verdict(Dig.Jar jar, long needs, boolean fabricApi, List<String> mods) {
        if (needs > 0) {
            return "not yet: the translator, RGCT or OPWGB's stand-ins need what's above";
        }
        if (fabricApi) {
            return "translates; runs once Miracle Embroidery covers the Fabric API it calls";
        }
        return mods.isEmpty() ? "translates, and needs nothing but OPWGB" : "translates, and needs nothing but OPWGB and those mods";
    }

    static void totals(List<Dig.Jar> all) {
        long ok = 0;
        long caveat = 0;
        long needs = 0;
        Map<String, Integer> missing = new TreeMap<>();
        for (Dig.Jar j : all) {
            for (Dig.Jar x : withNested(j)) {
                ok += x.count(Dig.Verdict.OK);
                caveat += x.count(Dig.Verdict.CAVEAT);
                needs += x.count(Dig.Verdict.NEEDS);
                x.items().stream().filter(i -> i.verdict() == Dig.Verdict.NEEDS).forEach(i -> missing.merge(i.rgct(), 1, Integer::sum));
            }
        }
        long n = Math.max(1, ok + caveat + needs);
        System.out.println("All " + all.size() + " jar(s): " + ok + " translate, " + caveat + " with a caveat, " + needs + " not yet ("
                + Math.round(100.0 * (ok + caveat) / n) + "% translate)");
        System.out.println("Missing, most wanted first:");
        missing.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue())
                .forEach(e -> System.out.println("  " + e.getValue() + "x " + e.getKey()));
    }

    static List<Dig.Jar> withNested(Dig.Jar j) {
        List<Dig.Jar> out = new ArrayList<>();
        out.add(j);
        j.nested().forEach(n -> out.addAll(withNested(n)));
        return out;
    }
}
