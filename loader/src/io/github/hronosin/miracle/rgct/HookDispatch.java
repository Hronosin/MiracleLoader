package io.github.hronosin.miracle.rgct;

import java.lang.invoke.CallSite;
import java.lang.invoke.ConstantCallSite;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Arrays;

/**
 * Runtime side of RGCT. Patched game methods call into this class.
 *
 * <p><b>Direct calls.</b> Each patched spot is an {@code invokedynamic} whose call site this class
 * binds, the first time it runs, straight to the hook object: an observing hook's {@code run}, or
 * for an intercepted method with a single hook, that hook with no loop and no lookups around it.
 * The call site never changes, so the JIT sees the hook as a constant and can inline it into the
 * game method like hand-written code. Methods with several hooks get their site bound instead,
 * and loop over it. {@code -Dmiracle.directCalls=false} patches the old way (a static call with
 * an id, looked up on every call), for comparison or suspicion.
 *
 * <p>Lives in the loader's own class loader, which game classes can see through delegation.
 * Not part of the mod API: mods should never call this directly.
 */
@io.github.hronosin.miracle.api.Internal
public final class HookDispatch {

    /** Returned by {@link #interceptHead} when the method should run normally. */
    public static final Object PROCEED = new Object() {
        @Override
        public String toString() {
            return "PROCEED";
        }
    };

    record Entry(String modId, String where, Object hook, int priority) {
    }

    /** One intercepted method position: every context hook that runs there. */
    record Site(int[] hookIds, String argKinds, char returnKind, boolean head, String methodLabel,
                boolean wantsLocals, boolean setsLocals, HookContext.Locals locals) {
        Site(int[] hookIds, String argKinds, char returnKind, boolean head, String methodLabel, boolean wantsLocals,
             boolean setsLocals) {
            this(hookIds, argKinds, returnKind, head, methodLabel, wantsLocals, setsLocals, null);
        }
    }

    static Site site(int id) {
        return sites[id];
    }

    /** A redirected call: what replaces it, and whose. */
    record Redirection(String modId, String where, Object replacement) {
    }

    private static final Object LOCK = new Object();
    private static volatile Entry[] entries = new Entry[0];
    private static volatile Site[] sites = new Site[0];
    private static volatile Redirection[] redirections = new Redirection[0];
    private static volatile Wraps.Site[] wrapSites = new Wraps.Site[0];

    /** Arguments of a method without any: one array for every call, never written to. */
    public static final Object[] NO_ARGS = new Object[0];

    private HookDispatch() {
    }

    static int register(String modId, String where, Object hook, int priority) {
        synchronized (LOCK) {
            Entry[] old = entries;
            Entry[] grown = Arrays.copyOf(old, old.length + 1);
            grown[old.length] = new Entry(modId, where, hook, priority);
            entries = grown;
            return old.length;
        }
    }

    private static volatile java.util.function.Supplier<?>[] enumArguments = new java.util.function.Supplier<?>[0];

    /** What gives an added enum constant's arguments (since 1.43, {@link Enums}). */
    static int registerEnumArguments(java.util.function.Supplier<Object[]> arguments) {
        synchronized (LOCK) {
            java.util.function.Supplier<?>[] old = enumArguments;
            java.util.function.Supplier<?>[] grown = Arrays.copyOf(old, old.length + 1);
            grown[old.length] = arguments;
            enumArguments = grown;
            return old.length;
        }
    }

    /** An added enum constant's constructor arguments, after its name and ordinal: called from the enum's {@code <clinit>}. */
    public static Object[] enumArguments(int id) {
        Object[] a = (Object[]) enumArguments[id].get();
        return a == null ? NO_ARGS : a;
    }

    /** An enum's {@code $VALUES} with the added constants after its own, the array's type kept. */
    public static Object[] concatEnum(Object[] own, Object[] added) {
        Object[] all = Arrays.copyOf(own, own.length + added.length);
        System.arraycopy(added, 0, all, own.length, added.length);
        return all;
    }

    static int registerSite(Site site) {
        synchronized (LOCK) {
            Site[] old = sites;
            Site[] grown = Arrays.copyOf(old, old.length + 1);
            grown[old.length] = site;
            sites = grown;
            return old.length;
        }
    }

    static int registerRedirect(Redirection r) {
        synchronized (LOCK) {
            Redirection[] old = redirections;
            Redirection[] grown = Arrays.copyOf(old, old.length + 1);
            grown[old.length] = r;
            redirections = grown;
            return old.length;
        }
    }

