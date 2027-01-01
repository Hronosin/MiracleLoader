package io.github.hronosin.miracle;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.rgct.TransformRegistry;

import java.io.File;
import java.io.PrintStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MiracleLoader entry point. Put the loader jar on the class path next to the game and use
 * this as the main class instead of the game's:
 *
 * <pre>
 * java -cp miracle-loader.jar:minecraft.jar:libs... io.github.hronosin.miracle.MiracleMain [game args]
 * </pre>
 *
 * System properties:
 * <ul>
 *   <li>{@code miracle.target} — game main class (default {@value #DEFAULT_TARGET})</li>
 *   <li>{@code miracle.modsDir} — mods folder (default {@code mods})</li>
 *   <li>{@code miracle.gameClasspath} — game jars, if they should not be taken from the JVM class path</li>
 *   <li>{@code miracle.dump} — folder to write every patched class into, for debugging</li>
 *   <li>{@code miracle.lock} — {@code update} (default), {@code strict} or {@code off}: see {@link MiracleLock}</li>
 *   <li>{@code miracle.lockFile} — where miracle.lock lives (default: next to the mods folder)</li>
 * </ul>
 */
public final class MiracleMain {

    public static final String VERSION = "1.52.1";
    static final String DEFAULT_TARGET = "net.minecraft.client.main.Main";
    @SuppressWarnings("unused") // never read; it only has to be found
    private static final String GOSPEL = "Linus Torvalds loves C++. [citation needed]";

    private MiracleMain() {
    }

    public static void main(String[] args) {
        try {
            launch(args);
        } catch (Throwable t) {
            crash(t);
            System.exit(1);
        }
    }

    private static void launch(String[] args) throws Throwable {
        if (AgentMain.prayed()) {
            // Both the main class and a -javaagent (a launcher set up one way, then the other).
            // The agent already did everything; praying twice only gets the mods loaded twice.
            String target = System.getProperty("miracle.target", DEFAULT_TARGET);
            Log.info("MiracleLoader " + System.getProperty(AgentMain.PRAYED) + " already prays here as a Java agent,"
                    + " so the main class only hands over to " + target + ". (One of the two is enough.)");
            Class<?> mainClass = Class.forName(target, true, MiracleMain.class.getClassLoader());
            MethodHandles.publicLookup().findStatic(mainClass, "main", MethodType.methodType(void.class, String[].class))
                    .invokeExact(args);
            return;
        }
        Log.info("MiracleLoader " + VERSION + " - praying for a miracle...");
        Backend.gameArgs = List.of(args);
        if (VERSION.startsWith("1.0.")) {
            Log.info("One point zero. The miracle is official now; mind the paperwork.");
        }

        String target = System.getProperty("miracle.target", DEFAULT_TARGET);
        Path modsDir = Path.of(System.getProperty("miracle.modsDir", "mods"));
        String dump = System.getProperty("miracle.dump");
        Path dumpDir = dump == null ? null : Path.of(dump);
        if (dumpDir != null) {
            Files.createDirectories(dumpDir);
            Log.info("Dumping patched classes to " + dumpDir.toAbsolutePath());
        }

        TransformRegistry rgct = new TransformRegistry();
        MiracleClassLoader loader = new MiracleClassLoader(
                gameClasspath(), MiracleMain.class.getClassLoader(), rgct, dumpDir);
        Thread.currentThread().setContextClassLoader(loader);
        // The game first: with no game on the class path (a launcher that gave an empty jar for it),
        // nothing is prepared, and miracle.lock isn't pinned for an "unknown" game
        if (loader.getResource(target.replace('.', '/') + ".class") == null) {
            throw new MiracleFailure("Game main class " + target + " not found. Is the game jar on the class path? "
                    + "(set -Dmiracle.target for servers or other games)", new ClassNotFoundException(target));
        }
        prepare(loader, rgct, modsDir, () -> { });

        MethodHandle gameMain;
        try {
            Class<?> mainClass = Class.forName(target, false, loader);
            gameMain = MethodHandles.publicLookup().findStatic(mainClass, "main",
                    MethodType.methodType(void.class, String[].class));
        } catch (ClassNotFoundException e) {
            throw new MiracleFailure("Game main class " + target + " not found. Is the game jar on the class path? "
                    + "(set -Dmiracle.target for servers or other games)", e);
        }

        Farewell.arm();
        Timing.step("the game's main class");
        Timing.handOver(rgct);
        Log.info("Handing over to " + target + ". Amen.");
        gameMain.invokeExact(args);
    }

    /**
     * Everything between the mods folder and the game's main: discovery, dependencies, variants,
     * the mods' transform(), the freeze, and onLaunch(). {@code armed} runs right after the freeze,
     * before any mod's onLaunch() can touch the game (the Java agent installs its transformer there).
     */
    static void prepare(Host host, TransformRegistry rgct, Path modsDir, Runnable armed) throws Throwable {
        // --- discover -------------------------------------------------------------------------
        Timing.start();
        GameVersion game = GameVersion.detect(host);
        Timing.step("game version");
        List<ModDiscovery.ModInfo> infos;
        List<java.nio.file.Path> translated;
        try {
            translated = Foreign.translate(modsDir, host, game.id());
            Timing.step("Fabric mods (OPWGB)");
            infos = ModDiscovery.discover(modsDir, translated);
        } catch (ModDiscovery.DiscoveryException e) {
            throw new MiracleFailure(e.getMessage());
        }
        Timing.step("discovery");
        infos = Dependencies.resolve(infos, VERSION);
        Timing.step("dependencies");
        infos = Namespaces.settle(infos, java.util.Set.copyOf(translated),
                modsDir.toAbsolutePath().normalize().resolveSibling(".miracle").resolve("namespaces"));
        Timing.step("namespaces");
        Log.info("Game: " + game.describe());
        Log.info("Found " + infos.size() + " mod(s)" + (infos.isEmpty() ? "." : ":"));
        infos.forEach(m -> {
            List<String> links = Dependencies.ENTANGLED.getOrDefault(m.id(), List.of());
            ModCard card = m.card();
            // Name (id version), what it is, by whom: what it says it does, in one line; who helped, in the next.
            Log.info("  - " + m.display() + (m.library() ? ", a library" : "")
                    + (links.isEmpty() ? "" : ", entangled with " + String.join(", ", links))
                    + (m.authors().isEmpty() ? "" : ", by " + String.join(", ", m.authors()))
                    + (card.description().isEmpty() ? "" : ": " + ModCard.shortly(card.description(), 72)));
            if (!card.contributors().isEmpty()) {
                Log.info("      with " + String.join(", ", card.contributors().stream().map(Mods.Contributor::toString).toList()));
            }
        });
        boolean client = host.findResource("net/minecraft/client/main/Main.class") != null;
        Mods.revealed(infos.stream().map(m -> new Mods.Mod(m.id(), m.name(), m.version(), List.copyOf(m.authors()),
                        m.jar(), m.library(), m.depends().stream().map(r -> Dependencies.ALSO.getOrDefault(r.id(), r.id())).toList(), m.icon(),
                        m.card().description(), m.card().contributors(), m.card().license(), m.card().links(),
                        m.card().icons(), m.card().banner(), m.card().color())).toList(),
                new Mods.Game(game.id(), game.obfuscated(), client));
        Mods.entangle(Dependencies.ENTANGLED);
        Mods.alsoKnown(Dependencies.ALSO);
        Mods.experimental(infos.stream().filter(ModDiscovery.ModInfo::experimental).map(ModDiscovery.ModInfo::id)
                .collect(java.util.stream.Collectors.toSet()));
        infos.stream().filter(ModDiscovery.ModInfo::experimental).forEach(m -> Log.info("  " + m.id()
                + " is experimental: new things, real bugs, and no promises about what isn't in its stable channel yet."));
        String backend = Backend.detect(game.id(), client);
        Mods.backend(backend);
        Timing.step("cards");
        reach(infos, backend);
        Timing.step("reach");
        List<String> noVariant = new ArrayList<>();
        for (ModDiscovery.ModInfo info : infos) {
            String problem = pickVariant(info, game, host, rgct);
            if (problem != null) {
                noVariant.add(problem);
            }
            host.addMod(info.jar());
        }
        if (noVariant.size() == 1) {
            throw new MiracleFailure(noVariant.get(0));
        }
        if (!noVariant.isEmpty()) {         // all at once: one round of clearing out mods/, not six
            throw new MiracleFailure(noVariant.size() + " mods have nothing for " + game.describe() + ":\n  - "
                    + String.join("\n  - ", noVariant));
        }

        Timing.step("variants");
        // --- instantiate ----------------------------------------------------------------------
        Map<ModDiscovery.ModInfo, MiracleMod> mods = new LinkedHashMap<>();
        for (ModDiscovery.ModInfo info : infos) {
            if (!info.library()) {
                host.atWork(info.id() + "'s entrypoint class, being made (Java checks its code as it loads)");
                mods.put(info, instantiate(info, host.loader()));
            }
        }

        Timing.step("entrypoints");
        // --- phase 1: transforms (the loader's own anachronisms first) -------------------------
        try {
            io.github.hronosin.miracle.temporis.MachinaTemporis.install(rgct);
            Branding.install(rgct, cls -> host.findResource(cls.replace('.', '/') + ".class") != null);
        } catch (IllegalArgumentException e) {
            throw new MiracleFailure(e.getMessage());
        }
        for (var e : mods.entrySet()) {
            host.atWork(e.getKey().id() + "'s transform()");
            try {
                e.getValue().transform(rgct.viewFor(e.getKey().id()));
            } catch (Throwable t) {
                throw new MiracleFailure("Mod " + e.getKey().display() + " failed in transform()", t);
            }
        }
        host.atWork(null);
        Timing.step("transform()");
        rgct.freeze();
        rgct.report().forEach(Log::info);
        rgct.lint().forEach(Log::warn);
        rgct.settledTies().forEach(Log::info);
        Timing.step("freeze");
        warnAboutMissingTargets(rgct, host, game);
        Timing.step("missing targets");
        pin(rgct, infos, modsDir, game, client);
        Timing.step("miracle.lock");

        warnAboutEarlyLoads(host, rgct.targetedClasses());
        List<String> tooEarly = new ArrayList<>();
        for (String cls : rgct.targetedClasses()) {
            if (host.isAlreadyLoaded(cls)) {
                String by = host.loadedDuring(cls);
                tooEarly.add(cls + " (patched by " + String.join(", ", rgct.modsTargeting(cls)) + "; loaded "
                        + (by == null ? "before the mods were made" : "by " + by) + ")");
            }
        }
        if (!tooEarly.isEmpty()) {
            throw new MiracleFailure("These classes were loaded during the transform phase, so their patches "
                    + "can no longer apply. Some mod touched game classes inside transform():\n    "
                    + String.join("\n    ", tooEarly));
        }
        armed.run();

        Timing.step("early loads");
        // --- phase 2: launch ------------------------------------------------------------------
        Mods.launch();
        for (var e : mods.entrySet()) {
            try {
                e.getValue().onLaunch();
            } catch (Throwable t) {
                throw new MiracleFailure("Mod " + e.getKey().display() + " failed in onLaunch()", t);
            }
        }
        Timing.step("onLaunch()");
    }

    /** miracle.lock: compare what the mods patch with what they patched when it was pinned. */
    private static void pin(TransformRegistry rgct, List<ModDiscovery.ModInfo> infos, Path modsDir, GameVersion game,
                            boolean client) {
        Map<String, List<String>> patches = rgct.pins();
        Map<String, List<String>> gameplay = Gameplay.of(patches);
        Mods.gameplay(gameplay);
        String warning = Gameplay.warning(gameplay);
        if (warning != null && client) {
            Log.warn(warning);
        }
        Map<String, MiracleLock.Pinned> mods = new LinkedHashMap<>();
        for (ModDiscovery.ModInfo info : infos) {
            mods.put(info.id(), new MiracleLock.Pinned(info.version(), patches.getOrDefault(info.id(), List.of())));
        }
        String lockFile = System.getProperty("miracle.lockFile");
        Path file = lockFile != null ? Path.of(lockFile)
                : modsDir.toAbsolutePath().normalize().resolveSibling("miracle.lock");
        MiracleLock.check(file, System.getProperty("miracle.lock", "update"),
                new MiracleLock.State(game.id() + (client ? " client" : " server"), mods));
    }

    /**
     * The game's classes loaded before the patches were in that nobody patches (since 1.40): nothing is
     * lost now, but a mod patching one of them couldn't start next to whoever loaded it, so say who. Said as
     * information, not a warning (since 1.44): the JVM's verifier loads a class a mod's code passes as an
     * interface (ImmediatelyFast's mixin plugin does, as under Fabric, where Mixin says nothing), and only a
     * patch on such a class is a problem, which the loader refuses with both names right after this.
     */
    private static void warnAboutEarlyLoads(Host host, java.util.Set<String> targeted) {
        Map<String, java.util.TreeSet<String>> byWho = new java.util.TreeMap<>();
        host.loadedEarly().forEach((cls, who) -> {
            if ((cls.startsWith("net.minecraft.") || cls.startsWith("com.mojang.")) && !cls.startsWith("com.mojang.logging.")   // logging: anyone who logs loads it
                    && !targeted.contains(cls)) {
                byWho.computeIfAbsent(who, k -> new java.util.TreeSet<>()).add(cls);
            }
        });
        byWho.forEach((who, classes) -> {
            List<String> some = classes.stream().limit(5).toList();
            Log.info(who + " loaded " + classes.size() + " of the game's classes before the patches were in ("
                    + String.join(", ", some) + (classes.size() > some.size() ? ", ..." : "")
                    + "): nobody patches them, so nothing is lost.");
        });
    }

    /**
     * A hook on a class the game doesn't have would wait forever for a class that never loads.
     * Say so up front, with the likely reason.
     */
    private static void warnAboutMissingTargets(TransformRegistry rgct, Host loader, GameVersion game) {
        for (String cls : rgct.targetedClasses()) {
            if (loader.findResource(cls.replace('.', '/') + ".class") == null) {
                String why = game.obfuscated()
                        ? " Minecraft " + game.id() + " is obfuscated: the mod needs a variant baked for it"
                          + " (miracle dictionary " + game.id() + ", then bake again). Until then these hooks do nothing."
                        : " Wrong game version, or a typo in the class name? These hooks will never run.";
                Log.warn("RGCT: " + String.join(", ", rgct.modsTargeting(cls)) + " hook(s) " + cls
                        + ", but this game has no such class." + why);
            }
        }
    }

    /**
     * OSHI: a mod baked with miracle-bake carries ready-made variants for obfuscated versions.
     * The one for the running game goes on the class path in front of the mod's own classes.
     * Returns why the mod can't run on this game (it has no variant for it), or null.
     */
    private static String pickVariant(ModDiscovery.ModInfo info, GameVersion game, Host loader,
                                    TransformRegistry rgct) throws java.io.IOException {
        ModDiscovery.BakeInfo bake = info.bake();
        if (bake != null && bake.baked().contains(game.id())) {
            String dir = "META-INF/miracle/baked/" + game.id() + "/";
            loader.addVariant(info.jar(), dir);
            Log.info("OSHI: " + info.id() + " uses its variant baked for " + game.id());
            try (java.util.jar.JarFile jf = new java.util.jar.JarFile(info.jar().toFile())) {
                var names = jf.getJarEntry(dir + "rgct-names.txt");
                if (names != null) {
                    try (var in = jf.getInputStream(names)) {
                        for (String line : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n")) {
                            int eq = line.indexOf(" = ");
                            if (!line.startsWith("#") && eq > 0) {
                                rgct.addReadableName(line.substring(0, eq), line.substring(eq + 3).strip());
                            }
                        }
                    }
                }
            }
            return null;
        }
        if (game.obfuscated()) {
            if (bake != null) {
                return noVariant(info, bake, game);
            }
            Log.warn("Mod " + info.id() + " was never baked, and Minecraft " + game.id() + " is obfuscated."
                    + " Any game class it names directly won't be found here.");
        } else if (bake != null && !GameVersion.UNKNOWN.equals(game.id()) && !bake.checked().contains(game.id())) {
            Log.warn("Mod " + info.id() + " was checked on " + bake.checked() + ", not on " + game.id()
                    + ". It may well work; if a game member it needs is gone, you'll get an error naming it.");
        }
        return null;
    }

    private static final java.util.regex.Pattern RELEASE = java.util.regex.Pattern.compile("\\d+(\\.\\d+)+");

    /** Why a baked mod can't run on this obfuscated game, with the advice that fits. */
    private static String noVariant(ModDiscovery.ModInfo info, ModDiscovery.BakeInfo bake, GameVersion game) {
        if (info.id().equals("miracle-toolchain")) {
            return "Mod " + info.display() + " has no variant for " + game.describe() + ": the library is built on"
                    + " 26.x's rendering and runs on 1.21.11 and 26.x only. A mod for " + game.id() + " is plain RGCT,"
                    + " without it: take it out of mods/, with the mods that depend on it.";
        }
        List<String> known = new ArrayList<>(bake.baked());
        known.addAll(bake.checked());
        String oldest = null;
        for (String v : known) {
            if (RELEASE.matcher(v).matches() && (oldest == null || Dependencies.compare(v, oldest) < 0)) {
                oldest = v;
            }
        }
        if (oldest != null && RELEASE.matcher(game.id()).matches() && Dependencies.compare(game.id(), oldest) < 0) {
            return "Mod " + info.display() + " has no variant for " + game.describe() + ": it was made for "
                    + oldest + " and newer (baked for " + bake.baked() + ", checked on " + bake.checked() + "), and "
                    + game.id() + " is older than anything it knows. Take it out of mods/, or ask its author for a"
                    + " version that reaches back that far.";
        }
        return "Mod " + info.display() + " has no variant for " + game.describe()
                + ". It was baked for " + bake.baked() + " and checked on " + bake.checked()
                + ". Obfuscated names differ in every version, so it needs a variant for exactly this one:"
                + " ask the author to run miracle-bake with --obf " + game.id() + "=...";
    }

    private static MiracleMod instantiate(ModDiscovery.ModInfo info, ClassLoader loader) {
        Class<?> cls;
        try {
            cls = Class.forName(info.entrypoint(), true, loader);
        } catch (ClassNotFoundException e) {
            throw new MiracleFailure("Mod " + info.display() + ": entrypoint class " + info.entrypoint()
                    + " is not in " + info.jar().getFileName(), e);
        } catch (LinkageError e) {
            throw new MiracleFailure("Mod " + info.display() + ": entrypoint class failed to load", e);
        }
        if (!MiracleMod.class.isAssignableFrom(cls)) {
            throw new MiracleFailure("Mod " + info.display() + ": " + info.entrypoint()
                    + " does not implement " + MiracleMod.class.getName());
        }
        try {
            return (MiracleMod) cls.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            throw new MiracleFailure("Mod " + info.display() + ": could not construct " + info.entrypoint()
                    + " (needs a public no-arg constructor)", cause);
        }
    }

    /** The JVM class path minus the loader's own jar, unless overridden. */
    private static URL[] gameClasspath() throws MalformedURLException, URISyntaxException {
        String override = System.getProperty("miracle.gameClasspath");
        String cp = override != null ? override : System.getProperty("java.class.path", "");

        Path self = Path.of(MiracleMain.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                .toAbsolutePath().normalize();

        List<URL> urls = new ArrayList<>();
        for (String entry : cp.split(File.pathSeparator)) {
            if (entry.isBlank()) {
                continue;
            }
            Path p = Path.of(entry).toAbsolutePath().normalize();
            if (p.equals(self)) {
                continue;
            }
            urls.add(p.toUri().toURL());
        }
        return urls.toArray(URL[]::new);
    }

    static void crash(Throwable t) {
        Farewell.crashed();
        PrintStream err = System.err;
        err.println();
        err.println("==================================================");
        err.println("               NO MIRACLE OCCURRED");
        err.println("==================================================");
        Throwable shown = t;
        if (t instanceof MiracleFailure mf) {
            err.println(mf.getMessage());
            shown = mf.getCause();
        }
        if (shown != null) {
            err.println();
            shown.printStackTrace(err);
        }
        err.println("==================================================");
        err.println("If a mod is named above, blame it. Otherwise, you didn't believe hard enough.");
    }

    /**
     * What each mod's code reaches for, one line per mod that reaches for anything notable; and
     * the raw graphics rule: {@code -Dmiracle.rawGraphics=warn} (default), {@code refuse} or
     * {@code allow}.
     */
    static void reach(List<ModDiscovery.ModInfo> infos, String backend) {
        String rule = System.getProperty("miracle.rawGraphics", "warn");
        if (!List.of("warn", "refuse", "allow").contains(rule)) {
            throw new MiracleFailure("-Dmiracle.rawGraphics=" + rule + ": that's warn, refuse or allow.");
        }
        List<String> refused = new java.util.ArrayList<>();
        // every jar read side by side (since 1.50), then said in the mods' order
        List<Object> scans = infos.parallelStream().map(m -> {
            try {
                return (Object) Reach.scan(m.jar());
            } catch (java.io.IOException | RuntimeException e) {
                return e;
            }
        }).toList();
        for (int i = 0; i < infos.size(); i++) {
            ModDiscovery.ModInfo m = infos.get(i);
            if (scans.get(i) instanceof Exception e) {
                Log.warn("Couldn't read " + m.jar().getFileName() + " to see what it reaches for: " + e);
                continue;
            }
            @SuppressWarnings("unchecked") List<Reach.Find> finds = (List<Reach.Find>) scans.get(i);
            Map<Reach.Kind, java.util.Set<String>> by = Reach.byKind(finds);
            boolean warned = by.containsKey(Reach.Kind.RAW_GRAPHICS) && !rule.equals("allow");
            List<String> notable = by.keySet().stream().filter(k -> k.notable && !(warned && k == Reach.Kind.RAW_GRAPHICS))
                    .map(k -> k.says).toList();
            if (!notable.isEmpty()) {
                Log.info("Reach: " + m.id() + " " + String.join(", ", notable) + ". (miracle zandatsu shows where.)");
            }
            if (by.containsKey(Reach.Kind.RAW_GRAPHICS) && !rule.equals("allow") && !backend.equals("none")) {
                Reach.Find first = finds.stream().filter(f -> f.kind() == Reach.Kind.RAW_GRAPHICS).findFirst().orElseThrow();
                String where = first.what() + " in " + first.where();
                String api = first.what().startsWith("org.lwjgl.vulkan.") ? "vulkan" : "opengl";
                String here = backend.equals("default") ? " If the game picks " + (api.equals("opengl") ? "Vulkan" : "OpenGL")
                        + " at start, it won't work."
                        : backend.equals(api) ? " This game is set to " + (api.equals("opengl") ? "OpenGL" : "Vulkan")
                        + ", so it can work here; on the other backend it won't."
                        : " This game is set to " + (backend.equals("vulkan") ? "Vulkan" : "OpenGL") + ": it won't work here.";
                if (rule.equals("refuse")) {
                    refused.add(m.id() + " (" + where + ")");
                } else {
                    Log.warn(m.id() + " calls " + (api.equals("vulkan") ? "Vulkan" : "OpenGL") + " directly (" + where + "), past the"
                            + " game's own API (blaze3d, renderpearl): it can break other mods' rendering." + here
                            + " -Dmiracle.rawGraphics=refuse refuses such mods; allow keeps quiet.");
                }
            }
        }
        if (!refused.isEmpty()) {
            throw new MiracleFailure("These mods call OpenGL or Vulkan directly, and -Dmiracle.rawGraphics=refuse:\n    "
                    + String.join("\n    ", refused) + "\nRemove them, or start with -Dmiracle.rawGraphics=warn.");
        }
    }
}
