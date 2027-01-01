package io.github.hronosin.miracle.cli;

import io.github.hronosin.miracle.bake.Bake;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Stream;

/**
 * {@code miracle bake}: compile, add fallbacks, jar, then check and bake against every target.
 * javac runs in-process through {@link javax.tools}; nothing but the JDK is needed.
 */
final class Builder {

    private Builder() {
    }

    static Path build(Project p) throws IOException {
        long started = System.nanoTime();
        Mojang.Version primary = Mojang.version(p.minecraft());
        if (primary.obfuscated()) {
            throw new Miracle.Heresy("minecraft = \"" + p.minecraft() + "\" is obfuscated. Write and compile against"
                    + " an unobfuscated version (26.1 or newer) and put " + p.minecraft() + " in targets instead:"
                    + " miracle bake translates for it.");
        }
        System.out.println("Baking " + p.name() + " " + p.version() + " against Minecraft " + primary.id());
        Path client = Mojang.clientJar(primary);
        List<Path> libs = Mojang.compileLibraries(primary);

        Path classes = p.buildDir().resolve("classes");
        wipe(classes);
        Files.createDirectories(classes);
        List<Path> base = new ArrayList<>();
        base.add(Miracle.loaderJar());
        if (p.usesToolchain()) {
            base.add(Miracle.toolchainJar());
        }
        if (p.usesHorizon()) {
            base.add(Miracle.horizonJar(p.horizonExperimental()));
        }
        base.addAll(p.against());

        List<Path> cp = new ArrayList<>(base);
        cp.addAll(libs);
        cp.add(client);
        compile(p.dir().resolve("src"), classes, cp, "main sources");

        copyTree(p.dir().resolve("resources"), classes);
        Files.copy(p.dir().resolve(Project.MOD_FILE), classes.resolve(Project.MOD_FILE));
        mirror(p, classes, primary.id());

        List<String> targets = Targets.expand(p.targets());
        if (p.targets().stream().anyMatch(Targets::isPattern)) {
            System.out.println("  targets " + p.targets() + " mean " + targets);
        }

        // Fallback functions: each against its own version's readable API and libraries, and only
        // for versions this bake is for.
        Path fallbacks = p.dir().resolve("fallback");
        if (Files.isDirectory(fallbacks)) {
            try (Stream<Path> dirs = Files.list(fallbacks)) {
                for (Path d : dirs.filter(Files::isDirectory).sorted().toList()) {
                    String v = d.getFileName().toString();
                    if (v.equals(primary.id())) {
                        System.out.println("  fallback/" + v + " skipped: " + v + " is the version the main sources are written for");
                        continue;
                    }
                    // fallback/26.4 also serves 26.4.1, 26.4.2... that have none of their own (6.4)
                    if (!targets.contains(v) && targets.stream().noneMatch(t -> t.startsWith(v + "."))) {
                        System.out.println("  fallback/" + v + " skipped: " + v + " isn't in targets");
                        continue;
                    }
                    Mojang.Version fv = Mojang.version(v);
                    List<Path> fcp = new ArrayList<>(base);
                    fcp.addAll(Mojang.compileLibraries(fv));
                    fcp.add(classes);
                    fcp.add(api(fv));
                    compile(d.resolve("src"), classes.resolve("META-INF/miracle/fallback/" + v), fcp, "fallbacks for " + v);
                }
            }
        }

        Path jar = p.jar();
        jar(classes, jar);

        List<String> args = new ArrayList<>(List.of("--native", primary.id() + "=" + client));
        if (p.usesToolchain()) {
            // Mods may extend the library's classes (Reliquary, Sanctuary...), and through them
            // override game methods: the baker has to see those classes to rename the overrides.
            args.add("--lib");
            args.add(Miracle.toolchainJar().toString());
        }
        for (Path other : p.against()) {
            args.add("--lib");
            args.add(other.toString());
        }
        for (String t : targets) {
            if (t.equals(primary.id())) {
                continue;
            }
            Mojang.Version v = Mojang.version(t);
            Path dict = Mojang.dictionary(v);
            if (v.obfuscated()) {
                args.add("--obf");
                args.add(t + "=" + dict.resolve("client.jar") + "," + dict.resolve("mappings.txt"));
            } else {
                args.add("--native");
                args.add(t + "=" + dict.resolve("client.jar"));
            }
        }
        args.add(jar.toString());
        bake(args.toArray(String[]::new));
        rawGraphics(jar);
        System.out.println("Baked: " + p.dir().relativize(jar));
        System.out.println(style((System.nanoTime() - started) / 1_000_000));
        return jar;
    }

