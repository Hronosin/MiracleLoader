package io.github.hronosin.miracle.opwgb.run;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.opwgb.translate.Install;
import io.github.hronosin.miracle.opwgb.translate.Install.Sugar;
import io.github.hronosin.miracle.rgct.ContextHook;
import io.github.hronosin.miracle.rgct.Here;
import io.github.hronosin.miracle.rgct.HookContext;
import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.IOException;
import java.io.InputStream;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandleProxies;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.jar.JarFile;

/**
 * The entrypoint of every mod OPWGB translated. Its plan ({@code META-INF/opwgb/plan.txt}, which
 * the translator wrote) says what the mixins became: grafts, and hooks calling the mixins'
 * handlers. In {@code transform()} the mixin configs' plugins choose which apply, as they would
 * under Mixin, and those are registered with RGCT; in {@code onLaunch()} the mod's Fabric
 * entrypoints run.
 */
public final class Translated implements MiracleMod {

    /** The plan's place in a translated jar. */
    public static final String PLAN = "META-INF/opwgb/plan.txt";

    private String id;
    private final List<String[]> entrypoints = new ArrayList<>();

    @Override
    public void transform(Rgct rgct) {
        id = rgct.modId();
        synchronized (ALL) {
            ALL.add(this);
            if (!hooked) {
                hooked = true;
                // what runs, said as it is (since 1.42): the title screen names OPWGB next to MiracleLoader,
                // and a Fabric mod asking the game's brand hears Fabric's, as under Fabric (the rest hear "miracle")
                Mods.alongside("FabricMC via OPWGB");
                List<String> packages = fabricPackages();
                if (!packages.isEmpty()) {
                    rgct.everywhere(packages.toArray(String[]::new))
                            .redirect(Rgct.call("net.minecraft.client.ClientBrandRetriever", "getClientModName", "()Ljava/lang/String;"),
                                    (Redirect.Call0<String>) () -> FABRIC)
                            .redirect(Rgct.call("net.minecraft.server.MinecraftServer", "getServerModName", "()Ljava/lang/String;"),
                                    (Redirect.Call1<Object, String>) server -> FABRIC);
                }
                if (clientDeferred()) {
                    // Fabric runs main and client entrypoints in the game client's constructor, once it
                    // knows its thread (its pack repository made, Minecraft.getInstance() answering) and
                    // before it makes its options (so mods' keys get saved): so do we, for all.
                    rgct.target("net.minecraft.client.Minecraft")
                            .method("<init>", "(Lnet/minecraft/client/main/GameConfig;)V")
                            .afterCall(Rgct.sow("net.minecraft.client.Minecraft", "gameThread", "Ljava/lang/Thread;"),
                                    self -> clientStart());
                }
                if (has(REGISTRIES)) {
                    // Fabric mods register into the game's registries while they start: the bootstrap
                    // makes the registries' contents (the game's own entries there, as a mod starting
                    // under Fabric finds them: JEI syncs every recipe serializer of the game's) and
                    // leaves them open (their freeze after), as Fabric API does, since 1.42. On a
                    // server the mods start right there, between contents and freeze.
                    // an entry's value is there as it's registered, not only at the freeze, so a mod
                    // starting before it reads what's registered (Fabric API's MappedRegistryMixin)
                    rgct.target("net.minecraft.core.MappedRegistry").method("register",
                                    "(Lnet/minecraft/resources/ResourceKey;Ljava/lang/Object;Lnet/minecraft/core/RegistrationInfo;)Lnet/minecraft/core/Holder$Reference;")
                            .interceptReturn(ctx -> Bound.value(ctx.returnValue(), ctx.arg(1)));
                    if (has(BUILDER.replace('.', '/') + ".class")) {
                        rgct.target(registries()).method("bootStrap", "()V")
                                .wrapVoid(Rgct.call(BUILDER, "bootStrap", "()V"),
                                        (io.github.hronosin.miracle.rgct.Redirect.WrapDo1<Object>) (builder, original) -> {
                                            builderStep(builder, "createContents");
                                            Bound.tagsToEmpty(registries());
                                            if (clientDeferred()) {
                                                mainBuilder = builder;
                                            } else {
                                                serverStart();
                                                builderStep(builder, "freeze");
                                                validated(builder);
                                            }
                                        });
                    } else {
                        rgct.target(registries()).method("bootStrap", "()V")
                                .wrapVoid(Rgct.call(registries(), "freeze", "()V"),
                                        (io.github.hronosin.miracle.rgct.Redirect.WrapDo0) original -> {
                                            Bound.tagsToEmpty(registries());
                                            if (clientDeferred()) {
                                                mainFreeze = true;
                                            } else {
                                                serverStart();
                                                original.call();
                                            }
                                        })
                                .wrapVoid(Rgct.call(registries(), "validate", "(Lnet/minecraft/core/Registry;)V"),
                                        (io.github.hronosin.miracle.rgct.Redirect.WrapDo1<Object>) (registry, original) -> {
                                            if (!clientDeferred()) {
                                                original.call(registry);
                                            }
                                        });
                    }
                    rgct.target("net.minecraft.server.Bootstrap").method("bootStrap", "()V")
                            .wrapVoid(Rgct.call(CHECKS.get(0), "validate", "()V"),
                                    (io.github.hronosin.miracle.rgct.Redirect.WrapDo0) original -> {
                                        if (!clientDeferred()) {
                                            original.call();
                                        }
                                    })
                            .wrapVoid(Rgct.call(CHECKS.get(1), "validate", "()V"),
                                    (io.github.hronosin.miracle.rgct.Redirect.WrapDo0) original -> {
                                        if (!clientDeferred()) {
                                            original.call();
                                        }
                                    });
                    if (clientDeferred() && has(CLIENT_REGISTRIES)) {
                        // 26.4 has built-in registries of the client's own (entity renderers, particle
                        // providers, the debug screen's entries...), made and frozen in the client's
                        // bootstrap, before the client: their contents made there, their freeze left
                        // for after the mods start, as Fabric API does
                        rgct.target(clientRegistries()).method("bootStrap", "()V")
                                .wrapVoid(Rgct.call(BUILDER, "bootStrap", "()V"),
                                        (io.github.hronosin.miracle.rgct.Redirect.WrapDo1<Object>) (builder, original) -> {
                                            builderStep(builder, "createContents");
                                            clientBuilder = builder;
                                        });
                    }
                    if (clientDeferred()) {
                        // the client's main checks the bootstrap too, before it makes the client: later as well
                        rgct.target("net.minecraft.client.main.Main").method("main", "([Ljava/lang/String;)V")
                                .wrapVoid(Rgct.call("net.minecraft.server.Bootstrap", "validate", "()V"),
                                        (io.github.hronosin.miracle.rgct.Redirect.WrapDo0) original -> {
                                        });
                    }
                }
            }
        }
        Path jar = Mods.of(id).jar();
        List<String> lines;
        try (JarFile jf = new JarFile(jar.toFile())) {
            var e = jf.getJarEntry(PLAN);
            if (e == null) {
                throw new IllegalStateException("OPWGB: " + jar.getFileName() + " has no " + PLAN
                        + ": it says OPWGB runs it, but OPWGB never translated it");
            }
            try (InputStream in = jf.getInputStream(e)) {
                lines = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().toList();
            }
        } catch (IOException e) {
            throw new IllegalStateException("OPWGB: can't read " + jar.getFileName(), e);
        }
        ClassLoader loader = Translated.class.getClassLoader();
        Install.Installed done = install(rgct, lines, loader, Mods.game().client(), true);
        if (done.clientOnly()) {
            System.out.println("[OPWGB] " + id + ": a client mod, left out on a dedicated server (as under Fabric)");
            return;
        }
        List<String> skipped = done.skipped();
        int opened = done.opened();
        System.out.println("[OPWGB] " + id + ": " + done.applied() + " mixin(s) applied"
                + (skipped.isEmpty() ? "" : ", " + skipped.size() + " left out by the mod's own config (" + String.join(", ", skipped) + ")")
                + (opened == 0 ? "" : ", " + opened + " thing(s) of the game opened for it (its access widener, what its mixins reach)"));
    }

