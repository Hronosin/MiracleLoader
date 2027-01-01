import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * MiracleLoader's build. No Gradle, no Maven, no Loom: javac and jar, as promised, and the same
 * on Linux, macOS and Windows. Run it from the repository root with Java 25:
 *
 * <pre>
 *   java tools/build/Build.java        (build.sh and build.cmd do exactly this)
 * </pre>
 *
 * <p>Environment: {@code JAVA_HOME} (which JDK), {@code MC_JAR} + {@code MC_LIBS} (a Minecraft
 * 26.x client and the folder with exactly its libraries), {@code PRISM_DATA} (Prism Launcher's
 * data folder, if it isn't in the usual place), {@code MIRACLE_TARGETS} (versions to bake for;
 * default {@code 1.21.11 26.*}), {@code MIRACLE_OFFLINE=1} (use only cached dictionaries),
 * {@code MIRACLE_HOME} and {@code MIRACLE_DICTIONARIES} (where the caches are), {@code MIRACLE_MC}
 * (which cached Minecraft to compile the toolchain against; default {@link #GAME}).
 *
 * <p>Written in Java 11's syntax on purpose, so that an older JDK can still run it far enough to
 * say which JDK is needed.
 */
public final class Build {

    static final int NEEDED = 25;
    static final Path OUT = Paths.get("build");
    static final String SEP = File.pathSeparator;
    static final String OS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
    static final boolean WINDOWS = OS.contains("win");
    static final boolean MAC = OS.contains("mac");
    /** Scripture nobody asked for, in the places nobody looks (the third copy is in MiracleMain). */
    static final String GOSPEL = "Linus Torvalds loves C++. [citation needed]";
    static final List<String> REAL_MODS = List.of("dirt-diamonds", "super-jump", "sprint-jump", "jump-counter", "hallelujah");

    static javax.tools.JavaCompiler javac;
    static java.util.spi.ToolProvider jar;
    static Path dicts;
    static Path testDicts;

    /** A build that can't go on; the message says why. */
    static final class Failure extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Failure(String message) {
            super(message);
        }
    }

    private Build() {
    }

    public static void main(String[] args) {
        try {
            checkJdk();
            if (!Files.isDirectory(Paths.get("loader")) || !Files.isDirectory(Paths.get("toolchain"))) {
                throw new Failure("Run the build from MiracleLoader's folder (the one with build.sh and build.cmd).");
            }
            build();
        } catch (Failure f) {
            System.err.println(f.getMessage());
            System.exit(1);
        } catch (IOException | UncheckedIOException e) {
            System.err.println("Build failed: " + e);
            if (WINDOWS) {
                System.err.println("(On Windows this is often a file still open in a running game or an Explorer window.)");
            }
            System.exit(1);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.exit(130);
        }
    }

    static void checkJdk() {
        int feature = Runtime.version().feature();
        javac = javax.tools.ToolProvider.getSystemJavaCompiler();
        if (feature < NEEDED || javac == null) {
            String found = "Java " + feature + " at " + System.getProperty("java.home")
                    + (javac == null ? " (a JRE: it has no javac)" : "");
            throw new Failure("Need a JDK " + NEEDED + " or newer (the ClassFile API and Minecraft 26.x both want it), found: "
                    + found + ".\n" + installHint()
                    + "\nWith several JDKs installed, point JAVA_HOME at the new one.");
        }
        jar = java.util.spi.ToolProvider.findFirst("jar")
                .orElseThrow(() -> new Failure("This JDK has no jar tool. Install a full JDK " + NEEDED + "."));
    }

    static String installHint() {
        if (WINDOWS) {
            return "Windows: winget install EclipseAdoptium.Temurin." + NEEDED + ".JDK (or the installer from adoptium.net).";
        }
        if (MAC) {
            return "macOS: brew install --cask temurin (or the installer from adoptium.net).";
        }
        return "Fedora: sudo dnf install java-" + NEEDED + "-openjdk-devel; Debian/Ubuntu: sudo apt install openjdk-"
                + NEEDED + "-jdk; or adoptium.net.";
    }

    // --- the build --------------------------------------------------------------------------

    static void build() throws IOException, InterruptedException {
        Path home = env("MIRACLE_HOME") != null ? Paths.get(env("MIRACLE_HOME"))
                : Paths.get(System.getProperty("user.home"), ".cache", "miracle");
        dicts = env("MIRACLE_DICTIONARIES") != null ? Paths.get(env("MIRACLE_DICTIONARIES")) : home.resolve("dictionaries");
        testDicts = OUT.resolve("test-dictionaries");

        deleteTree(OUT);
        mkdirs(OUT.resolve("classes"));
        mkdirs(OUT.resolve("mods"));
        mkdirs(OUT.resolve("test-mods"));

        // The icon goes into the loader's and the library's jars, and so does the gospel: a
        // dotfile here, the jar's ZIP comment (unzip -z) below.
        for (String j : List.of("miracle-loader", "miracle-toolchain", "opwgb", "miracle-embroidery")) {
            Path classes = OUT.resolve("classes").resolve(j);
            mkdirs(classes.resolve("META-INF/miracle"));
            // A module with a face of its own keeps it; its resources are copied later.
            if (!Files.exists(Paths.get(j, "resources", "icon.png"))) {
                Files.copy(Paths.get("docs/icon.png"), classes.resolve("icon.png"));
            }
            Files.writeString(classes.resolve("META-INF/miracle/.gospel"), GOSPEL + "\n");
        }

        Path loaderJar = OUT.resolve("miracle-loader.jar");
        say("==> loader");
        // The one class any Java can run: on a Java older than 25 it finds a newer one and relaunches.
        compile(List.of("--release", "8", "-encoding", "UTF-8", "-Xlint:all,-options,-serial", "-Werror",
                "-d", OUT.resolve("classes/miracle-loader").toString(),
                "loader/boot/src/io/github/hronosin/miracle/Resurrection.java",
                "loader/boot/src/io/github/hronosin/miracle/Agent.java"));
        buildJar(Paths.get("loader"), loaderJar, null, null);
        // -javaagent:miracle-loader.jar: the agent's entry point, also Java 8.
        Path loaderManifest = OUT.resolve("classes/loader-manifest.txt");
        Files.writeString(loaderManifest, "Premain-Class: io.github.hronosin.miracle.Agent\n");
        runJar("--update", "--file", loaderJar.toString(), "--manifest", loaderManifest.toString());
        preach(loaderJar);
        // Sources, for IDEs (miracle scriptorium attaches them): the API's docs on hover.
        runJar("--create", "--file", OUT.resolve("miracle-loader-sources.jar").toString(),
                "-C", "loader/src", ".", "-C", "loader/boot/src", ".");

        say("==> miracle-bake");
        Path bakeJar = OUT.resolve("miracle-bake.jar");
        buildJar(Paths.get("tools/bake"), bakeJar, null, null);
        Path bakeManifest = OUT.resolve("classes/bake-manifest.txt");
        Files.writeString(bakeManifest, "Main-Class: io.github.hronosin.miracle.bake.Bake\n");
        runJar("--update", "--file", bakeJar.toString(), "--manifest", bakeManifest.toString());

        say("==> miracle (MiracleToolChain command line)");
        Path cliClasses = OUT.resolve("classes/miracle");
        mkdirs(cliClasses);
        List<String> cliSources = new ArrayList<>(sources(Paths.get("tools/cli/src")));
        cliSources.addAll(sources(Paths.get("tools/bake/src")));
        cliSources.addAll(sources(Paths.get("opwgb/src/io/github/hronosin/miracle/opwgb/read")));   // OPWGB's reader: miracle exhume
        // and its translator: exhume says what translating finds (OPWGB's stand-ins, from opwgb.jar next to miracle.jar)
        cliSources.addAll(sources(Paths.get("opwgb/src/io/github/hronosin/miracle/opwgb/translate")));
        javac(loaderJar.toString(), cliClasses, cliSources);
        copyTree(Paths.get("tools/cli/resources"), cliClasses);
        Path cliManifest = OUT.resolve("classes/cli-manifest.txt");
        Files.writeString(cliManifest, "Main-Class: io.github.hronosin.miracle.cli.Miracle\nClass-Path: miracle-loader.jar\n");
        Path cliJar = OUT.resolve("miracle.jar");
        runJar("--create", "--file", cliJar.toString(), "--manifest", cliManifest.toString(), "-C", cliClasses.toString(), ".");

        say("==> fake game");
        Path fakeGame = OUT.resolve("fake-minecraft.jar");
        debugInfo = true;       // local variable tables, as the real game has them: RGCT's locals read them
        buildJar(Paths.get("examples/fake-game"), fakeGame, null, null);
        debugInfo = false;

        say("==> fake obfuscated game (for OSHI tests)");
        Path fakeObf = OUT.resolve("fake-minecraft-obf.jar");
        buildJar(Paths.get("test-fixtures/fake-obf-game"), fakeObf, null, null);
        mkdirs(testDicts.resolve("fake-obf"));
        Files.copy(fakeObf, testDicts.resolve("fake-obf/client.jar"));
        Files.copy(Paths.get("test-fixtures/fake-obf-game/mappings.txt"), testDicts.resolve("fake-obf/mappings.txt"));

        String api = cp(loaderJar, fakeGame);

        say("==> example mods");
        buildJar(Paths.get("examples/hello-mod"), OUT.resolve("mods/hello-mod.jar"), api, null);
        buildJar(Paths.get("examples/chaos-mod"), OUT.resolve("mods/chaos-mod.jar"), api, null);
        // Real-game mod: needs only the loader on the class path, no Minecraft jar.
        buildJar(Paths.get("examples/title-mod"), OUT.resolve("title-mod.jar"), loaderJar.toString(), null);

        say("==> apocrypha (what Java took away, back as library mods)");
        Path bind = OUT.resolve("apocrypha/apocrypha-bind.jar");
        buildJar(Paths.get("apocrypha/bind"), bind, null, null);

        say("==> OPWGB (Old Problems Will Go Back: Fabric mods, translated)");
        Path opwgb = OUT.resolve("opwgb.jar");
        // OW2 ASM, whole, in OPWGB's jar: Fabric's loader gives its mods ASM (Sodium writes classes with it)
        List<Path> asm = asm(home);
        buildJar(Paths.get("opwgb"), opwgb, loaderJar + SEP + String.join(SEP, asm.stream().map(Path::toString).toList()), null);
        Path asmClasses = OUT.resolve("classes/asm");
        for (Path j : asm) {
            unpack(j, asmClasses);
        }
        mkdirs(asmClasses.resolve("META-INF/opwgb"));
        Files.copy(Paths.get("opwgb/ASM-LICENSE.txt"), asmClasses.resolve("META-INF/opwgb/ASM-LICENSE.txt"));
        runJar("--update", "--file", opwgb.toString(), "-C", asmClasses.toString(), ".");
        preach(opwgb);

        realGame(loaderJar, cliJar, bakeJar);

        say("==> test mods");
        Path testMods = OUT.resolve("test-mods");
        // dep-lib first: needs-lib compiles against it; heir-lib too: heir-mod extends its class.
        buildJar(Paths.get("tests/dep-lib"), testMods.resolve("dep-lib.jar"), api, loaderJar.toString());
        buildJar(Paths.get("tests/heir-lib"), testMods.resolve("heir-lib.jar"), api, loaderJar.toString());
        // chan-lib-x too: chan-bold calls what only the experimental channel has.
        buildJar(Paths.get("tests/chan-lib-x"), testMods.resolve("chan-lib-x.jar"), api, loaderJar.toString());
        // OPWGB's Fabric-style test mods compile against stand-ins for Mixin's annotations and Fabric's API
        Path mixinApi = OUT.resolve("mixin-api.jar");
        buildJar(Paths.get("test-fixtures/mixin-api"), mixinApi, null, null);
        for (Path m : children(Paths.get("tests"))) {
            String name = m.getFileName().toString();
            if (name.equals("dep-lib") || name.equals("heir-lib") || name.equals("chan-lib-x")) {
                continue;
            }
            if (Files.isRegularFile(m.resolve("resources/fabric.mod.json"))) {
                // Fabric's and Mixin's runtime classes are OPWGB's stand-ins; their annotations, the test stand-ins
                debugInfo = true;
                buildJar(m, testMods.resolve(name + ".jar"), api + SEP + opwgb + SEP + mixinApi, null);
                debugInfo = false;
                continue;
            }
            buildJar(m, testMods.resolve(name + ".jar"), api + SEP + cp(testMods.resolve("dep-lib.jar"),
                    testMods.resolve("heir-lib.jar"), testMods.resolve("chan-lib-x.jar"), bind), loaderJar.toString());
        }

        say("Built. Try: " + (WINDOWS ? "run.cmd" : "./run.sh"));
    }

    /**
     * The library and the real-game examples, compiled against Minecraft itself: the client jar
     * AND the libraries that version uses (Minecraft's classes extend Brigadier, DataFixerUpper...).
     * Found from Prism Launcher, from MiracleToolChain's download cache (anything 'miracle pray'
     * ever ran), or from MC_JAR + MC_LIBS.
     */
    static void realGame(Path loaderJar, Path cliJar, Path bakeJar) throws IOException, InterruptedException {
        say("==> real-game mods (compiled against Minecraft itself)");
        Path prism = prismRoot();
        Path mcJar = env("MC_JAR") != null ? Paths.get(env("MC_JAR")) : null;
        if (mcJar == null && prism != null) {
            mcJar = newestPrismClient(prism);
        }
        List<Path> libs = null;
        if (mcJar != null && Files.isRegularFile(mcJar)) {
            if (env("MC_LIBS") != null) {
                try (Stream<Path> s = Files.walk(Paths.get(env("MC_LIBS")))) {
                    libs = s.filter(p -> p.toString().endsWith(".jar")).sorted().collect(Collectors.toList());
                }
            } else if (prism != null) {
                // Only the libraries this version declares, per Prism's metadata. Globbing the whole
                // libraries folder drags in every other instance's jars (old Forge and friends).
                String version = mcJar.getParent().getFileName().toString();
                libs = prismClasspath(prism, version);
                if (libs == null) {
                    say("    no Prism metadata for " + version + " (launch that instance once)");
                }
            }
        }
        Path home = env("MIRACLE_HOME") != null ? Paths.get(env("MIRACLE_HOME"))
                : Paths.get(System.getProperty("user.home"), ".cache", "miracle");
        if (libs == null && env("MC_JAR") == null) {
            Path cached = gameVersionDir(home.resolve("minecraft/versions"));
            if (cached != null && Files.isRegularFile(cached.resolve("client.jar"))) {
                // The toolchain knows exactly which libraries that version compiles against (all cached).
                List<String> out = capture(List.of(javaExe(), "-jar", cliJar.toString(), "classpath",
                        cached.getFileName().toString()), null);
                String last = out.isEmpty() ? "" : out.get(out.size() - 1);
                List<Path> all = new ArrayList<>();
                for (String p : last.split(Pattern.quote(SEP))) {
                    if (!p.isEmpty()) {
                        all.add(Paths.get(p));
                    }
                }
                if (!all.isEmpty()) {
                    mcJar = all.get(0);
                    libs = all.subList(1, all.size());
                }
            }
        }
        if (libs == null || mcJar == null) {
            say("    skipped: no Minecraft 26.x jar + libraries found (launch a 26.x instance in Prism once, run"
                    + " 'miracle pray' once, or set MC_JAR=... MC_LIBS=...)");
            return;
        }
        say("    against " + mcJar + " (" + libs.size() + " libraries)");
        String libsCp = loaderJar + SEP + join(libs);
        String mcCp = mcJar + (libs.isEmpty() ? "" : SEP + join(libs));

        mirrorMc = versionId(mcJar);
        say("==> MiracleToolChain library");
        Path toolchain = OUT.resolve("miracle-toolchain.jar");
        buildJar(Paths.get("toolchain"), toolchain, loaderJar + SEP + mcCp, libsCp);
        runJar("--create", "--file", OUT.resolve("miracle-toolchain-sources.jar").toString(), "-C", "toolchain/src", ".");

        say("==> Miracle Embroidery (Fabric API, for OPWGB's translated mods)");
        Path embroidery = OUT.resolve("miracle-embroidery.jar");
        // against the library (its packs), OPWGB's Fabric Loader (what Fabric API's signatures name),
        // and the game with what Embroidery's own classes need of it opened (widen.txt)
        Path widened = widen(Paths.get("embroidery", "widen.txt"), mcJar, OUT.resolve("widened").resolve("embroidery"));
        buildJar(Paths.get("embroidery"), embroidery,
                loaderJar + SEP + toolchain + SEP + OUT.resolve("opwgb.jar") + SEP + widened + SEP + mcCp, libsCp);
        runJar("--create", "--file", OUT.resolve("miracle-embroidery-sources.jar").toString(), "-C", "embroidery/src", ".");

        say("==> Event Horizon Extension");
        Path horizon = OUT.resolve("event-horizon.jar");
        buildJar(Paths.get("horizon"), horizon, cp(loaderJar, toolchain) + SEP + mcCp, libsCp + SEP + toolchain);
        runJar("--create", "--file", OUT.resolve("event-horizon-sources.jar").toString(), "-C", "horizon/src", ".");
        say("==> Event Horizon Extension, experimental channel");
        Path horizonX = OUT.resolve("event-horizon-experimental.jar");
        Path stagedX = experimental(Paths.get("horizon"));
        buildJar(stagedX, horizonX, cp(loaderJar, toolchain) + SEP + mcCp, libsCp + SEP + toolchain);
        runJar("--create", "--file", OUT.resolve("event-horizon-experimental-sources.jar").toString(), "-C", stagedX.resolve("src").toString(), ".");
        for (String m : REAL_MODS) {
            buildJar(Paths.get("examples", m), OUT.resolve(m + ".jar"), cp(loaderJar, toolchain) + SEP + mcCp,
                    libsCp + SEP + toolchain);
        }

        mirrorMc = null;

        // OSHI: dictionaries for every supported version, fetched automatically (cached: only new
        // versions download anything).
        List<String> targets = new ArrayList<>(Arrays.asList(
                (env("MIRACLE_TARGETS") != null ? env("MIRACLE_TARGETS") : "1.21.11 26.*").trim().split("\\s+")));
        if (!"1".equals(env("MIRACLE_OFFLINE"))) {
            say("==> dictionaries (" + String.join(" ", targets) + ")");
            List<String> cmd = new ArrayList<>(List.of(javaExe(), "-jar", cliJar.toString(), "dictionary"));
            cmd.addAll(targets);
            List<String> out = new ArrayList<>();
            int code = capture(cmd, Map.of("MIRACLE_DICTIONARIES", dicts.toString()), out);
            if (!out.isEmpty()) {
                say(out.get(out.size() - 1));
            }
            if (code != 0) {
                say("    couldn't fetch dictionaries; baking with what's cached");
            }
        }
        // Check the mods against every cached dictionary, and bake a variant for each obfuscated one.
        String mcId = versionId(mcJar);
        List<String> bakeArgs = new ArrayList<>(List.of("--native", mcId + "=" + mcJar));
        // Only the targets: a dictionary some other project fetched into the shared cache isn't
        // a promise that these mods work there.
        for (Path d : children(dicts)) {
            if (!Files.isRegularFile(d.resolve("client.jar")) || !isTarget(d.getFileName().toString(), targets)) {
                continue;
            }
            String v = d.getFileName().toString();
            if (Files.isRegularFile(d.resolve("mappings.txt"))) {
                bakeArgs.addAll(List.of("--obf", v + "=" + d.resolve("client.jar") + "," + d.resolve("mappings.txt")));
            } else if (!v.equals(mcId)) {
                bakeArgs.addAll(List.of("--native", v + "=" + d.resolve("client.jar")));
            }
        }
        if (bakeArgs.size() <= 2) {
            say("    not baked: no dictionaries in " + dicts + ". These mods run on unobfuscated versions (26.x) only.");
            say("    Connect to the internet once (or set MIRACLE_TARGETS) and build again.");
        } else {
            say("==> baking (OSHI)");
            List<String> cmd = new ArrayList<>(List.of(javaExe(), "-jar", bakeJar.toString(), "--lib", toolchain.toString()));
            cmd.addAll(bakeArgs);
            cmd.add(toolchain.toString());
            cmd.add(horizon.toString());
            cmd.add(horizonX.toString());
            cmd.add(embroidery.toString()); // 26.4's Fabric API has other shapes: its fallbacks make its variant
            for (String m : REAL_MODS) {
                cmd.add(OUT.resolve(m + ".jar").toString());
            }
            cmd.add(OUT.resolve("title-mod.jar").toString());
            run(cmd);
        }
        preach(toolchain); // after baking: baking rewrites the jar
        preach(embroidery);
        preach(horizon);
        preach(horizonX);
    }

    /**
     * A library's experimental channel: its sources with {@code experimental/} laid over them.
     * A file there with the same path replaces the stable one, a new file is added, and
     * {@code experimental/miracle.mod.toml} (with {@code channel = "experimental"}) is the
     * jar's. One tree, so what stabilizes only moves out of {@code experimental/}.
     */
    static Path experimental(Path lib) throws IOException {
        Path x = lib.resolve("experimental");
        if (!Files.isRegularFile(x.resolve("miracle.mod.toml"))) {
            throw new IOException(x + " needs a miracle.mod.toml of its own (with channel = \"experimental\")");
        }
        Path staged = OUT.resolve("staged").resolve(lib.getFileName() + "-experimental");
        for (String part : List.of("src", "resources", "fallback", "baked")) {
            copyTree(lib.resolve(part), staged.resolve(part));
            copyTree(x.resolve(part), staged.resolve(part));
        }
        Files.copy(x.resolve("miracle.mod.toml"), staged.resolve("miracle.mod.toml"), StandardCopyOption.REPLACE_EXISTING);
        return staged;
    }

    // --- jars -------------------------------------------------------------------------------

    /**
     * Compiles {@code src/src} into a jar, with {@code miracle.mod.toml}, {@code resources/},
     * OSHI fallbacks ({@code fallback/<version>/src}, against that version's readable API; fcp is
     * their class path, like cp but without the game jar) and hand-made variants
     * ({@code baked/<version>/src}, for the tests).
     */
    /**
     * Copies of the game's classes the spec names, with what it names opened (public, not final):
     * for compiling against only, never packed. Lines: {@code class C}, {@code field C name desc},
     * {@code method C name desc}.
     */
    static Path widen(Path spec, Path gameJar, Path out) throws IOException {
        if (Files.exists(out)) {
            deleteTree(out);
        }
        Files.createDirectories(out);
        if (!Files.isRegularFile(spec)) {
            return out;
        }
        Map<String, List<String[]>> byClass = new LinkedHashMap<>();
        for (String line : Files.readAllLines(spec)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] f = line.trim().split(" ");
            byClass.computeIfAbsent(f[1], k -> new ArrayList<>()).add(f);
            if (f[0].equals("class") && f[1].contains("$")) {
                // a nested class: javac reads its access from the InnerClasses of its outer class too
                String outer = f[1].substring(0, f[1].lastIndexOf('$'));
                byClass.computeIfAbsent(outer, k -> new ArrayList<>()).add(new String[] {"inner", f[1]});
            }
        }
        try (ZipFile zip = new ZipFile(gameJar.toFile())) {
            for (Map.Entry<String, List<String[]>> e : byClass.entrySet()) {
                ZipEntry entry = zip.getEntry(e.getKey() + ".class");
                if (entry == null) {
                    throw new IOException(spec + ": the game has no " + e.getKey());
                }
                byte[] bytes;
                try (InputStream in = zip.getInputStream(entry)) {
                    bytes = in.readAllBytes();
                }
                List<String[]> wants = e.getValue();
                java.lang.classfile.ClassFile cf = java.lang.classfile.ClassFile.of();
                byte[] opened = cf.transformClass(cf.parse(bytes), (b, el) -> {
                    if (el instanceof java.lang.classfile.MethodModel m && wants.stream().anyMatch(w -> w[0].equals("method")
                            && m.methodName().equalsString(w[2]) && m.methodType().equalsString(w[3]))) {
                        b.transformMethod(m, (mb, me) -> {
                            if (me instanceof java.lang.classfile.AccessFlags) {
                                mb.withFlags(open(m.flags().flagsMask()));
                            } else {
                                mb.with(me);
                            }
                        });
                    } else if (el instanceof java.lang.classfile.FieldModel fm && wants.stream().anyMatch(w -> w[0].equals("field")
                            && fm.fieldName().equalsString(w[2]) && fm.fieldType().equalsString(w[3]))) {
                        b.transformField(fm, (fb, fe) -> {
                            if (fe instanceof java.lang.classfile.AccessFlags) {
                                fb.withFlags(open(fm.flags().flagsMask()));
                            } else {
                                fb.with(fe);
                            }
                        });
                    } else if (el instanceof java.lang.classfile.AccessFlags af && wants.stream().anyMatch(w -> w[0].equals("class"))) {
                        b.withFlags(open(af.flagsMask()));
                    } else if (el instanceof java.lang.classfile.attribute.InnerClassesAttribute ic) {
                        // the nested classes opened, as their outer class and they themselves list them
                        java.util.Set<String> inner = new java.util.HashSet<>();
                        for (String[] w : byClass.values().stream().flatMap(List::stream).toList()) {
                            if (w[0].equals("class") || w[0].equals("inner")) {
                                inner.add(w[1]);
                            }
                        }
                        b.with(java.lang.classfile.attribute.InnerClassesAttribute.of(ic.classes().stream()
                                .map(c -> !inner.contains(c.innerClass().asInternalName()) ? c
                                        : java.lang.classfile.attribute.InnerClassInfo.of(c.innerClass(), c.outerClass(), c.innerName(),
                                                open(c.flagsMask()) & ~java.lang.reflect.Modifier.FINAL | (c.flagsMask() & java.lang.reflect.Modifier.FINAL)))
                                .toList()));
                    } else {
                        b.with(el);
                    }
                });
                Path to = out.resolve(e.getKey() + ".class");
                Files.createDirectories(to.getParent());
                Files.write(to, opened);
            }
        }
        return out;
    }

    /** Public, not private, protected or final. */
    private static int open(int flags) {
        return (flags & ~(java.lang.reflect.Modifier.PRIVATE | java.lang.reflect.Modifier.PROTECTED | java.lang.reflect.Modifier.FINAL))
                | java.lang.reflect.Modifier.PUBLIC;
    }

    /** OW2 ASM's version OPWGB carries (Fabric Loader 0.20's), and its jars' SHA-256, as Maven Central has them. */
    static final String ASM_VERSION = "9.10.1";
    static final String[][] ASM = {
            {"asm", "ed825d10ab1399c8c0cb669e688cf0c8c82629b4c8399b58352b68e92ca10fcb"},
            {"asm-tree", "3dfb0d5b6a106cd40b5b250e39935fbf2f927f4477546a5369a3ac609cf0506b"},
            {"asm-analysis", "dede75a21306b65974ecd8f87114ff6970f09fb794157a4ca09ab25c888c2bfc"},
            {"asm-commons", "6d0abefb7cbf972ea16edb37ec14835372505063a45f976ab7ea889ed9497895"},
            {"asm-util", "1bb99d091fba2597dc6d51193e9bbcf0d8447e7ed96bd8f0198b18152f09655c"},
    };

    /**
     * ASM's jars, fetched once from Maven Central into the cache ({@code <MIRACLE_HOME>/asm/<version>})
     * and checked against {@link #ASM}'s hashes, every build: a jar that doesn't match is never used.
     * Offline ({@code MIRACLE_OFFLINE=1}), only the cache.
     */
    static List<Path> asm(Path home) throws IOException, InterruptedException {
        Path dir = home.resolve("asm").resolve(ASM_VERSION);
        mkdirs(dir);
        List<Path> out = new ArrayList<>();
        java.net.http.HttpClient http = null;
        for (String[] a : ASM) {
            Path jar = dir.resolve(a[0] + "-" + ASM_VERSION + ".jar");
            if (!Files.isRegularFile(jar) || !sha256(jar).equals(a[1])) {
                if ("1".equals(env("MIRACLE_OFFLINE"))) {
                    throw new Failure("OPWGB needs ASM " + ASM_VERSION + " (" + a[0] + "), not in " + dir
                            + " yet; build once online (without MIRACLE_OFFLINE)");
                }
                if (http == null) {
                    say("==> ASM " + ASM_VERSION + " (for OPWGB, from Maven Central, once)");
                    http = java.net.http.HttpClient.newBuilder().followRedirects(java.net.http.HttpClient.Redirect.NORMAL).build();
                }
                String url = "https://repo1.maven.org/maven2/org/ow2/asm/" + a[0] + "/" + ASM_VERSION + "/" + a[0] + "-" + ASM_VERSION + ".jar";
                var response = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(url))
                        .header("User-Agent", "MiracleLoader-build").build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() != 200) {
                    throw new Failure("Couldn't fetch " + url + ": HTTP " + response.statusCode());
                }
                Path part = dir.resolve(jar.getFileName() + ".part");
                Files.write(part, response.body());
                if (!sha256(part).equals(a[1])) {
                    Files.delete(part);
                    throw new Failure(url + " isn't the jar MiracleLoader knows (its SHA-256 differs): not used");
                }
                Files.move(part, jar, StandardCopyOption.REPLACE_EXISTING);
            }
            out.add(jar);
        }
        return out;
    }

    static String sha256(Path file) throws IOException {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A jar's classes into a directory: not its manifest, nor its module-info (OPWGB's jar is no module). */
    static void unpack(Path jar, Path into) throws IOException {
        try (var z = new java.util.zip.ZipFile(jar.toFile())) {
            for (var e : java.util.Collections.list(z.entries())) {
                String n = e.getName();
                if (e.isDirectory() || n.equals("META-INF/MANIFEST.MF") || n.endsWith("module-info.class")) {
                    continue;
                }
                Path to = into.resolve(n).normalize();
                if (!to.startsWith(into)) {
                    throw new IOException(jar + ": " + n + " points outside");
                }
                mkdirs(to.getParent());
                try (var in = z.getInputStream(e)) {
                    Files.copy(in, to, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    static void buildJar(Path src, Path jarFile, String cp, String fcp) throws IOException, InterruptedException {
        String name = jarFile.getFileName().toString().replaceFirst("\\.jar$", "");
        Path classes = OUT.resolve("classes").resolve(name);
        mkdirs(classes);
        javac(cp, classes, sources(src.resolve("src")));
        if (Files.isRegularFile(src.resolve("miracle.mod.toml"))) {
            Files.copy(src.resolve("miracle.mod.toml"), classes.resolve("miracle.mod.toml"), StandardCopyOption.REPLACE_EXISTING);
        }
        copyTree(src.resolve("resources"), classes);
        mirror(classes);
        for (Path f : children(src.resolve("fallback"))) {
            String v = f.getFileName().toString();
            Path api = apiFor(v);
            if (api == null) {
                say("    " + src.getFileName() + ": fallbacks for " + v + " skipped, no dictionary (miracle dictionary " + v + ")");
                continue;
            }
            javac((fcp == null ? "" : fcp + SEP) + classes + SEP + api, classes.resolve("META-INF/miracle/fallback").resolve(v),
                    sources(f.resolve("src")));
        }
        List<Path> baked = children(src.resolve("baked"));
        if (!baked.isEmpty()) {
            List<String> versions = new ArrayList<>();
            for (Path b : baked) {
                String v = b.getFileName().toString();
                versions.add("\"" + v + "\"");
                javac(cp, classes.resolve("META-INF/miracle/baked").resolve(v), sources(b.resolve("src")));
            }
            Files.writeString(classes.resolve("META-INF/miracle/bake.toml"),
                    "baked = [" + String.join(",", versions) + "]\nchecked = []\n");
        }
        runJar("--create", "--file", jarFile.toString(), "-C", classes.toString(), ".");
    }

    /** The Minecraft version the mods being built now are compiled against, for their mcmod.info; null: the fake game. */
    static String mirrorMc;
    static ClassLoader cardLoader;

    /**
     * The launchers' mirror of a mod's miracle.mod.toml (SPEC 8.47): mcmod.info, written by the
     * loader's own ModCard, the one the toolchain's bake uses too. A test mod whose card is broken
     * on purpose gets none.
     */
    static void mirror(Path classes) throws IOException {
        if (!Files.isRegularFile(classes.resolve("miracle.mod.toml"))) {
            return;
        }
        try {
            if (cardLoader == null) {
                cardLoader = new java.net.URLClassLoader(new java.net.URL[] {OUT.resolve("miracle-loader.jar").toUri().toURL()},
                        ClassLoader.getPlatformClassLoader());
            }
            Class<?> card = Class.forName("io.github.hronosin.miracle.ModCard", true, cardLoader);
            java.util.function.Consumer<String> quiet = w -> { };
            card.getMethod("mirror", Path.class, String.class, java.util.function.Consumer.class)
                    .invoke(null, classes, mirrorMc, quiet);
        } catch (java.lang.reflect.InvocationTargetException e) {
            if (e.getCause() instanceof IllegalArgumentException) {
                return;
            }
            throw new IOException("mcmod.info for " + classes + ": " + e.getCause(), e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IOException("the loader's ModCard: " + e, e);
        }
    }

    /**
     * A jar with readable names for a version, to compile fallbacks against; null without a
     * dictionary. Obfuscated versions get an API jar made from their mappings, cached beside them.
     */
    static Path apiFor(String v) throws IOException, InterruptedException {
        for (Path d : List.of(dicts.resolve(v), testDicts.resolve(v))) {
            Path client = d.resolve("client.jar");
            if (!Files.isRegularFile(client)) {
                continue;
            }
            Path mappings = d.resolve("mappings.txt");
            if (!Files.isRegularFile(mappings)) {
                return client;
            }
            Path api = d.resolve("api.jar");
            if (!Files.isRegularFile(api) || newer(mappings, api) || newer(client, api)) {
                run(List.of(javaExe(), "-jar", OUT.resolve("miracle-bake.jar").toString(),
                        "--api", v + "=" + client + "," + mappings, api.toString()));
            }
            return api;
        }
        return null;
    }

    /** {@code -g} for the next javac: names of locals and all. */
    static boolean debugInfo;

    static void javac(String cp, Path out, List<String> files) {
        List<String> args = new ArrayList<>(List.of("--release", String.valueOf(NEEDED), "-encoding", "UTF-8",
                // Lint our code, not the environment's quirks: -path is a stale jar manifest
                // somewhere on the class path, -classfile annotations inside Minecraft's jar whose
                // classes aren't shipped (JetBrains @Contract).
                "-Xlint:all,-serial,-path,-classfile", "-Werror"));
        if (debugInfo) {
            args.add("-g");
        }
        if (cp != null && !cp.isEmpty()) {
            args.add("-cp");
            args.add(cp);
        }
        args.add("-d");
        args.add(out.toString());
        args.addAll(files);
        compile(args);
    }

    static void compile(List<String> args) {
        if (javac.run(null, null, null, args.toArray(new String[0])) != 0) {
            throw new Failure("The compiler has spoken (see above).");
        }
    }

    static void runJar(String... args) {
        if (jar.run(System.out, System.err, args) != 0) {
            throw new Failure("jar " + String.join(" ", args) + " failed.");
        }
    }

    /** Puts the gospel into a jar's ZIP comment (unzip -z shows it): the jar is copied entry by entry. */
    static void preach(Path jarFile) throws IOException {
        Path tmp = jarFile.resolveSibling(jarFile.getFileName() + ".tmp");
        try (ZipFile in = new ZipFile(jarFile.toFile());
             ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(tmp))) {
            Enumeration<? extends ZipEntry> entries = in.entries();
            while (entries.hasMoreElements()) {
                ZipEntry e = entries.nextElement();
                ZipEntry copy = new ZipEntry(e.getName());
                copy.setTime(e.getTime());
                out.putNextEntry(copy);
                try (InputStream is = in.getInputStream(e)) {
                    is.transferTo(out);
                }
                out.closeEntry();
            }
            out.setComment(GOSPEL);
        }
        Files.move(tmp, jarFile, StandardCopyOption.REPLACE_EXISTING);
    }

    // --- finding Minecraft ------------------------------------------------------------------

    /** Prism Launcher's data folder, if it has downloaded any Minecraft. */
    static Path prismRoot() {
        List<Path> candidates = new ArrayList<>();
        if (env("PRISM_DATA") != null) {
            candidates.add(Paths.get(env("PRISM_DATA")));
        }
        String user = System.getProperty("user.home");
        if (WINDOWS) {
            if (env("APPDATA") != null) {
                candidates.add(Paths.get(env("APPDATA"), "PrismLauncher"));
            }
        } else if (MAC) {
            candidates.add(Paths.get(user, "Library", "Application Support", "PrismLauncher"));
        } else {
            candidates.add(Paths.get(user, ".var/app/org.prismlauncher.PrismLauncher/data/PrismLauncher"));
            String xdg = env("XDG_DATA_HOME");
            candidates.add(xdg != null ? Paths.get(xdg, "PrismLauncher") : Paths.get(user, ".local/share/PrismLauncher"));
        }
        for (Path c : candidates) {
            if (Files.isDirectory(c.resolve("libraries/com/mojang/minecraft"))) {
                return c;
            }
        }
        return null;
    }

    static Path newestPrismClient(Path prism) throws IOException {
        Path best = null;
        String bestVersion = null;
        for (Path d : children(prism.resolve("libraries/com/mojang/minecraft"))) {
            String v = d.getFileName().toString();
            Path client = d.resolve("minecraft-" + v + "-client.jar");
            if (v.startsWith("26.") && Files.isRegularFile(client) && (bestVersion == null || compareVersions(v, bestVersion) > 0)) {
                best = client;
                bestVersion = v;
            }
        }
        return best;
    }

    /**
     * The Minecraft version the toolchain's sources are written against. A newer cached version
     * (the dictionaries step fetches every 26.x) doesn't move the build until the sources are ported.
     * MIRACLE_MC overrides it.
     */
    static final String GAME = "26.3";

    static Path gameVersionDir(Path versions) throws IOException {
        String want = env("MIRACLE_MC") != null ? env("MIRACLE_MC") : GAME;
        Path pinned = versions.resolve(want);
        if (Files.isRegularFile(pinned.resolve("client.jar"))) {
            return pinned;
        }
        return newestVersionDir(versions);
    }

    static Path newestVersionDir(Path versions) throws IOException {
        Path best = null;
        for (Path d : children(versions)) {
            String v = d.getFileName().toString();
            if (v.startsWith("26.") && (best == null || compareVersions(v, best.getFileName().toString()) > 0)) {
                best = d;
            }
        }
        return best;
    }

    /**
     * The compile class path of one Minecraft version, as Prism has it on disk: its own metadata
     * (meta/net.minecraft/<version>.json, plus the LWJGL component it requires), each declared
     * library mapped to its file under libraries/. Null without the metadata.
     */
    @SuppressWarnings("unchecked")
    static List<Path> prismClasspath(Path prism, String version) throws IOException {
        Path metaFile = prism.resolve("meta/net.minecraft").resolve(version + ".json");
        if (!Files.isRegularFile(metaFile)) {
            return null;
        }
        Map<String, Object> meta = (Map<String, Object>) Json.parse(Files.readString(metaFile));
        List<String> names = new ArrayList<>(libraryNames(meta));
        for (Object r : list(meta.get("requires"))) {
            Map<String, Object> req = (Map<String, Object>) r;
            Object uid = req.get("uid");
            Object ver = req.get("suggests") != null ? req.get("suggests") : req.get("equals");
            if (uid != null && ver != null) {
                Path dep = prism.resolve("meta").resolve(uid.toString()).resolve(ver + ".json");
                if (Files.isRegularFile(dep)) {
                    names.addAll(libraryNames((Map<String, Object>) Json.parse(Files.readString(dep))));
                }
            }
        }
        Set<Path> jars = new LinkedHashSet<>();
        for (String n : names) {
            Path rel = mavenPath(n);
            if (rel == null) {
                continue;
            }
            Path p = prism.resolve("libraries").resolve(rel);
            if (Files.isRegularFile(p) && !p.getFileName().toString().contains("natives")) {
                jars.add(p);
            }
        }
        return new ArrayList<>(jars);
    }

    @SuppressWarnings("unchecked")
    static List<String> libraryNames(Map<String, Object> meta) {
        List<String> out = new ArrayList<>();
        for (Object l : list(meta.get("libraries"))) {
            Object n = ((Map<String, Object>) l).get("name");
            if (n != null) {
                out.add(n.toString());
            }
        }
        return out;
    }

    /** group:artifact:version[:classifier][@ext] -> group/path/artifact/version/artifact-version[-classifier].ext */
    static Path mavenPath(String name) {
        String ext = "jar";
        int at = name.indexOf('@');
        if (at >= 0) {
            ext = name.substring(at + 1);
            name = name.substring(0, at);
        }
        String[] parts = name.split(":");
        if (parts.length < 3) {
            return null;
        }
        String file = parts[1] + "-" + parts[2] + (parts.length > 3 ? "-" + parts[3] : "") + "." + ext;
        return Paths.get(parts[0].replace('.', '/'), parts[1], parts[2], file);
    }

    /** The version id in a client jar's version.json. */
    static String versionId(Path clientJar) throws IOException {
        try (ZipFile z = new ZipFile(clientJar.toFile())) {
            ZipEntry e = z.getEntry("version.json");
            if (e == null) {
                throw new Failure(clientJar + " has no version.json: is it a Minecraft client jar?");
            }
            try (InputStream in = z.getInputStream(e)) {
                Object id = ((Map<?, ?>) Json.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8))).get("id");
                return String.valueOf(id);
            }
        }
    }

    /**
     * Whether a cached version is one of the targets: named exactly, or matched by a * pattern
     * (26.*). Other patterns (&gt;=1.21, latest) are the toolchain's to expand; for those, every
     * cached version counts, as before.
     */
    static boolean isTarget(String version, List<String> targets) {
        for (String t : targets) {
            if (t.equals(version)) {
                return true;
            }
            if (t.contains("*") && version.matches(Pattern.quote(t).replace("*", "\\E.*\\Q"))) {
                return true;
            }
            if (!t.contains("*") && !t.matches("[0-9][0-9.]*")) {
                return true;
            }
        }
        return false;
    }

    /** 26.1.2 &gt; 26.1 &gt; 1.21.11: numbers compared as numbers. */
    static int compareVersions(String a, String b) {
        String[] x = a.split("[^0-9]+");
        String[] y = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            long p = i < x.length && !x[i].isEmpty() ? Long.parseLong(x[i]) : -1;
            long q = i < y.length && !y[i].isEmpty() ? Long.parseLong(y[i]) : -1;
            if (p != q) {
                return Long.compare(p, q);
            }
        }
        return a.compareTo(b);
    }

    // --- processes --------------------------------------------------------------------------

    static String javaExe() {
        return Paths.get(System.getProperty("java.home"), "bin", WINDOWS ? "java.exe" : "java").toString();
    }

    static void run(List<String> cmd) throws IOException, InterruptedException {
        int code = new ProcessBuilder(cmd).inheritIO().start().waitFor();
        if (code != 0) {
            throw new Failure(Paths.get(cmd.get(cmd.size() > 2 ? 2 : 0)).getFileName() + " failed (exit code " + code + ").");
        }
    }

    static List<String> capture(List<String> cmd, Map<String, String> env) throws IOException, InterruptedException {
        List<String> out = new ArrayList<>();
        capture(cmd, env, out);
        return out;
    }

    /** Runs a command, collecting its output lines (stdout and stderr); returns the exit code. */
    static int capture(List<String> cmd, Map<String, String> env, List<String> out) throws IOException, InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
        if (env != null) {
            pb.environment().putAll(env);
        }
        Process p = pb.start();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream in = p.getInputStream()) {
            in.transferTo(bytes);
        }
        int code = p.waitFor();
        for (String line : bytes.toString(StandardCharsets.UTF_8).split("\\R")) {
            if (!line.isBlank()) {
                out.add(line);
            }
        }
        return code;
    }

    // --- files ------------------------------------------------------------------------------

    static List<String> sources(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(p -> p.toString().endsWith(".java")).map(Path::toString).sorted().collect(Collectors.toList());
        }
    }

    /** Subfolders, sorted; none if the folder doesn't exist. */
    static List<Path> children(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<Path> out = new ArrayList<>();
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir)) {
            for (Path p : ds) {
                if (Files.isDirectory(p)) {
                    out.add(p);
                }
            }
        }
        Collections.sort(out);
        return out;
    }

    static void copyTree(Path from, Path to) throws IOException {
        if (!Files.isDirectory(from)) {
            return;
        }
        try (Stream<Path> s = Files.walk(from)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                Path target = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) {
                    mkdirs(target);
                } else {
                    mkdirs(target.getParent());
                    Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    /**
     * Removes a folder the way Windows puts up with: renamed aside first (instant, even while
     * OneDrive or an antivirus still holds files in it), then deleted patiently; what can't be
     * deleted yet is left as build.old-* and swept up next time.
     */
    static void deleteTree(Path dir) throws IOException {
        Path parent = dir.toAbsolutePath().getParent();
        try (DirectoryStream<Path> old = Files.newDirectoryStream(parent, dir.getFileName() + ".old-*")) {
            for (Path p : old) {
                deletePatiently(p, false);
            }
        }
        if (!Files.exists(dir)) {
            return;
        }
        Path aside = dir.resolveSibling(dir.getFileName() + ".old-" + Long.toHexString(System.nanoTime()));
        try {
            Files.move(dir, aside);
        } catch (IOException e) {
            deletePatiently(dir, true);
            return;
        }
        deletePatiently(aside, false);
    }

    static void deletePatiently(Path root, boolean mustSucceed) throws IOException {
        List<Path> all;
        try (Stream<Path> s = Files.walk(root)) {
            all = s.sorted(Collections.reverseOrder()).collect(Collectors.toList());
        }
        for (Path p : all) {
            for (int attempt = 1; ; attempt++) {
                try {
                    Files.deleteIfExists(p);
                    break;
                } catch (IOException e) {
                    if (attempt >= 12) {
                        if (mustSucceed) {
                            throw new Failure("Couldn't delete " + p + " (" + e.getClass().getSimpleName() + "): something"
                                    + " still has it open. OneDrive, an antivirus, an Explorer window or a running game?");
                        }
                        return;
                    }
                    try {
                        Thread.sleep(25L * attempt);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new IOException("interrupted", ie);
                    }
                }
            }
        }
    }

    static void mkdirs(Path dir) throws IOException {
        Files.createDirectories(dir);
    }

    static boolean newer(Path a, Path b) throws IOException {
        return Files.getLastModifiedTime(a).compareTo(Files.getLastModifiedTime(b)) > 0;
    }

    static String cp(Path... paths) {
        return Arrays.stream(paths).map(Path::toString).collect(Collectors.joining(SEP));
    }

    static String join(List<Path> paths) {
        return paths.stream().map(Path::toString).collect(Collectors.joining(SEP));
    }

    static List<?> list(Object o) {
        return o instanceof List ? (List<?>) o : List.of();
    }

    static String env(String name) {
        String v = System.getenv(name);
        return v == null || v.isEmpty() ? null : v;
    }

    static void say(String s) {
        System.out.println(s);
    }

    /** Just enough JSON for Prism's metadata and version.json. */
    static final class Json {
        private final String s;
        private int i;

        private Json(String s) {
            this.s = s;
        }

        static Object parse(String text) {
            Json j = new Json(text);
            j.ws();
            return j.value();
        }

        private void ws() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
                i++;
            }
        }

        private Object value() {
            char c = s.charAt(i);
            if (c == '{') {
                Map<String, Object> m = new LinkedHashMap<>();
                i++;
                ws();
                if (s.charAt(i) == '}') {
                    i++;
                    return m;
                }
                while (true) {
                    ws();
                    String k = string();
                    ws();
                    expect(':');
                    ws();
                    m.put(k, value());
                    ws();
                    if (s.charAt(i++) == '}') {
                        return m;
                    }
                }
            }
            if (c == '[') {
                List<Object> a = new ArrayList<>();
                i++;
                ws();
                if (s.charAt(i) == ']') {
                    i++;
                    return a;
                }
                while (true) {
                    ws();
                    a.add(value());
                    ws();
                    if (s.charAt(i++) == ']') {
                        return a;
                    }
                }
            }
            if (c == '"') {
                return string();
            }
            int start = i;
            while (i < s.length() && ",}] \t\r\n".indexOf(s.charAt(i)) < 0) {
                i++;
            }
            String word = s.substring(start, i);
            return word.equals("null") ? null : word.equals("true") ? Boolean.TRUE : word.equals("false") ? Boolean.FALSE : word;
        }

        private void expect(char c) {
            if (s.charAt(i++) != c) {
                throw new IllegalArgumentException("JSON: expected " + c + " at " + (i - 1));
            }
        }

        private String string() {
            expect('"');
            StringBuilder sb = new StringBuilder();
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') {
                    return sb.toString();
                }
                if (c != '\\') {
                    sb.append(c);
                    continue;
                }
                char e = s.charAt(i++);
                if (e == 'u') {
                    sb.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                    i += 4;
                } else {
                    sb.append(e == 'n' ? '\n' : e == 't' ? '\t' : e == 'r' ? '\r' : e == 'b' ? '\b' : e == 'f' ? '\f' : e);
                }
            }
        }
    }
}
