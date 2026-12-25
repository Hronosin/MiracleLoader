package io.github.hronosin.miracle.rgct;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.WrongMethodTypeException;

/**
 * Wrapped calls, at run time: one call site, the call at the bottom (or a redirect's replacement,
 * when a mod replaced it), and every mod's layer around it. The first mod in load order is the
 * outermost: it runs first and gets the result last.
 *
 * <p>Each layer is a method handle around the next, bound once when the game first makes the call.
 * A {@code wrap} gets the next layer as an object of the call's shape ({@link Redirect.Call1}...),
 * a record whose handle the JIT treats as a constant, so it can inline through every layer.
 * {@code modifyArg} and {@code modifyResult} are plain filters, with no object at all.
 */
final class Wraps {

    /**
     * One layer around a call: whose, where (for messages), the mod's function, what it does, which
     * argument, whether it takes the method's locals ({@code (value, here)}), and whether it may
     * read or set them (since 1.17).
     */
    record Layer(String modId, String where, Object fn, Kind kind, int arg, boolean here, boolean reads, boolean sets,
                 Direct direct) {
        Layer(String modId, String where, Object fn, Kind kind, int arg, boolean here, boolean reads, boolean sets) {
            this(modId, where, fn, kind, arg, here, reads, sets, null);
        }

        Layer(String modId, String where, Object fn, Kind kind, int arg) {
            this(modId, where, fn, kind, arg, false, false, false, null);
        }
    }

    /**
     * What a wrap is when it's its call's only layer (since 1.41, {@link Rgct.MethodTarget#wrapCompiled}):
     * a call of {@code owner.name desc} put in the call's place, on the object ({@code onSelf}) or
     * static, taking the call's values (its receiver first) and, after them, the first of the
     * method's arguments it has room for; what it returns, the call's result.
     */
    record Direct(String owner, String name, String desc, boolean onSelf) {
    }

    enum Kind {
        WRAP("wrap"), WRAP_VOID("wrap"), MODIFY_ARG("modifyArg"), MODIFY_RESULT("modifyResult");

        final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    /**
     * One call site: its layers, outermost first; the redirect it wraps, or -1; 1 when the call has a
     * receiver; and the locals that ride along, after the call's own values, as one {@code Object[]}
     * (null when no layer reads them).
     */
    record Site(Layer[] layers, int redirect, int receiver, HookContext.Locals locals, String method) {
        Site(Layer[] layers, int redirect, int receiver) {
            this(layers, redirect, receiver, null, null);
        }
    }

    private Wraps() {
    }

    /**
     * The whole chain, for a call site of {@code type}, around {@code bottom} (the call, or its
     * replacement, taking the call's values only). With locals, {@code type} ends in their array.
     */
    static MethodHandle chain(Site site, MethodHandle bottom, MethodType type) {
        MethodHandle h = site.locals() == null ? bottom
                : MethodHandles.dropArguments(bottom, bottom.type().parameterCount(), Object[].class);
        Layer[] layers = site.layers();
        for (int i = layers.length - 1; i >= 0; i--) {
            h = layer(layers[i], h, type, site);
        }
        return h;
    }

