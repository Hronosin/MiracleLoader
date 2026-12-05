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

    /** One layer around a call: whose, where (for messages), the mod's function, what it does, and which argument. */
    record Layer(String modId, String where, Object fn, Kind kind, int arg) {
    }

    enum Kind {
        WRAP("wrap"), WRAP_VOID("wrap"), MODIFY_ARG("modifyArg"), MODIFY_RESULT("modifyResult");

        final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    /** One call site: its layers, outermost first; the redirect it wraps, or -1; and 1 when the call has a receiver. */
    record Site(Layer[] layers, int redirect, int receiver) {
    }

    private Wraps() {
    }

    /** The whole chain, for a call site of {@code type}, around {@code bottom} (the call, or its replacement). */
    static MethodHandle chain(Site site, MethodHandle bottom, MethodType type) {
        MethodHandle h = bottom;
        Layer[] layers = site.layers();
        for (int i = layers.length - 1; i >= 0; i--) {
            h = layer(layers[i], h, type, site.receiver());
        }
        return h;
    }

    private static MethodHandle layer(Layer l, MethodHandle inner, MethodType type, int receiver) {
        MethodHandle f = HookDispatch.handle(l.fn(), l.modId(), l.where());
        return switch (l.kind()) {
            case MODIFY_RESULT -> {
                Class<?> r = type.returnType();
                yield MethodHandles.filterReturnValue(inner, fit(one(f, l), MethodType.methodType(r, r), l, "the call returns"));
            }
            case MODIFY_ARG -> {
                int p = l.arg() + receiver;
                Class<?> t = type.parameterType(p);
                yield MethodHandles.filterArguments(inner, p, fit(one(f, l), MethodType.methodType(t, t), l,
                        "argument " + l.arg() + " of the call is"));
            }
            case WRAP, WRAP_VOID -> {
                int n = type.parameterCount();
                MethodType ft = f.type();
                Class<?> original = ft.parameterCount() == 0 ? null : ft.lastParameterType();
                String want = (l.kind() == Kind.WRAP ? "Call" : "Do") + n;
                if (original == null || original.getEnclosingClass() != Redirect.class
                        || !original.getSimpleName().equals(want)) {
                    throw new IllegalStateException("RGCT: mod '" + l.modId() + "', " + l.where() + ": the wrapper's original is "
                            + (original == null ? "missing" : "a " + original.getSimpleName()) + ", but the call takes " + n
                            + " value(s)" + (receiver > 0 ? ", its receiver first" : "") + ": it's a Redirect." + want);
                }
                MethodType generic = MethodType.genericMethodType(n);
                Object op = l.kind() == Kind.WRAP
                        ? new CallOp(inner.asType(generic))
                        : new DoOp(inner.asType(generic.changeReturnType(void.class)));
                MethodHandle bound = MethodHandles.insertArguments(f, ft.parameterCount() - 1, op);
                yield fit(bound, type, l, "the call passes and expects");
            }
        };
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

    /** Rethrows what the call threw, checked or not, as it was: a wrapper must not change the game's exceptions. */
    @SuppressWarnings("unchecked")
    private static <T extends Throwable> RuntimeException sneaky(Throwable t) throws T {
        throw (T) t;
    }
}