    /** The brand a Fabric mod hears: Fabric's own. */
    static final String FABRIC = "fabric";

    /**
     * The packages of every mod OPWGB translated (a jar with a plan), each once and none inside
     * another: where a Fabric mod's code is, for what only it hears.
     */
    static List<String> fabricPackages() {
        java.util.TreeSet<String> all = new java.util.TreeSet<>();
        for (Mods.Mod m : Mods.all()) {
            if (m.jar() == null) {
                continue;
            }
            try (JarFile jf = new JarFile(m.jar().toFile())) {
                if (jf.getJarEntry(PLAN) == null) {
                    continue;
                }
                jf.stream().map(java.util.jar.JarEntry::getName)
                        .filter(n -> n.endsWith(".class") && !n.startsWith("META-INF/") && n.indexOf('/') > 0)
                        .forEach(n -> all.add(n.substring(0, n.lastIndexOf('/') + 1).replace('/', '.')));
            } catch (IOException e) {
                throw new IllegalStateException("OPWGB: can't read " + m.jar().getFileName(), e);
            }
        }
        List<String> out = new ArrayList<>();
        for (String p : all) {          // sorted: a package's subpackages right after it
            if (out.isEmpty() || !p.startsWith(out.get(out.size() - 1))) {
                out.add(p);
            }
        }
        out.removeIf(p -> p.startsWith("io.github.hronosin.miracle.") || p.startsWith("java.") || p.startsWith("javax.")
                || p.startsWith("jdk.") || p.startsWith("sun.") || p.startsWith("com.sun."));
        return out;
    }

    /**
     * What {@link #transform} registers for a plan's lines, through {@link Install} (which the
     * translator's check of the plan goes through too). {@code live}: the entrypoints are kept and
     * the mixin configs' plugins choose which mixins apply, as under Mixin; else (a check against
     * the game's classes) every mixin of the side applies and nothing else is touched.
     */
    public Install.Installed install(Rgct rgct, List<String> lines, ClassLoader loader, boolean client, boolean live) {
        return Install.run(rgct, lines, new Live(loader, client, live));
    }