    static int registerWrapSite(Wraps.Site site) {
        synchronized (LOCK) {
            Wraps.Site[] old = wrapSites;
            Wraps.Site[] grown = Arrays.copyOf(old, old.length + 1);
            grown[old.length] = site;
            wrapSites = grown;
            return old.length;
        }
    }

    // --- direct calls ----------------------------------------------------------------------------

    private static final MethodHandle FIRE_ONE;
    private static final MethodHandle HEAD_ONE;
    private static final MethodHandle RETURN_ONE;
    private static final MethodHandle HEAD_CONTEXT;
    private static final MethodHandle HEAD_MERGE;
    private static final MethodHandle RETURN_CONTEXT;
    private static final MethodHandle RETURN_MERGE;
    private static final MethodHandle RUN_ONE;

    static {
        MethodHandles.Lookup l = MethodHandles.lookup();
        try {
            FIRE_ONE = l.findStatic(HookDispatch.class, "fireOne",
                    MethodType.methodType(void.class, Hook.class, Entry.class, Object.class));
            HEAD_ONE = l.findStatic(HookDispatch.class, "headOne", MethodType.methodType(Object.class,
                    ContextHook.class, Entry.class, int.class, Site.class, Object.class, Object[].class));
            RETURN_ONE = l.findStatic(HookDispatch.class, "returnOne", MethodType.methodType(Object.class,
                    ContextHook.class, Entry.class, int.class, Site.class, Object.class, Object[].class, Object.class));
            HEAD_CONTEXT = l.findStatic(HookDispatch.class, "headContext",
                    MethodType.methodType(HookContext.class, Site.class, Object.class, Object[].class));
            HEAD_MERGE = l.findStatic(HookDispatch.class, "headMerge",
                    MethodType.methodType(Object.class, HookContext.class, Object.class, Object[].class));
            RETURN_CONTEXT = l.findStatic(HookDispatch.class, "returnContext",
                    MethodType.methodType(HookContext.class, Site.class, Object.class, Object[].class, Object.class));
            RETURN_MERGE = l.findStatic(HookDispatch.class, "returnMerge",
                    MethodType.methodType(Object.class, HookContext.class, Object.class, Object[].class, Object.class));
            RUN_ONE = l.findStatic(HookDispatch.class, "runOne",
                    MethodType.methodType(void.class, ContextHook.class, Entry.class, int.class, HookContext.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /**
     * Bootstrap for the {@code invokedynamic} RGCT writes into patched methods. {@code name} says
     * what's there: {@code fire} ({@code id} is a hook), {@code interceptHead} or
     * {@code interceptReturn} ({@code id} is a site). Called by the JVM once per spot.
     */
    public static CallSite bootstrap(MethodHandles.Lookup caller, String name, MethodType type, int id) {
        MethodHandle target = switch (name) {
            case "fire" -> {
                Entry e = entries[id];
                yield MethodHandles.insertArguments(FIRE_ONE, 0, (Hook) e.hook(), e);
            }
            case "interceptHead" -> {
                Site site = sites[id];
                if (site.hookIds().length == 1) {
                    int hookId = site.hookIds()[0];
                    Entry e = entries[hookId];
                    yield MethodHandles.insertArguments(HEAD_ONE, 0, (ContextHook) e.hook(), e, hookId, site);
                }
                yield chain(site, HEAD_CONTEXT, HEAD_MERGE);
            }
            case "interceptReturn" -> {
                Site site = sites[id];
                if (site.hookIds().length == 1) {
                    int hookId = site.hookIds()[0];
                    Entry e = entries[hookId];
                    yield MethodHandles.insertArguments(RETURN_ONE, 0, (ContextHook) e.hook(), e, hookId, site);
                }
                yield chain(site, RETURN_CONTEXT, RETURN_MERGE);
            }
            case "redirect" -> replaced(redirections[id], type);
            default -> throw new IllegalArgumentException("RGCT: no such call site kind: " + name);
        };
        return new ConstantCallSite(target.asType(type));
    }

    /** A redirect's replacement, fitted to the call site it replaces. */
    private static MethodHandle replaced(Redirection r, MethodType type) {
        MethodHandle h = handle(r.replacement(), r.modId(), r.where());
        try {
            return h.asType(type);
        } catch (java.lang.invoke.WrongMethodTypeException e) {
            throw new IllegalStateException("RGCT: mod '" + r.modId() + "' replaces " + r.where() + " with something"
                    + " that takes " + h.type() + ", but the call passes and expects " + type
                    + (type.parameterCount() > 0 && h.type().parameterCount() == type.parameterCount() - 1
                    ? " (an instance method's receiver comes first)" : ""), e);
        }
    }

    /**
     * The bottom of the changes to a constructor's {@code this(...)} or {@code super(...)} (since
     * 1.40): its arguments, as the changes left them, back to the constructor's code, which makes
     * the call itself (its object, not made yet, can't be handed over). Variable arity, so it takes
     * the call's arguments as they are.
     */
    public static Object[] values(Object... values) {
        return values;
    }

    /**
     * Bootstrap for a wrapped call (since 1.14): {@code original} is the call itself, as the
     * game's code makes it; the mods' layers go around it, or around a redirect's replacement.
     */
    public static CallSite bootstrapWrap(MethodHandles.Lookup caller, String name, MethodType type, int id,
                                         MethodHandle original) {
        Wraps.Site site = wrapSites[id];
        MethodType call = site.locals() == null ? type : type.dropParameterTypes(type.parameterCount() - 1, type.parameterCount());
        MethodHandle bottom = site.redirect() >= 0 ? replaced(redirections[site.redirect()], call) : original.asType(call);
        return new ConstantCallSite(Wraps.chain(site, bottom, type).asType(type));
    }

    /**
     * Several hooks at one spot, as one handle: make the context, run each hook (each a constant
     * of its own, so each can be inlined, as with a single hook), merge. A loop over the hooks
     * would call them all from one place, which the JIT can't inline past.
     */
    private static MethodHandle chain(Site site, MethodHandle context, MethodHandle merge) {
        MethodHandle body = merge;
        int[] ids = site.hookIds();
        for (int i = ids.length - 1; i >= 0; i--) {
            Entry e = entries[ids[i]];
            MethodHandle run = MethodHandles.insertArguments(RUN_ONE, 0, (ContextHook) e.hook(), e, ids[i]);
            body = MethodHandles.foldArguments(body, 0, run);   // run(ctx), then the rest
        }
        // (ctx, self, args[, value]) -> result, with ctx made from (self, args[, value]) first.
        return MethodHandles.foldArguments(body, MethodHandles.insertArguments(context, 0, site));
    }

    private static HookContext headContext(Site site, Object self, Object[] args) {
        return new HookContext(self, args, site.argKinds(), site.returnKind(), true, null, site.methodLabel(), site.locals());
    }

    private static Object headMerge(HookContext ctx, Object self, Object[] args) {
        return Layers.head(ctx, args);
    }

    private static HookContext returnContext(Site site, Object self, Object[] args, Object returnValue) {
        return new HookContext(self, args, site.argKinds(), site.returnKind(), false, returnValue, site.methodLabel(), site.locals());
    }

    private static Object returnMerge(HookContext ctx, Object self, Object[] args, Object returnValue) {
        return Layers.ret(ctx, returnValue);
    }

    private static void runOne(ContextHook hook, Entry e, int id, HookContext ctx) {
        ctx.enter(id, e.modId(), e.priority());
        try {
            hook.run(ctx);
        } catch (RuntimeException ex) {
            throw blame(ex, e);
        }
    }

    /**
     * A mod's function of a {@link Redirect} shape (a replacement, a wrapper...), as a handle. A
     * method reference to a static method (or a lambda that captures nothing) is called directly,
     * with its own types; anything else is called through its interface method, bound to the object.
     */
    static MethodHandle handle(Object fn, String modId, String where) {
        if (fn instanceof MethodHandle mh) {
            return mh;
        }
        if (fn instanceof Shapes.Named n) {
            return n.handle();
        }
        java.lang.invoke.SerializedLambda l = CallScan.lambda(fn);
        if (l != null && l.getCapturedArgCount() == 0 && l.getImplMethodKind() == java.lang.invoke.MethodHandleInfo.REF_invokeStatic) {
            try {
                ClassLoader loader = fn.getClass().getClassLoader();
                Class<?> owner = Class.forName(l.getImplClass().replace('/', '.'), false, loader);
                MethodHandles.Lookup lookup = MethodHandles.privateLookupIn(owner, MethodHandles.lookup());
                return lookup.findStatic(owner, l.getImplMethodName(),
                        MethodType.fromMethodDescriptorString(l.getImplMethodSignature(), loader));
            } catch (ReflectiveOperationException | RuntimeException e) {
                // fall through to the interface
            }
        }
        for (Class<?> iface : fn.getClass().getInterfaces()) {
            if (iface.getEnclosingClass() == Redirect.class) {
                for (java.lang.reflect.Method m : iface.getMethods()) {
                    if ((m.getName().equals("call") || m.getName().equals("modify"))
                            && java.lang.reflect.Modifier.isAbstract(m.getModifiers())) {
                        try {
                            return MethodHandles.publicLookup().unreflect(m).bindTo(fn);
                        } catch (IllegalAccessException e) {
                            throw new IllegalStateException("RGCT: can't call what mod '" + modId + "' put at " + where, e);
                        }
                    }
                }
            }
        }
        throw new IllegalStateException("RGCT: what mod '" + modId + "' put at " + where + " isn't a Redirect shape");
    }

    private static void fireOne(Hook hook, Entry e, Object self) {
        try {
            hook.run(self);
        } catch (RuntimeException ex) {
            throw blame(ex, e);
        }
    }

    private static Object headOne(ContextHook hook, Entry e, int id, Site site, Object self, Object[] args) {
        HookContext ctx = new HookContext(self, args, site.argKinds(), site.returnKind(), true, null, site.methodLabel(), site.locals());
        ctx.enter(id, e.modId(), e.priority());
        try {
            hook.run(ctx);
        } catch (RuntimeException ex) {
            throw blame(ex, e);
        }
        return Layers.head(ctx, args);
    }

    private static Object headMany(Site site, Object self, Object[] args) {
        HookContext ctx = new HookContext(self, args, site.argKinds(), site.returnKind(), true, null, site.methodLabel(), site.locals());
        for (int id : site.hookIds()) {
            run(id, ctx);
        }
        return Layers.head(ctx, args);
    }

    private static Object returnOne(ContextHook hook, Entry e, int id, Site site, Object self, Object[] args,
                                    Object returnValue) {
        HookContext ctx = new HookContext(self, args, site.argKinds(), site.returnKind(), false, returnValue,
                site.methodLabel(), site.locals());
        ctx.enter(id, e.modId(), e.priority());
        try {
            hook.run(ctx);
        } catch (RuntimeException ex) {
            throw blame(ex, e);
        }
        return Layers.ret(ctx, returnValue);
    }

    private static Object returnMany(Site site, Object self, Object[] args, Object returnValue) {
        HookContext ctx = new HookContext(self, args, site.argKinds(), site.returnKind(), false, returnValue,
                site.methodLabel(), site.locals());
        for (int id : site.hookIds()) {
            run(id, ctx);
        }
        return Layers.ret(ctx, returnValue);
    }

    // --- the old way: a static call with an id (-Dmiracle.directCalls=false) ---------------------

    /** Called from patched bytecode: plain observing hook. */
    public static void fire(int id, Object self) {
        Entry e = entries[id];
        try {
            ((Hook) e.hook()).run(self);
        } catch (RuntimeException ex) {
            throw blame(ex, e);
        }
    }

    /**
     * Called from patched bytecode at a method head. Every hook sees the original arguments; the
     * merged arguments are then written back into {@code args}. Returns {@link #PROCEED}, or the
     * value to return right away if the method was cancelled.
     */
    public static Object interceptHead(int siteId, Object self, Object[] args) {
        return headMany(sites[siteId], self, args);
    }

    /** Called from patched bytecode before a return. Returns the value the method finally returns. */
    public static Object interceptReturn(int siteId, Object self, Object[] args, Object returnValue) {
        return returnMany(sites[siteId], self, args, returnValue);
    }

    private static void run(int id, HookContext ctx) {
        Entry e = entries[id];
        ctx.enter(id, e.modId(), e.priority());
        try {
            ((ContextHook) e.hook()).run(ctx);
        } catch (RuntimeException ex) {
            throw blame(ex, e);
        }
    }

    private static RuntimeException blame(RuntimeException ex, Entry e) {
        // Keep the original exception type (the game may rely on it) but make the crash report
        // say who did it.
        ex.addSuppressed(new Blame(e.modId(), e.where()));
        return ex;
    }

    /** Attached to exceptions that escape a hook, purely so stack traces name the culprit. */
    public static final class Blame extends RuntimeException {
        Blame(String modId, String where) {
            super("thrown by a hook of mod '" + modId + "' at " + where, null, false, false);
        }
    }
}