    private static MethodHandle layer(Layer l, MethodHandle inner, MethodType type, Site site) {
        int receiver = site.receiver();
        boolean withLocals = site.locals() != null;
        int n = type.parameterCount() - (withLocals ? 1 : 0);      // the call's own values
        MethodHandle f = HookDispatch.handle(l.fn(), l.modId(), l.where());
        return switch (l.kind()) {
            case MODIFY_RESULT -> {
                Class<?> r = type.returnType();
                if (!l.here()) {
                    yield MethodHandles.filterReturnValue(inner, fit(one(f, l), MethodType.methodType(r, r), l, "the call returns"));
                }
                // g(result, locals) -> result; then the chain's own locals go in twice: once to the call, once to g
                MethodHandle g = fit(MethodHandles.filterArguments(two(f, l), 1, here(site)),
                        MethodType.methodType(r, r, Object[].class), l, "the call returns");
                MethodHandle x = MethodHandles.collectArguments(g, 0, inner);
                int[] order = new int[n + 2];
                for (int k = 0; k <= n; k++) {
                    order[k] = k;
                }
                order[n + 1] = n;
                yield MethodHandles.permuteArguments(x, type, order);
            }
            case MODIFY_ARG -> {
                int p = l.arg() + receiver;
                Class<?> t = type.parameterType(p);
                if (!l.here()) {
                    yield MethodHandles.filterArguments(inner, p, fit(one(f, l), MethodType.methodType(t, t), l,
                            "argument " + l.arg() + " of the call is"));
                }
                // g(value, locals) -> value, in place of argument p; the locals come from the chain's last parameter
                MethodHandle g = fit(MethodHandles.filterArguments(two(f, l), 1, here(site)),
                        MethodType.methodType(t, t, Object[].class), l, "argument " + l.arg() + " of the call is");
                MethodHandle x = MethodHandles.collectArguments(inner, p, g);
                int[] order = new int[n + 2];
                for (int k = 0; k < n + 2; k++) {
                    order[k] = k <= p ? k : k == p + 1 ? n : k - 1;
                }
                yield MethodHandles.permuteArguments(x, type, order);
            }
            case WRAP, WRAP_VOID -> {
                MethodType ft = f.type();
                Class<?> original = ft.parameterCount() == 0 ? null : ft.lastParameterType();
                String want = (l.kind() == Kind.WRAP ? "Call" : "Do") + n;
                String many = l.kind() == Kind.WRAP ? "CallMany" : "DoMany";
                if (original != null && original.getEnclosingClass() == Redirect.class && original.getSimpleName().equals(many)) {
                    yield many(l, f, inner, type, n, site);
                }
                if (original == null || original.getEnclosingClass() != Redirect.class
                        || !original.getSimpleName().equals(want)) {
                    throw new IllegalStateException("RGCT: mod '" + l.modId() + "', " + l.where() + ": the wrapper's original is "
                            + (original == null ? "missing" : "a " + original.getSimpleName()) + ", but the call takes " + n
                            + " value(s)" + (receiver > 0 ? ", its receiver first" : "") + ": it's a Redirect." + want);
                }
                MethodType generic = MethodType.genericMethodType(n);
                if (l.kind() == Kind.WRAP_VOID) {
                    generic = generic.changeReturnType(void.class);
                }
                if (!withLocals) {
                    Object op = l.kind() == Kind.WRAP ? new CallOp(inner.asType(generic)) : new DoOp(inner.asType(generic));
                    MethodHandle bound = MethodHandles.insertArguments(f, ft.parameterCount() - 1, op);
                    yield fit(bound, type, l, "the call passes and expects");
                }
                // original is made for each call, knowing where it's called from: the locals ride in it
                MethodHandle next = inner.asType(generic.appendParameterTypes(Object[].class));
                MethodHandle make = MethodHandles.insertArguments(OP, 0, next, l.kind() == Kind.WRAP_VOID, site.locals(),
                        site.method(), noSet(site)).asType(MethodType.methodType(original, Object[].class));
                yield fit(MethodHandles.filterArguments(f, ft.parameterCount() - 1, make), type, l, "the call passes and expects");
            }
        };
    }

    /**
     * A layer of {@link Redirect.WrapCallMany} or {@link Redirect.WrapDoMany} (since 1.43): {@code f}
     * takes the call's {@code n} values in one array and the original, which takes them the same way.
     */
    private static MethodHandle many(Layer l, MethodHandle f, MethodHandle inner, MethodType type, int n, Site site) {
        boolean isVoid = l.kind() == Kind.WRAP_VOID;
        MethodType generic = MethodType.genericMethodType(n);
        if (isVoid) {
            generic = generic.changeReturnType(void.class);
        }
        if (site.locals() == null) {
            MethodHandle spread = inner.asType(generic).asSpreader(Object[].class, n);
            Object op = isVoid ? new DoManyOp(spread, null, null) : new CallManyOp(spread, null, null);
            MethodHandle bound = MethodHandles.insertArguments(f, 1, op).asCollector(Object[].class, n);
            return fit(bound, type, l, "the call passes and expects");
        }
        MethodHandle next = inner.asType(generic.appendParameterTypes(Object[].class)).asSpreader(0, Object[].class, n);
        MethodHandle make = MethodHandles.insertArguments(OP_MANY, 0, next, isVoid, site.locals(), site.method(), noSet(site))
                .asType(MethodType.methodType(f.type().parameterType(1), Object[].class));
        MethodHandle g = MethodHandles.filterArguments(f, 1, make).asCollector(0, Object[].class, n);
        return fit(g, type, l, "the call passes and expects");
    }

