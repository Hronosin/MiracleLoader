package io.github.hronosin.miracle.opwgb.run;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.api.Mods;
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
                    // leaves the registries open for them (their contents made and frozen after),
                    // as Fabric API does. On a server they start right there, the rest bootstrapped.
                    rgct.target("net.minecraft.server.Bootstrap").method("bootStrap", "()V")
                            .wrapVoid(Rgct.call(registries(), "bootStrap", "()V"), (io.github.hronosin.miracle.rgct.Redirect.WrapDo0) original -> {
                                if (!clientDeferred()) {
                                    serverStart();
                                    original.call();
                                }
                            })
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
        boolean client = Mods.game().client();
        Map<String, IMixinConfigPlugin> plugins = new HashMap<>();
        IMixinConfigPlugin plugin = null;
        Rgct.ClassTarget target = null;
        String mixin = null;
        int applied = 0;
        int opened = 0;
        List<String> skipped = new ArrayList<>();
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] f = line.split("\t", -1);
            switch (f[0]) {
                case "entry" -> {
                    entrypoints.add(f);
                    Loader.INSTANCE.entry(id, f[1], f[2], loader);           // every key: for getEntrypoints
                }
                case "sesame" -> {
                    Rgct.Sesame how = Rgct.Sesame.valueOf(f[1].toUpperCase(java.util.Locale.ROOT));
                    Rgct.ClassTarget t = rgct.target(f[2]);
                    if (f[3].equals("-")) {
                        t.sesame(how);
                    } else if (f[4].equals("-")) {
                        t.sesame(how, f[3]);
                    } else {
                        t.sesame(how, f[3], f[4]);
                    }
                    opened++;
                }
                case "inject-interface" -> rgct.target(f[1]).graftAsIs(load(f[2], loader));
                case "implement" -> {
                    if (mixin == null || target != null) {            // a mixin's: only when it applies
                        rgct.target(f[1]).implement(f[2]);
                    }
                }
                case "config" -> {
                    String pkg = f[2];
                    plugin = f[3].equals("-") ? null : plugins.computeIfAbsent(f[3], p -> plugin(p, pkg, loader));
                }
                case "mixin" -> {
                    mixin = f[1];
                    String side = f[2];
                    String cls = f[3];
                    targetClass = cls;
                    boolean sideOk = side.equals("common") || side.equals("client") == client;
                    boolean apply = sideOk && (plugin == null || plugin.shouldApplyMixin(cls, mixin));
                    target = apply ? rgct.target(cls) : null;
                    if (apply) {
                        applied++;
                        if (!f[4].equals("-")) {
                            target.graftAsIs(load(f[4], loader));
                        }
                    } else if (sideOk) {
                        skipped.add(mixin.substring(mixin.lastIndexOf('.') + 1));
                    }
                }
                case "inject" -> {
                    if (target != null) {
                        inject(target, f, loader, mixin);
                    }
                }
                case "variable" -> {
                    if (target != null) {
                        variable(target, f, loader, mixin);
                    }
                }
                case "overwrite" -> {
                    if (target != null) {
                        overwrite(target, f, loader, mixin);
                    }
                }
                case "wrap" -> {
                    if (target != null) {
                        wrap(target, f, loader, mixin);
                    }
                }
                case "client-only" -> {
                    System.out.println("[OPWGB] " + id + ": a client mod, left out on a dedicated server (as under Fabric)");
                    return;
                }
                default -> throw new IllegalStateException("OPWGB: " + PLAN + " of " + id + " says '" + f[0]
                        + "', which this OPWGB doesn't know: translated by a newer one? Delete .miracle/translated to translate again.");
            }
        }
        shareFrames.forEach((frame, m) -> m.interceptReturn(ctx -> Shares.exit(frame)));     // after the handlers
        System.out.println("[OPWGB] " + id + ": " + applied + " mixin(s) applied"
                + (skipped.isEmpty() ? "" : ", " + skipped.size() + " left out by the mod's own config (" + String.join(", ", skipped) + ")")
                + (opened == 0 ? "" : ", " + opened + " thing(s) of the game opened for it (its access widener, what its mixins reach)"));
    }

    private static final List<Translated> ALL = new ArrayList<>();
    private static final String REGISTRIES = "net/minecraft/core/registries/BuiltInRegistries.class";
    private static final String CLIENT_REGISTRIES = "net/minecraft/client/core/registries/BuiltInClientRegistries.class";
    private static final String BUILDER = "net.minecraft.core.registries.BuiltinRegistryBuilder";
    /** The client's registries' builder, its contents made, its freeze waiting for the mods (26.4). */
    private static volatile Object clientBuilder;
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
                // what the bootstrap left for them: the registries' contents and freeze, then its checks
                ClassLoader loader = Translated.class.getClassLoader();
                Class.forName(registries(), true, loader).getMethod("bootStrap").invoke(null);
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
            Loader.Entry entry = new Loader.Entry(id, side, e[2], loader);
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

    private static Class<?> load(String cls, ClassLoader loader) {
        try {
            return Class.forName(cls, false, loader);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException("OPWGB: the translated jar has no " + cls, e);
        }
    }

    private static Rgct.MethodTarget method(Rgct.ClassTarget target, String name, String desc) {
        return desc.equals("*") ? target.method(name) : target.method(name, desc);
    }

    // --- @Inject: inject  method desc where  owner name desc self  cancellable require  callKind owner name desc nth  locals
    //     where: head, return, call (right before it), aftercall (right after it)

    private void inject(Rgct.ClassTarget target, String[] f, ClassLoader loader, String mixin) {
        String name = f[1];
        String where = f[3];
        boolean atReturn = where.equals("return");
        Handler h = new Handler(f[4], f[5], f[6], f[7].equals("1"), loader, mixin + "." + f[5]);
        boolean cancellable = f[8].equals("1");
        boolean cir = f[6].contains("Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;");
        Sugar[] sugar = sugar(f.length > 15 ? f[15] : "-", target, name, f[2]);
        int taken = ciIndex(f[6]);         // what follows the CallbackInfo is the sugar's: locals
        if (taken < 0) {
            throw new IllegalStateException("OPWGB: " + h + ": no CallbackInfo");
        }
        ContextHook hook = sugar.length == 0
                ? ctx -> inject(ctx, h, name, atReturn, cancellable, cir, taken, NONE)
                : ctx -> injectSugared(ctx, h, name, atReturn, cancellable, cir, taken, sugar);
        at(method(target, name, f[2]), where, f, hook);
    }

    /** Where the hook goes: {@code f}'s where, and its call (fields 10 to 14). */
    private static void at(Rgct.MethodTarget m, String where, String[] f, ContextHook hook) {
        switch (where) {
            case "head" -> m.interceptHead(hook);
            case "return" -> m.interceptReturn(hook);
            case "call" -> m.interceptCall(call(f[10], f[11], f[12], f[13]), Integer.parseInt(f[14]), hook);
            case "aftercall" -> m.interceptAfterCall(call(f[10], f[11], f[12], f[13]), Integer.parseInt(f[14]), hook);
            default -> throw new IllegalStateException("OPWGB: an injection at '" + where + "', which this OPWGB doesn't know");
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

    /**
     * One {@code @Local}: an argument ({@code arg} from 0) or a local by name; in a {@code LocalRef}
     * unless {@code kind} is {@code v}. Or a {@code @Share}: {@code name} is what it's shared as,
     * {@code frame} the method whose call it lasts for.
     */
    record Sugar(String kind, int arg, String name, String frame) {
        static Sugar one(String tok, String frame) {
            int colon = tok.indexOf(':');
            String kind = tok.substring(0, colon);
            String where = tok.substring(colon + 1);
            return switch (where.charAt(0)) {
                case 'a' -> new Sugar(kind, Integer.parseInt(where.substring(1)), null, null);
                case 's' -> new Sugar(kind, -1, where.substring(1), frame);
                default -> new Sugar(kind, -1, where.substring(1), null);
            };
        }

        boolean shared() {
            return frame != null;
        }
    }

    private String targetClass;                                         // the current mixin line's
    private final Map<String, Rgct.MethodTarget> shareFrames = new java.util.LinkedHashMap<>();

    /** A handler's locals, from the plan; a method with {@code @Share}s gets its frame: made at its head, gone at its returns. */
    private Sugar[] sugar(String spec, Rgct.ClassTarget target, String name, String desc) {
        if (spec.equals("-")) {
            return new Sugar[0];
        }
        String frame = targetClass + "#" + name + desc;
        String[] toks = spec.split(",");
        Sugar[] out = new Sugar[toks.length];
        for (int i = 0; i < toks.length; i++) {
            out[i] = Sugar.one(toks[i], frame);
            if (out[i].shared() && !shareFrames.containsKey(frame)) {
                Rgct.MethodTarget m = method(target, name, desc);
                m.interceptHead(ctx -> Shares.enter(frame));    // before the handlers that share: registered first
                shareFrames.put(frame, m);
            }
        }
        return out;
    }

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

    private void variable(Rgct.ClassTarget target, String[] f, ClassLoader loader, String mixin) {
        Handler h = new Handler(f[4], f[5], f[6], f[7].equals("1"), loader, mixin + "." + f[5]);
        Sugar var = Sugar.one(f[8], null);
        Sugar[] sugar = sugar(f[15], target, f[1], f[2]);
        int taken = h.params() - 1 - sugar.length;
        at(method(target, f[1], f[2]), f[3], f, ctx -> variable(ctx, h, var, taken, sugar));
    }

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

    // --- @Overwrite: overwrite  method desc  owner name desc self ------------------------------------

    private static void overwrite(Rgct.ClassTarget target, String[] f, ClassLoader loader, String mixin) {
        Handler h = new Handler(f[3], f[4], f[5], f[6].equals("1"), loader, mixin + "." + f[4]);
        boolean isVoid = f[2].endsWith(")V");
        method(target, f[1], f[2]).interceptHead(ctx -> {
            int n = ctx.argCount();
            Object[] v = new Object[(h.self ? 1 : 0) + n];
            int i = 0;
            if (h.self) {
                v[i++] = ctx.self();
            }
            for (int k = 0; k < n; k++) {
                v[i++] = ctx.arg(k);
            }
            Object r = h.call(v);
            if (isVoid) {
                ctx.cancel();
            } else {
                ctx.cancel(r);
            }
        });
    }

    // --- wraps: wrap  method desc  kind  callKind owner name desc encore values void arg  owner name desc self

    private void wrap(Rgct.ClassTarget target, String[] f, ClassLoader loader, String mixin) {
        String kind = f[3];
        Handler h = new Handler(f[12], f[13], f[14], f[15].equals("1"), loader, mixin + "." + f[13]);
        Sugar[] sugar = sugar(f.length > 16 ? f[16] : "-", target, f[1], f[2]);
        Rgct.MethodTarget m = method(target, f[1], f[2]);
        if (kind.equals("returnvalue")) {
            if (sugar.length == 0) {
                m.interceptReturn(ctx -> ctx.setReturnValue(h.self ? h.call(ctx.self(), ctx.returnValue()) : h.call(ctx.returnValue())));
            } else {
                m.interceptReturn(ctx -> returnValue(ctx, h, sugar));
            }
            return;
        }
        if (kind.equals("method")) {
            wholeMethod(m, h, Integer.parseInt(f[9]), Integer.parseInt(f[11]), f[10].equals("1"));
            return;
        }
        Rgct.Call call = call(f[4], f[5], f[6], f[7]);
        int encore = Integer.parseInt(f[8]);
        if (encore >= 0) {
            call = call.encore(encore);
        }
        int n = Integer.parseInt(f[9]);
        boolean isVoid = f[10].equals("1");
        int arg = Integer.parseInt(f[11]);
        switch (kind) {
            case "modifyarg", "expression" -> {
                int extra = h.params() - 1 - sugar.length;
                MethodHandle body = MethodHandles.insertArguments(MODIFY, 0, h, extra, sugar);
                Redirect.ModifyHere<?> change = MethodHandleProxies.asInterfaceInstance(Redirect.ModifyHere.class, body);
                if (kind.equals("modifyarg")) {
                    m.modifyArg(call, arg, change);
                } else {
                    m.modifyResult(call, change);
                }
            }
            default -> {
                int extra = kind.equals("args") ? h.params() - 1 - sugar.length
                        : h.params() - n - (kind.equals("operation") ? 1 : 0) - sugar.length;
                String how = kind.equals("args") ? "args" + arg : kind;   // args: how many of the values are the receiver
                MethodHandle body = MethodHandles.insertArguments(WRAP, 0, how, h, n, extra, isVoid, sugar)
                        .asCollector(Object[].class, n + 1);
                try {
                    Class<?> shape = Class.forName(Redirect.class.getName() + "$" + (isVoid ? "WrapDo" : "WrapCall") + n);
                    Object wrapper = MethodHandleProxies.asInterfaceInstance(shape, body);
                    Rgct.MethodTarget.class.getMethod(isVoid ? "wrapVoid" : "wrap", Rgct.Call.class, shape).invoke(m, call, wrapper);
                } catch (java.lang.reflect.InvocationTargetException e) {
                    throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("OPWGB: a call of " + n + " values can't be wrapped", e);
                }
            }
        }
    }

    /**
     * {@code @WrapMethod}: the method's values (its object first when it has one, {@code receiver}
     * 1), the handler called with the arguments and an {@code Operation} of the body, which takes
     * the arguments alone, as MixinExtras has it.
     */
    private static void wholeMethod(Rgct.MethodTarget m, Handler h, int n, int receiver, boolean isVoid) {
        MethodHandle body = MethodHandles.insertArguments(WHOLE, 0, h, n, receiver, isVoid).asCollector(Object[].class, n + 1);
        try {
            Class<?> shape = Class.forName(Redirect.class.getName() + "$" + (isVoid ? "WrapDo" : "WrapCall") + n);
            Object wrapper = MethodHandleProxies.asInterfaceInstance(shape, body);
            Rgct.MethodTarget.class.getMethod(isVoid ? "wrapMethodVoid" : "wrapMethod", shape).invoke(m, wrapper);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("OPWGB: a method of " + n + " values can't be wrapped", e);
        }
    }

    @SuppressWarnings("unused")
    private static Object whole(Handler h, int n, int receiver, boolean isVoid, Object[] all) {
        Object original = all[n];
        Object self = receiver == 1 ? all[0] : null;
        Object[] v = new Object[(h.self ? 1 : 0) + n - receiver + 1];
        int i = 0;
        if (h.self) {
            v[i++] = self;
        }
        for (int k = receiver; k < n; k++) {
            v[i++] = all[k];
        }
        v[i] = (Operation<Object>) args -> {
            Object[] full = args;
            if (receiver == 1) {
                full = new Object[args.length + 1];
                full[0] = self;
                System.arraycopy(args, 0, full, 1, args.length);
            }
            return original(original, isVoid, full);
        };
        return h.call(v);
    }

    private static void returnValue(HookContext ctx, Handler h, Sugar[] sugar) {
        Object[] extra = fetch(ctx, sugar);
        Object[] v = new Object[(h.self ? 1 : 0) + 1 + extra.length];
        int i = 0;
        if (h.self) {
            v[i++] = ctx.self();
        }
        v[i++] = ctx.returnValue();
        for (Object x : extra) {
            v[i++] = x;
        }
        ctx.setReturnValue(h.call(v));
    }

    private static Rgct.Call call(String kind, String owner, String name, String desc) {
        return switch (kind) {
            case "call" -> Rgct.call(owner, name, desc);
            case "harvest" -> Rgct.harvest(owner, name, desc);
            case "sow" -> Rgct.sow(owner, name, desc);
            case "element" -> Rgct.harvest(owner, name, desc).element();
            case "new" -> Rgct.construct(owner, desc);
            case "store" -> Rgct.store(name, desc);
            case "load" -> Rgct.load(name, desc);
            case "compare" -> switch (desc) {
                case "(II)Z" -> Rgct.compare(name, "I");
                case "(I)Z" -> Rgct.compareToZero(name);
                case "(Ljava/lang/Object;)Z" -> Rgct.compareToNull(name);
                default -> Rgct.compare(name, "Ljava/lang/Object;");
            };
            case "lambda" -> Rgct.lambda(owner, name, desc);
            case "constant" -> switch (desc) {
                case "I" -> Rgct.constant(Integer.parseInt(name));
                case "J" -> Rgct.constant(Long.parseLong(name));
                case "F" -> Rgct.constant(Float.parseFloat(name));
                case "D" -> Rgct.constant(Double.parseDouble(name));
                default -> Rgct.constant(name);
            };
            default -> throw new IllegalStateException("OPWGB: unknown call kind " + kind);
        };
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
                    int.class, boolean.class, Object[].class));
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
        return original instanceof Redirect.Call0<?> c ? c.here() : ((Redirect.Do0) original).here();
    }

    private static final Map<Integer, MethodHandle> ORIGINALS = new ConcurrentHashMap<>();

    /** Makes the call (or the rest of the wraps around it), with these values. */
    private static Object original(Object original, boolean isVoid, Object[] args) {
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