    /** {@link #install}, every line tried: those RGCT refuses go to {@code refused}. For a check of a whole mod at once. */
    public Install.Installed install(Rgct rgct, List<String> lines, ClassLoader loader, boolean client, boolean live,
                                     List<Install.Refused> refused) {
        return Install.run(rgct, lines, new Live(loader, client, live), refused);
    }

    /** The handlers' hooks, for {@link Install}: each calls its handler, found when first called. */
    private final class Live implements Install.Side {
        private final ClassLoader loader;
        private final boolean client;
        private final boolean live;
        private final Map<String, IMixinConfigPlugin> plugins = new HashMap<>();
        private IMixinConfigPlugin plugin;

        Live(ClassLoader loader, boolean client, boolean live) {
            this.loader = loader;
            this.client = client;
            this.live = live;
        }

        @Override
        public ClassLoader loader() {
            return loader;
        }

        @Override
        public void entry(String[] f) {
            if (live) {
                entrypoints.add(f);
                Loader.INSTANCE.entry(id, f[1], f[2], adapter(f), loader);           // every key: for getEntrypoints
            }
        }

        @Override
        public void config(String[] f) {
            String pkg = f[2];
            plugin = !live || f[3].equals("-") ? null : plugins.computeIfAbsent(f[3], p -> plugin(p, pkg, loader));
        }

        @Override
        public boolean onThisSide(String side) {
            return side.equals("common") || side.equals("client") == client;
        }

        /**
         * A mixin into another mod's class, that mod not here (since 1.44): as Mixin prepares it
         * ({@code MixinInfo.getTargetClass}, {@code handleTargetError}), unless its config's plugin
         * leaves it out first (Mixin asks the plugin as it reads the targets): a warning; for a
         * required config of a mod of Fabric Loader 0.19.4 on, an error, and the game stops, as
         * under Fabric ("Mixin prepare ... failed").
         */
        @Override
        public void absent(String[] f) {
            if (!live || !onThisSide(f[2]) || !chosen(f[3], f[1])) {
                return;
            }
            String simple = f[1].substring(f[1].lastIndexOf('.') + 1);
            String said = "@Mixin target " + f[3] + " was not found " + f[4] + ":" + simple + " from mod " + id;
            if (f[5].equals("1")) {
                System.err.println("[OPWGB/ERROR] " + said);
                throw new IllegalStateException("Mixin prepare for mod " + id + " failed preparing " + simple + " in " + f[4]
                        + ": InvalidMixinException " + said + " (as under Fabric: the mod's config is required, and it depends on"
                        + " Fabric Loader 0.19.4 or later, where Mixin stops at a target that isn't there)");
            }
            System.out.println("[OPWGB/WARN] " + said);
        }

        @Override
        public boolean chosen(String target, String mixin) {
            return plugin == null || plugin.shouldApplyMixin(target, mixin);
        }

        // --- @Inject: inject  method desc where  owner name desc self  cancellable require  callKind owner name desc nth  locals
        //     where: head, return, call (right before it), aftercall (right after it)

        @Override
        public ContextHook inject(String[] f, String mixin, Sugar[] sugar) {
            String name = f[1];
            boolean atReturn = f[3].equals("return");
            Handler h = new Handler(f[4], f[5], f[6], f[7].equals("1"), loader, mixin + "." + f[5]);
            boolean cancellable = f[8].equals("1");
            boolean cir = f[6].contains("Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;");
            int taken = ciIndex(f[6]);         // what follows the CallbackInfo is the sugar's: locals
            if (taken < 0) {
                throw new IllegalStateException("OPWGB: " + h + ": no CallbackInfo");
            }
            return injectHook(h, name, atReturn, cancellable, cir, taken, sugar);
        }

        // --- @ModifyVariable: variable  method desc where  owner name desc self  var require  callKind owner name desc nth  locals

        @Override
        public ContextHook variable(String[] f, String mixin, Sugar[] sugar) {
            Handler h = new Handler(f[4], f[5], f[6], f[7].equals("1"), loader, mixin + "." + f[5]);
            Sugar var = Sugar.one(f[8], null);
            int taken = h.params() - 1 - sugar.length;
            return variableHook(h, var, taken, sugar);
        }

        // --- wraps: wrap  method desc  kind  callKind owner name desc encore values void arg  owner name desc self  locals

        private Handler handler(String[] f, String mixin) {
            return new Handler(f[12], f[13], f[14], f[15].equals("1"), loader, mixin + "." + f[13]);
        }

        @Override
        public ContextHook returnValue(String[] f, String mixin, Sugar[] sugar) {
            return returnValueHook(handler(f, mixin), sugar);
        }

        @Override
        public Redirect.ModifyHere<?> change(String[] f, String mixin, Sugar[] sugar) {
            Handler h = handler(f, mixin);
            int extra = h.params() - 1 - sugar.length;
            MethodHandle body = MethodHandles.insertArguments(MODIFY, 0, h, extra, sugar);
            return MethodHandleProxies.asInterfaceInstance(Redirect.ModifyHere.class, body);
        }