    /**
     * The launchers' mirror (8.47): an mcmod.info from miracle.mod.toml, which Prism Launcher's
     * mod list (and MultiMC's, ATLauncher's) reads for name, version, description, authors and
     * icon. One the mod brings in resources/ stays, with a word if it says another id or version.
     */
    static void mirror(Project p, Path classes, String minecraft) throws IOException {
        java.util.function.Consumer<String> warn = w -> System.out.println("WARNING: " + w);
        io.github.hronosin.miracle.ModCard card;
        try {
            card = io.github.hronosin.miracle.ModCard.read(classes, warn);
        } catch (IllegalArgumentException e) {
            throw new Miracle.Heresy(e.getMessage());
        }
        Path own = classes.resolve(io.github.hronosin.miracle.ModCard.MIRROR);
        if (Files.exists(own)) {
            String text = Files.readString(own);
            boolean sameId = text.contains("\"" + card.id() + "\"");
            boolean sameVersion = text.contains("\"" + card.version() + "\"");
            if (!sameId || !sameVersion) {
                System.out.println("WARNING: resources/mcmod.info doesn't say " + (sameId ? "" : "id \"" + card.id() + "\"")
                        + (!sameId && !sameVersion ? " or " : "") + (sameVersion ? "" : "version \"" + card.version() + "\"")
                        + ", as miracle.mod.toml does; launchers show what it says. Delete it to have one made from"
                        + " miracle.mod.toml.");
            }
            return;
        }
        if (p.launcherMirror()) {
            io.github.hronosin.miracle.ModCard.mirror(classes, minecraft, w -> { });
        }
    }

    /** Tells the author, before any player, that the mod calls OpenGL or Vulkan past the game. */
    static void rawGraphics(Path jar) {
        try {
            io.github.hronosin.miracle.Reach.scan(jar).stream()
                    .filter(f -> f.kind() == io.github.hronosin.miracle.Reach.Kind.RAW_GRAPHICS).findFirst()
                    .ifPresent(f -> System.out.println("WARNING: this mod calls OpenGL or Vulkan directly (" + f.what() + " in " + f.where()
                            + "). On the Vulkan backend that breaks, and players starting with -Dmiracle.rawGraphics=refuse"
                            + " won't load it. Render through the game's own API (blaze3d, renderpearl), or Event Horizon's Lensing."));
        } catch (IOException | RuntimeException e) {
            // the label is a courtesy; the bake itself went fine
        }
    }

    /** How stylish the bake was, by how long it took (Devil May Cry rules; Gradle scores D on a good day). */
    static String style(long millis) {
        String rank;
        if (millis < 2500) {
            rank = "SSS  Smokin' Sexy Style!!  Jackpot!";
        } else if (millis < 4000) {
            rank = "SS   Sick Skills!";
        } else if (millis < 7000) {
            rank = "S    Savage!";
        } else if (millis < 12_000) {
            rank = "A    Apocalyptic!";
        } else if (millis < 20_000) {
            rank = "B    Badass!";
        } else if (millis < 40_000) {
            rank = "C    Crazy!";
        } else {
            rank = "D    Dismal. (first bakes download Minecraft; it gets better)";
        }
        return "Style: " + rank + "  (" + String.format(java.util.Locale.ROOT, "%.1f", millis / 1000.0) + "s)";
    }

