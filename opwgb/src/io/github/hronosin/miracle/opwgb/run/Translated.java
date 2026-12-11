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
        List<String> skipped = new ArrayList<>();
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] f = line.split("\t", -1);
            switch (f[0]) {
                case "entry" -> entrypoints.add(f);
                case "config" -> {
                    String pkg = f[2];
                    plugin = f[3].equals("-") ? null : plugins.computeIfAbsent(f[3], p -> plugin(p, pkg, loader));
                }
                case "mixin" -> {
                    mixin = f[1];
                    String side = f[2];
                    String cls = f[3];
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
                default -> throw new IllegalStateException("OPWGB: " + PLAN + " of " + id + " says '" + f[0]
                        + "', which this OPWGB doesn't know: translated by a newer one? Delete .miracle/translated to translate again.");
            }
        }
        System.out.println("[OPWGB] " + id + ": " + applied + " mixin(s) applied"
                + (skipped.isEmpty() ? "" : ", " + skipped.size() + " left out by the mod's own config (" + String.join(", ", skipped) + ")"));
    }

    @Override
    public void onLaunch() {
        ClassLoader loader = Translated.class.getClassLoader();
        boolean client = Mods.game().client();
        for (String[] e : entrypoints) {
            String side = e[1];
            if (side.equals("client") && !client || side.equals("server") && client) {
                continue;
            }
            Object o;
            try {
                o = Class.forName(e[2], true, loader).getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("OPWGB: " + id + "'s " + side + " entrypoint " + e[2] + " can't be made", ex);
            }
            switch (side) {
                case "main" -> ((ModInitializer) o).onInitialize();
                case "client" -> ((ClientModInitializer) o).onInitializeClient();
                default -> ((DedicatedServerModInitializer) o).onInitializeServer();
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

    // --- @Inject: inject  method desc head|return  owner name desc self  cancellable -----------------

    private static void inject(Rgct.ClassTarget target, String[] f, ClassLoader loader, String mixin) {
        String name = f[1];
        boolean head = f[3].equals("head");
        Handler h = new Handler(f[4], f[5], f[6], f[7].equals("1"), loader, mixin + "." + f[5]);
        boolean cancellable = f[8].equals("1");
        boolean cir = f[6].endsWith("Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V");
        int taken = h.params() - 1;
        ContextHook hook = ctx -> inject(ctx, h, name, head, cancellable, cir, taken);
        if (head) {
            method(target, name, f[2]).interceptHead(hook);
        } else {
            method(target, name, f[2]).interceptReturn(hook);
        }
    }

    private static void inject(HookContext ctx, Handler h, String name, boolean head, boolean cancellable, boolean cir,
                               int taken) {
        CallbackInfo ci = cir ? new CallbackInfoReturnable<>(name, cancellable, head ? null : ctx.returnValue())
                : new CallbackInfo(name, cancellable);
        Object[] v = new Object[(h.self ? 1 : 0) + taken + 1];
        int i = 0;
        if (h.self) {
            v[i++] = ctx.self();
        }
        for (int k = 0; k < taken; k++) {
            v[i++] = ctx.arg(k);
        }
        v[i] = ci;
        h.call(v);
        if (ci.isCancelled()) {
            if (!cir) {
                if (head) {
                    ctx.cancel();
                }
            } else if (head) {
                ctx.cancel(((CallbackInfoReturnable<?>) ci).getReturnValue());
            } else {
                ctx.setReturnValue(((CallbackInfoReturnable<?>) ci).getReturnValue());
            }
        }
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

    private static void wrap(Rgct.ClassTarget target, String[] f, ClassLoader loader, String mixin) {
        String kind = f[3];
        Handler h = new Handler(f[12], f[13], f[14], f[15].equals("1"), loader, mixin + "." + f[13]);
        Rgct.MethodTarget m = method(target, f[1], f[2]);
        if (kind.equals("returnvalue")) {
            m.interceptReturn(ctx -> ctx.setReturnValue(h.self ? h.call(ctx.self(), ctx.returnValue()) : h.call(ctx.returnValue())));
            return;
        }
        Rgct.Call call = switch (f[4]) {
            case "call" -> Rgct.call(f[5], f[6], f[7]);
            case "harvest" -> Rgct.harvest(f[5], f[6], f[7]);
            case "sow" -> Rgct.sow(f[5], f[6], f[7]);
            case "element" -> Rgct.harvest(f[5], f[6], f[7]).element();
            default -> throw new IllegalStateException("OPWGB: unknown call kind " + f[4]);
        };
        int encore = Integer.parseInt(f[8]);
        if (encore >= 0) {
            call = call.encore(encore);
        }
        int n = Integer.parseInt(f[9]);
        boolean isVoid = f[10].equals("1");
        int arg = Integer.parseInt(f[11]);
        switch (kind) {
            case "modifyarg", "expression" -> {
                int extra = h.params() - 1;
                MethodHandle body = MethodHandles.insertArguments(MODIFY, 0, h, extra);
                Redirect.ModifyHere<?> change = MethodHandleProxies.asInterfaceInstance(Redirect.ModifyHere.class, body);
                if (kind.equals("modifyarg")) {
                    m.modifyArg(call, arg, change);
                } else {
                    m.modifyResult(call, change);
                }
            }
            default -> {
                int extra = h.params() - n - (kind.equals("operation") ? 1 : 0);
                MethodHandle body = MethodHandles.insertArguments(WRAP, 0, kind, h, n, extra, isVoid)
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

    private static final MethodHandle WRAP;
    private static final MethodHandle MODIFY;

    static {
        try {
            MethodHandles.Lookup l = MethodHandles.lookup();
            WRAP = l.findStatic(Translated.class, "wrap", MethodType.methodType(Object.class, String.class, Handler.class,
                    int.class, int.class, boolean.class, Object[].class));
            MODIFY = l.findStatic(Translated.class, "modify", MethodType.methodType(Object.class, Handler.class, int.class,
                    Object.class, Here.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /** A wrapper: the call's values, then its original. What it returns goes back to the method. */
    @SuppressWarnings("unused")
    private static Object wrap(String kind, Handler h, int n, int extra, boolean isVoid, Object[] all) {
        Object original = all[n];
        Here here = h.self || extra > 0 ? here(original) : null;
        Object[] v = new Object[(h.self ? 1 : 0) + n + (kind.equals("operation") ? 1 : 0) + extra];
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
        if (kind.equals("condition")) {
            if (Boolean.TRUE.equals(h.call(v))) {
                original(original, isVoid, java.util.Arrays.copyOf(all, n));
            }
            return null;
        }
        return h.call(v);
    }

    /** A change of one value: the value, and where it is. */
    @SuppressWarnings("unused")
    private static Object modify(Handler h, int extra, Object value, Here here) {
        Object[] v = new Object[(h.self ? 1 : 0) + 1 + extra];
        int i = 0;
        if (h.self) {
            v[i++] = here.self();
        }
        v[i++] = value;
        for (int k = 0; k < extra; k++) {
            v[i++] = here.arg(k);
        }
        return h.call(v);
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