        @Override
        public MethodHandle wrapper(String[] f, String mixin, Sugar[] sugar, int n, boolean isVoid) {
            String kind = f[3];
            Handler h = handler(f, mixin);
            int arg = Integer.parseInt(f[11]);
            int extra = kind.equals("args") ? h.params() - 1 - sugar.length
                    : kind.equals("instanceof") ? h.params() - 2 - sugar.length
                    : h.params() - n - (kind.equals("operation") ? 1 : 0) - sugar.length;
            // args: how many of the values are the receiver; instanceof: the class tested, and whether the handler gives a Class
            String how = kind.equals("args") ? "args" + arg : kind.equals("instanceof") ? "instanceof" + arg + f[5] : kind;
            return MethodHandles.insertArguments(WRAP, 0, how, h, n, extra, isVoid, sugar).asCollector(Object[].class, n + 1);
        }

        /**
         * {@code @WrapMethod}: the method's values (its object first when it has one, {@code receiver}
         * 1), the handler called with the arguments and an {@code Operation} of the body, which takes
         * the arguments alone, as MixinExtras has it.
         */
        @Override
        public MethodHandle wholeMethod(String[] f, String mixin, int n, int receiver, boolean isVoid, Sugar[] sugar) {
            return MethodHandles.insertArguments(WHOLE, 0, handler(f, mixin), n, receiver, isVoid, sugar).asCollector(Object[].class, n + 1);
        }

        @Override
        public ContextHook shareEnter(String frame) {
            return enterHook(frame);
        }

        @Override
        public ContextHook shareExit(String frame) {
            return exitHook(frame);
        }
    }

    // The hooks are made here, in Translated's own methods, not in Live's: RGCT reads a hook's code, and what it
    // calls of its own class, to see whether it reads or sets locals, and these call Translated's.

    private static ContextHook injectHook(Handler h, String name, boolean atReturn, boolean cancellable, boolean cir, int taken,
                                          Sugar[] sugar) {
        return sugar.length == 0
                ? ctx -> inject(ctx, h, name, atReturn, cancellable, cir, taken, NONE)
                : ctx -> injectSugared(ctx, h, name, atReturn, cancellable, cir, taken, sugar);
    }

    private static ContextHook variableHook(Handler h, Sugar var, int taken, Sugar[] sugar) {
        return ctx -> variable(ctx, h, var, taken, sugar);
    }

    private static ContextHook returnValueHook(Handler h, Sugar[] sugar) {
        int taken = h.params() - 1 - sugar.length;          // the method's first arguments, captured
        if (taken > 0) {
            return ctx -> returnValue(ctx, h, taken, sugar);
        }
        if (sugar.length == 0) {
            return ctx -> ctx.setReturnValue(h.self ? h.call(ctx.self(), ctx.returnValue()) : h.call(ctx.returnValue()));
        }
        return ctx -> returnValue(ctx, h, 0, sugar);
    }

    private static ContextHook enterHook(String frame) {
        return ctx -> Shares.enter(frame);
    }

    private static ContextHook exitHook(String frame) {
        return ctx -> Shares.exit(frame);
    }


    private static final List<Translated> ALL = new ArrayList<>();
    private static final String REGISTRIES = "net/minecraft/core/registries/BuiltInRegistries.class";
    private static final String CLIENT_REGISTRIES = "net/minecraft/client/core/registries/BuiltInClientRegistries.class";
    private static final String BUILDER = "net.minecraft.core.registries.BuiltinRegistryBuilder";
    /** The client's registries' builder, its contents made, its freeze waiting for the mods (26.4). */
    private static volatile Object clientBuilder;
    /** The game's registries' builder, its contents made, its freeze waiting for the client's mods (26.4). */
    private static volatile Object mainBuilder;
    /** The game's registries' freeze, waiting for the client's mods (26.3, no builder). */
    private static volatile boolean mainFreeze;
    private static boolean hooked;
    /** What the bootstrap checks once the registries are done: left, with them, for after the mods start. */
    private static final List<String> CHECKS = List.of("net.minecraft.world.item.CreativeModeTabs",
            "net.minecraft.world.level.storage.loot.parameters.LootContextParamSets");
    private static volatile boolean serverStarted;

    /**
     * As Fabric runs them: {@code preLaunch} ones now, before the game starts; on a server
     * {@code main} then {@code server} ones too. On a client, {@code main} and {@code client}
     * wait for the game's client to exist ({@link #clientStart}).
     */
    @Override
    public void onLaunch() {
        Loader.INSTANCE.adaptersChecked();
        run("preLaunch");
        if (Mods.game().client() ? !clientDeferred() : !has(REGISTRIES)) {
            run("main");
            run(Mods.game().client() ? "client" : "server");
        }
    }

    /** Whether main and client entrypoints wait for the game's client: on a client that has one (not a test's stand-in game). */
    private static boolean clientDeferred() {
        return Mods.game().client() && has("net/minecraft/client/Minecraft.class");
    }

    private static boolean has(String resource) {
        return Translated.class.getClassLoader().getResource(resource) != null;
    }

    /** On a server, at the registries' freeze: every translated mod's {@code main}, then every one's {@code server}. */
    static void serverStart() {
        if (serverStarted) {
            return;
        }
        serverStarted = true;
        List<Translated> all;
        synchronized (ALL) {
            all = List.copyOf(ALL);
        }
        all.forEach(t -> t.run("main"));
        all.forEach(t -> t.run("server"));
    }