    /** A jar with readable names to compile against: the client itself, or an API jar made from the dictionary. */
    static Path api(Mojang.Version v) throws IOException {
        Path dict = Mojang.dictionary(v);
        if (!v.obfuscated()) {
            return dict.resolve("client.jar");
        }
        Path api = dict.resolve("api.jar");
        Path mappings = dict.resolve("mappings.txt");
        if (!Files.isRegularFile(api) || Files.getLastModifiedTime(mappings).compareTo(Files.getLastModifiedTime(api)) > 0) {
            bake(new String[] {"--api", v.id() + "=" + dict.resolve("client.jar") + "," + mappings, api.toString()});
        }
        return api;
    }

    /**
     * The native tool's bake: it compiles and jars, then runs this for the baker and the raw
     * graphics label (the last argument is the jar); with a prefix ({@code --api}), the baker only.
     */
    static void plumbingBake(String[] args, String... prefix) throws IOException {
        String[] all = new String[prefix.length + args.length];
        System.arraycopy(prefix, 0, all, 0, prefix.length);
        System.arraycopy(args, 0, all, prefix.length, args.length);
        bake(all);
        if (prefix.length == 0 && args.length > 0) {
            rawGraphics(Path.of(args[args.length - 1]));
        }
    }

    private static void bake(String[] args) throws IOException {
        try {
            Bake.main(args);
        } catch (IOException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        }
    }

    private static void compile(Path src, Path out, List<Path> cp, String what) throws IOException {
        List<String> files;
        try (Stream<Path> s = Files.walk(src)) {
            files = s.filter(f -> f.toString().endsWith(".java")).map(Path::toString).sorted().toList();
        } catch (java.nio.file.NoSuchFileException e) {
            throw new Miracle.Heresy("No sources in " + src);
        }
        if (files.isEmpty()) {
            throw new Miracle.Heresy("No .java files in " + src);
        }
        Files.createDirectories(out);
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        if (javac == null) {
            throw new Miracle.Heresy("This Java has no compiler. Install a JDK 25, not just a JRE"
                    + " (Fedora: sudo dnf install java-25-openjdk-devel).");
        }
        List<String> args = new ArrayList<>(List.of("--release", "25", "-encoding", "UTF-8",
                "-Xlint:all,-serial,-path,-classfile,-processing", "-proc:none", "-d", out.toString(),
                "-cp", String.join(File.pathSeparator, cp.stream().map(Path::toString).toList())));
        args.addAll(files);
        System.out.println("  compiling " + what + " (" + files.size() + " file" + (files.size() == 1 ? "" : "s") + ")");
        if (javac.run(null, null, null, args.toArray(String[]::new)) != 0) {
            throw new Miracle.Heresy("The compiler has spoken against " + what + " (see above).");
        }
    }

    private static void copyTree(Path from, Path to) throws IOException {
        if (!Files.isDirectory(from)) {
            return;
        }
        try (Stream<Path> s = Files.walk(from)) {
            for (Path f : s.filter(Files::isRegularFile).toList()) {
                Path dest = to.resolve(from.relativize(f).toString());
                Files.createDirectories(dest.getParent());
                Files.copy(f, dest, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static void jar(Path classes, Path jar) throws IOException {
        Files.createDirectories(jar.getParent());
        Manifest mf = new Manifest();
        mf.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        mf.getMainAttributes().putValue("Created-By", "MiracleToolChain");
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar), mf);
             Stream<Path> s = Files.walk(classes)) {
            for (Path f : s.filter(Files::isRegularFile).sorted().toList()) {
                out.putNextEntry(new JarEntry(classes.relativize(f).toString().replace(File.separatorChar, '/')));
                Files.copy(f, out);
                out.closeEntry();
            }
        }
    }

    static void wipe(Path dir) throws IOException {
        Dust.wipe(dir);
    }
}