    /** {@link Redirect.CallMany}: the rest of the chain, its values spread; the locals with it when they ride along. */
    record CallManyOp(MethodHandle h, Here where, Object[] locals) implements Redirect.CallMany<Object> {
        @Override
        public Here here() {
            if (where == null) {
                throw new IllegalStateException("no locals here: RGCT didn't see a wrapper at this call read them. Call"
                        + " original.here() in the wrapper itself, or in a method of its own class.");
            }
            return where;
        }

        @Override
        public Object call(Object... values) {
            try {
                return locals == null ? (Object) h.invokeExact(values) : (Object) h.invokeExact(values, locals);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }
    }

    /** {@link CallManyOp} for a call that returns nothing. */
    record DoManyOp(MethodHandle h, Here where, Object[] locals) implements Redirect.DoMany {
        @Override
        public Here here() {
            if (where == null) {
                throw new IllegalStateException("no locals here: RGCT didn't see a wrapper at this call read them. Call"
                        + " original.here() in the wrapper itself, or in a method of its own class.");
            }
            return where;
        }

        @Override
        public void call(Object... values) {
            try {
                if (locals == null) {
                    h.invokeExact(values);
                } else {
                    h.invokeExact(values, locals);
                }
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }
    }

    // --- locals (since 1.17) ----------------------------------------------------------------------

    private static final MethodHandle OP;
    private static final MethodHandle OP_MANY;
    private static final MethodHandle HERE;