    /** In the game client's constructor: every translated mod's {@code main}, then every one's {@code client}. */
    static void clientStart() {
        List<Translated> all;
        synchronized (ALL) {
            all = List.copyOf(ALL);
        }
        all.forEach(t -> t.run("main"));
        all.forEach(t -> t.run("client"));
        if (has(REGISTRIES)) {
            try {
                // what the bootstrap left for them: the registries' freeze, then its checks
                ClassLoader loader = Translated.class.getClassLoader();
                Object main = mainBuilder;
                if (main != null) {
                    mainBuilder = null;
                    builderStep(main, "freeze");
                    validated(main);
                } else if (mainFreeze) {
                    mainFreeze = false;
                    Class<?> registries = Class.forName(registries(), true, loader);
                    java.lang.reflect.Method freeze = registries.getDeclaredMethod("freeze");
                    freeze.setAccessible(true);
                    freeze.invoke(null);
                    java.lang.reflect.Method validate = registries.getDeclaredMethod("validate",
                            Class.forName("net.minecraft.core.Registry", true, loader));
                    validate.setAccessible(true);
                    validate.invoke(null, registries.getField("REGISTRY").get(null));
                }
                for (String check : CHECKS) {
                    Class.forName(check, true, loader).getMethod("validate").invoke(null);
                }
                Class.forName("net.minecraft.server.Bootstrap", true, loader).getMethod("validate").invoke(null);
                Object builder = clientBuilder;
                if (builder != null) {
                    clientBuilder = null;
                    builderStep(builder, "freeze");
                    Object root = Class.forName(clientRegistries(), true, loader).getField("REGISTRY").get(null);
                    java.lang.reflect.Method validate = builder.getClass().getDeclaredMethod("validate",
                            Class.forName("net.minecraft.core.Registry", true, loader));
                    validate.setAccessible(true);
                    validate.invoke(null, root);
                }
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("OPWGB: can't finish the game's registries after the Fabric mods started", e);
            }
        }
    }

    private static String clientRegistries() {
        return CLIENT_REGISTRIES.replace('/', '.').replace(".class", "");
    }

    /** Values and tags bound before the freeze, as Fabric API binds them; reflection, the game's methods being protected. */
    static final class Bound {
        private static volatile java.lang.reflect.Method bind;

        static void value(Object reference, Object value) {
            try {
                java.lang.reflect.Method m = bind;
                if (m == null) {
                    m = Class.forName("net.minecraft.core.Holder$Reference", true, Translated.class.getClassLoader())
                            .getDeclaredMethod("bindValue", Object.class);
                    m.setAccessible(true);
                    bind = m;
                }
                m.invoke(reference, value);
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("OPWGB: the game's Holder.Reference has no bindValue", e);
            }
        }

        /** Every registry's tags bound to empty, as Fabric API does once the contents are made. */
        static void tagsToEmpty(String holder) {
            try {
                ClassLoader loader = Translated.class.getClassLoader();
                Iterable<?> root = (Iterable<?>) Class.forName(holder, true, loader).getField("REGISTRY").get(null);
                for (Object registry : root) {
                    registry.getClass().getMethod("bindAllTagsToEmpty").invoke(registry);
                }
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("OPWGB: can't bind the game's registries' tags", e);
            }
        }
    }

    /** A builder's registries checked, as its bootStrap does after the freeze: its own root registry. */
    private static void validated(Object builder) {
        try {
            ClassLoader loader = Translated.class.getClassLoader();
            java.lang.reflect.Field registry = builder.getClass().getDeclaredField("registry");
            registry.setAccessible(true);
            Object root = registry.get(builder);
            java.lang.reflect.Method validate = builder.getClass().getDeclaredMethod("validate",
                    Class.forName("net.minecraft.core.Registry", true, loader));
            validate.setAccessible(true);
            validate.invoke(null, root);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("OPWGB: can't check the game's registries", e);
        }
    }

    /** One of a BuiltinRegistryBuilder's private steps: createContents or freeze. */
    private static void builderStep(Object builder, String step) {
        try {
            java.lang.reflect.Method m = builder.getClass().getDeclaredMethod(step);
            m.setAccessible(true);
            m.invoke(builder);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("OPWGB: the game's client registries have no " + step, e);
        }
    }

    private static String registries() {
        return REGISTRIES.replace('/', '.').replace(".class", "");
    }

    private void run(String side) {
        ClassLoader loader = Translated.class.getClassLoader();
        for (String[] e : entrypoints) {
            if (!e[1].equals(side)) {
                continue;
            }
            Loader.Entry entry = new Loader.Entry(id, side, e[2], adapter(e), loader);
            try {
                switch (side) {
                    case "preLaunch" -> Loader.INSTANCE.make(entry, PreLaunchEntrypoint.class).onPreLaunch();
                    case "main" -> Loader.INSTANCE.make(entry, ModInitializer.class).onInitialize();
                    case "client" -> Loader.INSTANCE.make(entry, ClientModInitializer.class).onInitializeClient();
                    default -> Loader.INSTANCE.make(entry, DedicatedServerModInitializer.class).onInitializeServer();
                }
            } catch (ClassCastException ex) {
                throw new IllegalStateException("OPWGB: " + id + "'s " + side + " entrypoint " + e[2] + " isn't one", ex);
            }
        }
    }

