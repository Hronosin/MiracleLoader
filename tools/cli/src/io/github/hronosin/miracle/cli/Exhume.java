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
            for (String a : args) {
                Path p = Path.of(a);
                Dig.Jar jar;
                try {
                    jar = Dig.jar(p.getFileName().toString(), Files.readAllBytes(p), game);
                } catch (IOException | RuntimeException e) {
                    System.out.println(p.getFileName() + ": " + e.getMessage());
                    System.out.println();
                    continue;
                }
                print(jar, detail, "");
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

    static void print(Dig.Jar jar, boolean detail, String indent) {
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
        if (!mods.isEmpty()) {
            System.out.println(indent + "  needs mods: " + String.join(", ", mods));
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
            print(n, detail, indent + "  (in " + jar.id() + ") ");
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