    static {
        try {
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            OP = lookup.findStatic(Wraps.class, "op", MethodType.methodType(Object.class, MethodHandle.class,
                    boolean.class, HookContext.Locals.class, String.class, String.class, Object[].class));
            OP_MANY = lookup.findStatic(Wraps.class, "opMany", MethodType.methodType(Object.class, MethodHandle.class,
                    boolean.class, HookContext.Locals.class, String.class, String.class, Object[].class));
            HERE = lookup.findStatic(Wraps.class, "here", MethodType.methodType(Here.class, HookContext.Locals.class,
                    String.class, String.class, Object[].class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /** A wrapper's original, for one call: the rest of the chain and the locals where it's made. */
    @SuppressWarnings("unused")
    private static Object op(MethodHandle next, boolean isVoid, HookContext.Locals locals, String method, String noSet,
                             Object[] values) {
        Here here = new Here(values, 0, locals, method, noSet);
        return isVoid ? new DoOpHere(next, here, values) : new CallOpHere(next, here, values);
    }

    /** {@link #op} for a wrapper of many values. */
    @SuppressWarnings("unused")
    private static Object opMany(MethodHandle next, boolean isVoid, HookContext.Locals locals, String method, String noSet,
                                 Object[] values) {
        Here here = new Here(values, 0, locals, method, noSet);
        return isVoid ? new DoManyOp(next, here, values) : new CallManyOp(next, here, values);
    }

    @SuppressWarnings("unused")
    private static Here here(HookContext.Locals locals, String method, String noSet, Object[] values) {
        return new Here(values, 0, locals, method, noSet);
    }

    /** (locals array) -> Here, for a change that takes them. */
    private static MethodHandle here(Site site) {
        return MethodHandles.insertArguments(HERE, 0, site.locals(), site.method(), noSet(site));
    }

    private static String noSet(Site site) {
        return site.locals().noSet();
    }

    /** {@code f} takes a value and the locals: {@code (value, here)}. */
    private static MethodHandle two(MethodHandle f, Layer l) {
        if (f.type().parameterCount() != 2) {
            throw new IllegalStateException("RGCT: mod '" + l.modId() + "', " + l.where() + ": the change takes "
                    + f.type().parameterCount() + " values; it takes the value and the locals, (value, here)");
        }
        return f;
    }

    /** {@code f} takes one value: modifyArg's and modifyResult's functions do. */
    private static MethodHandle one(MethodHandle f, Layer l) {
        if (f.type().parameterCount() != 1) {
            throw new IllegalStateException("RGCT: mod '" + l.modId() + "', " + l.where() + ": the change takes "
                    + f.type().parameterCount() + " values; it takes one and returns it, changed or not");
        }
        return f;
    }

    private static MethodHandle fit(MethodHandle f, MethodType type, Layer l, String what) {
        try {
            return f.asType(type);
        } catch (WrongMethodTypeException e) {
            throw new IllegalStateException("RGCT: mod '" + l.modId() + "', " + l.where() + ": takes and returns "
                    + f.type() + ", but " + what + " " + type, e);
        }
    }

    // --- the next layer, as an object of the call's shape -----------------------------------------

    /** The rest of the chain, for a wrapper to call. A record: its handle is a constant to the JIT. */
    @SuppressWarnings("rawtypes")
    record CallOp(MethodHandle h) implements Redirect.Call0, Redirect.Call1, Redirect.Call2, Redirect.Call3,
            Redirect.Call4, Redirect.Call5, Redirect.Call6, Redirect.Call7, Redirect.Call8, Redirect.Call9 {

        @Override
        public Here here() {
            throw new IllegalStateException("no locals here: RGCT didn't see a wrapper at this call read them. Call"
                    + " original.here() in the wrapper itself, or in a method of its own class.");
        }

        public Object call() {
            try {
                return (Object) h.invokeExact();
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a) {
            try {
                return (Object) h.invokeExact(a);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a, Object b) {
            try {
                return (Object) h.invokeExact(a, b);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a, Object b, Object c) {
            try {
                return (Object) h.invokeExact(a, b, c);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a, Object b, Object c, Object d) {
            try {
                return (Object) h.invokeExact(a, b, c, d);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a, Object b, Object c, Object d, Object e) {
            try {
                return (Object) h.invokeExact(a, b, c, d, e);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a, Object b, Object c, Object d, Object e, Object f) {
            try {
                return (Object) h.invokeExact(a, b, c, d, e, f);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a, Object b, Object c, Object d, Object e, Object f, Object g) {
            try {
                return (Object) h.invokeExact(a, b, c, d, e, f, g);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a, Object b, Object c, Object d, Object e, Object f, Object g, Object hh) {
            try {
                return (Object) h.invokeExact(a, b, c, d, e, f, g, hh);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a, Object b, Object c, Object d, Object e, Object f, Object g, Object hh, Object i) {
            try {
                return (Object) h.invokeExact(a, b, c, d, e, f, g, hh, i);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }
    }

    /** {@link CallOp} for a call that returns nothing. */
    @SuppressWarnings("rawtypes")
    record DoOp(MethodHandle h) implements Redirect.Do0, Redirect.Do1, Redirect.Do2, Redirect.Do3, Redirect.Do4,
            Redirect.Do5, Redirect.Do6, Redirect.Do7, Redirect.Do8, Redirect.Do9 {

        @Override
        public Here here() {
            throw new IllegalStateException("no locals here: RGCT didn't see a wrapper at this call read them. Call"
                    + " original.here() in the wrapper itself, or in a method of its own class.");
        }

        public void call() {
            try {
                h.invokeExact();
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a) {
            try {
                h.invokeExact(a);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a, Object b) {
            try {
                h.invokeExact(a, b);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a, Object b, Object c) {
            try {
                h.invokeExact(a, b, c);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a, Object b, Object c, Object d) {
            try {
                h.invokeExact(a, b, c, d);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a, Object b, Object c, Object d, Object e) {
            try {
                h.invokeExact(a, b, c, d, e);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a, Object b, Object c, Object d, Object e, Object f) {
            try {
                h.invokeExact(a, b, c, d, e, f);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a, Object b, Object c, Object d, Object e, Object f, Object g) {
            try {
                h.invokeExact(a, b, c, d, e, f, g);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a, Object b, Object c, Object d, Object e, Object f, Object g, Object hh) {
            try {
                h.invokeExact(a, b, c, d, e, f, g, hh);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a, Object b, Object c, Object d, Object e, Object f, Object g, Object hh, Object i) {
            try {
                h.invokeExact(a, b, c, d, e, f, g, hh, i);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }
    }

    /** {@link CallOp} that knows where it's called from: the rest of the chain takes the locals too. */
    @SuppressWarnings("rawtypes")
    record CallOpHere(MethodHandle h, Here here, Object[] values) implements Redirect.Call0, Redirect.Call1, Redirect.Call2, Redirect.Call3, Redirect.Call4, Redirect.Call5, Redirect.Call6, Redirect.Call7, Redirect.Call8, Redirect.Call9 {

        @Override
        public Here here() {
            return here;
        }

        public Object call() {
            try {
                return (Object) h.invokeExact(values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a) {
            try {
                return (Object) h.invokeExact(a, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a, Object b) {
            try {
                return (Object) h.invokeExact(a, b, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a, Object b, Object c) {
            try {
                return (Object) h.invokeExact(a, b, c, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a, Object b, Object c, Object d) {
            try {
                return (Object) h.invokeExact(a, b, c, d, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a, Object b, Object c, Object d, Object e) {
            try {
                return (Object) h.invokeExact(a, b, c, d, e, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a, Object b, Object c, Object d, Object e, Object f) {
            try {
                return (Object) h.invokeExact(a, b, c, d, e, f, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a, Object b, Object c, Object d, Object e, Object f, Object g) {
            try {
                return (Object) h.invokeExact(a, b, c, d, e, f, g, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a, Object b, Object c, Object d, Object e, Object f, Object g, Object hh) {
            try {
                return (Object) h.invokeExact(a, b, c, d, e, f, g, hh, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public Object call(Object a, Object b, Object c, Object d, Object e, Object f, Object g, Object hh, Object i) {
            try {
                return (Object) h.invokeExact(a, b, c, d, e, f, g, hh, i, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }
    }

    /** {@link DoOp} that knows where it's called from: the rest of the chain takes the locals too. */
    @SuppressWarnings("rawtypes")
    record DoOpHere(MethodHandle h, Here here, Object[] values) implements Redirect.Do0, Redirect.Do1, Redirect.Do2, Redirect.Do3, Redirect.Do4, Redirect.Do5, Redirect.Do6, Redirect.Do7, Redirect.Do8, Redirect.Do9 {

        @Override
        public Here here() {
            return here;
        }

        public void call() {
            try {
                h.invokeExact(values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a) {
            try {
                h.invokeExact(a, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a, Object b) {
            try {
                h.invokeExact(a, b, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a, Object b, Object c) {
            try {
                h.invokeExact(a, b, c, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a, Object b, Object c, Object d) {
            try {
                h.invokeExact(a, b, c, d, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a, Object b, Object c, Object d, Object e) {
            try {
                h.invokeExact(a, b, c, d, e, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a, Object b, Object c, Object d, Object e, Object f) {
            try {
                h.invokeExact(a, b, c, d, e, f, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a, Object b, Object c, Object d, Object e, Object f, Object g) {
            try {
                h.invokeExact(a, b, c, d, e, f, g, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a, Object b, Object c, Object d, Object e, Object f, Object g, Object hh) {
            try {
                h.invokeExact(a, b, c, d, e, f, g, hh, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }

        public void call(Object a, Object b, Object c, Object d, Object e, Object f, Object g, Object hh, Object i) {
            try {
                h.invokeExact(a, b, c, d, e, f, g, hh, i, values);
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }
    }

    /** Rethrows what the call threw, checked or not, as it was: a wrapper must not change the game's exceptions. */
    @SuppressWarnings("unchecked")
    private static <T extends Throwable> RuntimeException sneaky(Throwable t) throws T {
        throw (T) t;
    }
}