    /** An entry line's language adapter: its fourth field (since 1.46), {@code default} without one. */
    private static String adapter(String[] entry) {
        return entry.length > 3 && !entry[3].isEmpty() ? entry[3] : "default";
    }

    private static IMixinConfigPlugin plugin(String cls, String pkg, ClassLoader loader) {
        try {
            IMixinConfigPlugin p = (IMixinConfigPlugin) Class.forName(cls, true, loader).getDeclaredConstructor().newInstance();
            p.onLoad(pkg);
            List<String> more = p.getMixins();
            if (more != null && !more.isEmpty()) {
                System.out.println("[OPWGB] " + cls + " adds mixins at load (" + String.join(", ", more)
                        + "): OPWGB translates only those its config lists, so these stay out");
            }
            return p;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("OPWGB: can't make the mixin config plugin " + cls, e);
        }
    }

    /** The CallbackInfo's place among a handler's parameters. */
    private static int ciIndex(String desc) {
        var t = java.lang.constant.MethodTypeDesc.ofDescriptor(desc);
        for (int i = 0; i < t.parameterCount(); i++) {
            String d = t.parameterType(i).descriptorString();
            if (d.startsWith("Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo")) {
                return i;
            }
        }
        return -1;
    }

    private static final Object[] NONE = {};

    private static void injectSugared(HookContext ctx, Handler h, String name, boolean atReturn, boolean cancellable, boolean cir,
                                      int taken, Sugar[] sugar) {
        Object[] extra = fetch(ctx, sugar);
        inject(ctx, h, name, atReturn, cancellable, cir, taken, extra);
        if (!atReturn) {
            store(ctx, sugar, extra);
        }
    }

    /** The handler: the object, {@code taken} of the method's arguments, the CallbackInfo, then {@code extra} (its locals). */
    private static void inject(HookContext ctx, Handler h, String name, boolean atReturn, boolean cancellable, boolean cir,
                               int taken, Object[] extra) {
        CallbackInfo ci = cir ? new CallbackInfoReturnable<>(name, cancellable, atReturn ? ctx.returnValue() : null)
                : new CallbackInfo(name, cancellable);
        Object[] v = new Object[(h.self ? 1 : 0) + taken + 1 + extra.length];
        int i = 0;
        if (h.self) {
            v[i++] = ctx.self();
        }
        for (int k = 0; k < taken; k++) {
            v[i++] = ctx.arg(k);
        }
        v[i++] = ci;
        for (Object x : extra) {
            v[i++] = x;
        }
        h.call(v);
        if (ci.isCancelled()) {
            if (!cir) {
                if (!atReturn) {
                    ctx.cancel();
                }
            } else if (!atReturn) {
                ctx.cancel(((CallbackInfoReturnable<?>) ci).getReturnValue());
            } else {
                ctx.setReturnValue(((CallbackInfoReturnable<?>) ci).getReturnValue());
            }
        }
    }

    // --- @Local: a handler's values from the method's locals ------------------------------------------

    private static Object[] fetch(HookContext ctx, Sugar[] sugar) {
        Object[] out = new Object[sugar.length];
        for (int i = 0; i < sugar.length; i++) {
            Sugar s = sugar[i];
            if (s.shared()) {
                out[i] = Shares.cell(s.frame(), s.name(), s.kind());
                continue;
            }
            Object v = s.arg() >= 0 ? ctx.arg(s.arg()) : ctx.local(s.name());
            out[i] = s.kind().equals("v") ? v : Refs.of(s.kind(), v);
        }
        return out;
    }

    /** What the handler set in its LocalRefs, back into the method. */
    private static void store(HookContext ctx, Sugar[] sugar, Object[] values) {
        for (int i = 0; i < sugar.length; i++) {
            if (values[i] instanceof Refs.Cell c && c.set && !sugar[i].shared()) {
                if (sugar[i].arg() >= 0) {
                    ctx.setArg(sugar[i].arg(), c.value);
                } else {
                    ctx.setLocal(sugar[i].name(), c.value);
                }
            }
        }
    }

    private static Object[] fetch(Here here, Sugar[] sugar) {
        Object[] out = new Object[sugar.length];
        for (int i = 0; i < sugar.length; i++) {
            Sugar s = sugar[i];
            if (s.shared()) {
                out[i] = Shares.cell(s.frame(), s.name(), s.kind());
                continue;
            }
            Object v = s.arg() >= 0 ? here.arg(s.arg()) : here.local(s.name());
            out[i] = s.kind().equals("v") ? v : Refs.of(s.kind(), v);
        }
        return out;
    }

    private static void store(Here here, Sugar[] sugar, Object[] values) {
        for (int i = 0; i < sugar.length; i++) {
            if (values[i] instanceof Refs.Cell c && c.set && !sugar[i].shared()) {
                here.setLocal(sugar[i].name(), c.value);       // the translator let no LocalRef to an argument into a wrap
            }
        }
    }

    // --- @ModifyVariable: variable  method desc where  owner name desc self  var require  callKind owner name desc nth  locals

    private static void variable(HookContext ctx, Handler h, Sugar var, int taken, Sugar[] sugar) {
        Object[] extra = sugar.length == 0 ? NONE : fetch(ctx, sugar);
        Object[] v = new Object[(h.self ? 1 : 0) + 1 + taken + extra.length];
        int i = 0;
        if (h.self) {
            v[i++] = ctx.self();
        }
        v[i++] = var.arg() >= 0 ? ctx.arg(var.arg()) : ctx.local(var.name());
        for (int k = 0; k < taken; k++) {
            v[i++] = ctx.arg(k);
        }
        for (Object x : extra) {
            v[i++] = x;
        }
        Object r = h.call(v);
        if (var.arg() >= 0) {
            ctx.setArg(var.arg(), r);
        } else {
            ctx.setLocal(var.name(), r);
        }
        store(ctx, sugar, extra);
    }

    @SuppressWarnings("unused")
    private static Object whole(Handler h, int n, int receiver, boolean isVoid, Sugar[] sugar, Object[] all) {
        Object original = all[n];
        Object self = receiver == 1 ? all[0] : null;
        Object[] v = new Object[(h.self ? 1 : 0) + n - receiver + 1 + sugar.length];
        int i = 0;
        if (h.self) {
            v[i++] = self;
        }
        for (int k = receiver; k < n; k++) {
            v[i++] = all[k];
        }
        // its @Shares (since 1.44): a frame of this call, passed down to what the Operation calls
        String frame = sugar.length == 0 ? null : sugar[0].frame();
        v[i++] = (Operation<Object>) args -> {
            Object[] full = args;
            if (receiver == 1) {
                full = new Object[args.length + 1];
                full[0] = self;
                System.arraycopy(args, 0, full, 1, args.length);
            }
            if (frame == null) {
                return original(original, isVoid, full);
            }
            Shares.pass(frame);
            try {
                return original(original, isVoid, full);
            } finally {
                Shares.passed(frame);
            }
        };
        if (frame == null) {
            return h.call(v);
        }
        Shares.enter(frame);
        try {
            for (Sugar s : sugar) {
                v[i++] = Shares.cell(frame, s.name(), s.kind());
            }
            return h.call(v);
        } finally {
            Shares.exit(frame);
        }
    }

    /** {@code @ModifyReturnValue}: the object, the value, {@code taken} of the method's arguments, then the locals. */
    private static void returnValue(HookContext ctx, Handler h, int taken, Sugar[] sugar) {
        Object[] extra = sugar.length == 0 ? NONE : fetch(ctx, sugar);
        Object[] v = new Object[(h.self ? 1 : 0) + 1 + taken + extra.length];
        int i = 0;
        if (h.self) {
            v[i++] = ctx.self();
        }
        v[i++] = ctx.returnValue();
        for (int k = 0; k < taken; k++) {
            v[i++] = ctx.arg(k);
        }
        for (Object x : extra) {
            v[i++] = x;
        }
        ctx.setReturnValue(h.call(v));
    }

    private static final MethodHandle WRAP;
    private static final MethodHandle MODIFY;
    private static final MethodHandle WHOLE;

    static {
        try {
            MethodHandles.Lookup l = MethodHandles.lookup();
            WRAP = l.findStatic(Translated.class, "wrap", MethodType.methodType(Object.class, String.class, Handler.class,
                    int.class, int.class, boolean.class, Sugar[].class, Object[].class));
            MODIFY = l.findStatic(Translated.class, "modify", MethodType.methodType(Object.class, Handler.class, int.class,
                    Sugar[].class, Object.class, Here.class));
            WHOLE = l.findStatic(Translated.class, "whole", MethodType.methodType(Object.class, Handler.class, int.class,
                    int.class, boolean.class, Sugar[].class, Object[].class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /** A wrapper: the call's values, then its original. What it returns goes back to the method. */
    @SuppressWarnings("unused")
    private static Object wrap(String kind, Handler h, int n, int extra, boolean isVoid, Sugar[] sugar, Object[] all) {
        Object original = all[n];
        Here here = h.self || extra > 0 || sugar.length > 0 ? here(original) : null;
        Object[] locals = sugar.length == 0 ? NONE : fetch(here, sugar);
        if (kind.startsWith("args")) {
            // @ModifyArgs: the call's arguments (not its receiver) as one Args, changed in place, then the call
            int receiver = kind.charAt(4) - '0';
            Arguments a = new Arguments(java.util.Arrays.copyOfRange(all, receiver, n));
            Object[] v = new Object[(h.self ? 1 : 0) + 1 + extra + locals.length];
            int i = 0;
            if (h.self) {
                v[i++] = here.self();
            }
            v[i++] = a;
            for (int k = 0; k < extra; k++) {
                v[i++] = here.arg(k);
            }
            for (Object x : locals) {
                v[i++] = x;
            }
            h.call(v);
            store(here, sugar, locals);
            Object[] full = java.util.Arrays.copyOf(all, n);
            System.arraycopy(a.all(), 0, full, receiver, n - receiver);
            return original(original, isVoid, full);
        }
        if (kind.startsWith("instanceof")) {
            // @ModifyConstant at an instanceof: the object and the class to the handler, its answer the test's
            Class<?> tested = h.type(kind.substring("instanceof".length() + 1));
            Object[] v = new Object[(h.self ? 1 : 0) + 2 + extra + locals.length];
            int i = 0;
            if (h.self) {
                v[i++] = here.self();
            }
            v[i++] = all[0];
            v[i++] = tested;
            for (int k = 0; k < extra; k++) {
                v[i++] = here.arg(k);
            }
            for (Object x : locals) {
                v[i++] = x;
            }
            Object r = h.call(v);
            store(here, sugar, locals);
            if (kind.charAt("instanceof".length()) == '1') {        // a class, as Mixin then tests the object against it
                if (r == null) {
                    throw new NullPointerException("OPWGB: " + h.where + ": the instanceof handler gave a null class");
                }
                return ((Class<?>) r).isInstance(all[0]);
            }
            return r;
        }
        Object[] v = new Object[(h.self ? 1 : 0) + n + (kind.equals("operation") ? 1 : 0) + extra + locals.length];
        int i = 0;
        if (h.self) {
            v[i++] = here.self();
        }
        for (int k = 0; k < n; k++) {
            v[i++] = all[k];
        }
        if (kind.equals("operation")) {
            v[i++] = (Operation<Object>) args -> original(original, isVoid, args);
        }
        for (int k = 0; k < extra; k++) {
            v[i++] = here.arg(k);
        }
        for (Object x : locals) {
            v[i++] = x;
        }
        if (kind.equals("receiver")) {
            // @ModifyReceiver: the call on what the handler gives back
            Object[] full = java.util.Arrays.copyOf(all, n);
            full[0] = h.call(v);
            store(here, sugar, locals);
            return original(original, isVoid, full);
        }
        if (kind.equals("condition")) {
            boolean go = Boolean.TRUE.equals(h.call(v));
            store(here, sugar, locals);
            if (go) {
                original(original, isVoid, java.util.Arrays.copyOf(all, n));
            }
            return null;
        }
        Object r = h.call(v);
        store(here, sugar, locals);
        return r;
    }

    /** Mixin's {@code Args}, as a handler of {@code @ModifyArgs} gets it: the arguments, each settable, none added. */
    static final class Arguments extends org.spongepowered.asm.mixin.injection.invoke.arg.Args {
        Arguments(Object[] values) {
            super(values);
        }

        Object[] all() {
            return values;
        }

        @Override
        public <T> void set(int index, T value) {
            if (index < 0 || index >= values.length) {
                throw new IndexOutOfBoundsException("Args: the call has " + values.length + " argument(s), not an argument " + index);
            }
            if (value == null && values[index] != null && isBox(values[index])) {
                throw new IllegalArgumentException("Args: argument " + index + " is a primitive, not null");
            }
            values[index] = value;
        }

        @Override
        public void setAll(Object... all) {
            if (all.length != values.length) {
                throw new IllegalArgumentException("Args: the call has " + values.length + " argument(s), not " + all.length);
            }
            for (int i = 0; i < all.length; i++) {
                set(i, all[i]);
            }
        }

        private static boolean isBox(Object o) {
            return o instanceof Number || o instanceof Boolean || o instanceof Character;
        }
    }

    /** A change of one value: the value, and where it is. */
    @SuppressWarnings("unused")
    private static Object modify(Handler h, int extra, Sugar[] sugar, Object value, Here here) {
        Object[] locals = sugar.length == 0 ? NONE : fetch(here, sugar);
        Object[] v = new Object[(h.self ? 1 : 0) + 1 + extra + locals.length];
        int i = 0;
        if (h.self) {
            v[i++] = here.self();
        }
        v[i++] = value;
        for (int k = 0; k < extra; k++) {
            v[i++] = here.arg(k);
        }
        for (Object x : locals) {
            v[i++] = x;
        }
        Object r = h.call(v);
        store(here, sugar, locals);
        return r;
    }

    private static Here here(Object original) {
        return original instanceof Redirect.Call0<?> c ? c.here() : original instanceof Redirect.CallMany<?> m ? m.here()
                : original instanceof Redirect.DoMany d ? d.here() : ((Redirect.Do0) original).here();
    }

    private static final Map<Integer, MethodHandle> ORIGINALS = new ConcurrentHashMap<>();

    /** Makes the call (or the rest of the wraps around it), with these values. */
    private static Object original(Object original, boolean isVoid, Object[] args) {
        if (original instanceof Redirect.CallMany<?> c) {          // a call of more than nine values
            return c.call(args);
        }
        if (original instanceof Redirect.DoMany d) {
            d.call(args);
            return null;
        }
        int n = args.length;
        MethodHandle h = ORIGINALS.computeIfAbsent(isVoid ? -1 - n : n, k -> {
            try {
                Class<?> shape = Class.forName(Redirect.class.getName() + "$" + (isVoid ? "Do" : "Call") + n);
                MethodType t = MethodType.genericMethodType(n);
                MethodHandle c = MethodHandles.publicLookup().findVirtual(shape, "call", isVoid ? t.changeReturnType(void.class) : t);
                return c.asSpreader(Object[].class, n).asType(MethodType.methodType(Object.class, Object.class, Object[].class));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("OPWGB: a call of " + n + " values", e);
            }
        });
        try {
            return (Object) h.invokeExact(original, args);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }
}
