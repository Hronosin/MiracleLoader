package io.github.hronosin.miracle.opwgb.run;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * A mixin's handler, translated: a default method of the graft (called on the object, which is
 * its first value) or a static method of what's left of the mixin class. Found the first time it's
 * called, when the game is running: looking it up in {@code transform()} would load game classes.
 */
final class Handler {

    final String owner;
    final String name;
    final String desc;
    final boolean self;
    final String where;
    private final ClassLoader loader;
    private volatile MethodHandle spread;
    private volatile int count = -1;

    Handler(String owner, String name, String desc, boolean self, ClassLoader loader, String where) {
        this.owner = owner;
        this.name = name;
        this.desc = desc;
        this.self = self;
        this.loader = loader;
        this.where = where;
    }

    /** The handler's own parameters, the object not counted. */
    int params() {
        return java.lang.constant.MethodTypeDesc.ofDescriptor(desc).parameterCount();
    }

    /** Calls it with these values (the object first, if it takes one), boxed; what it returns, boxed, or null. */
    Object call(Object... values) {
        MethodHandle h = spread;
        if (h == null) {
            h = resolve();
        }
        if (values.length != count) {
            throw new IllegalArgumentException("OPWGB: " + where + ": " + owner + "." + name + desc + " takes " + count
                    + " value(s), given " + values.length);
        }
        try {
            return (Object) h.invokeExact(values);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private synchronized MethodHandle resolve() {
        if (spread != null) {
            return spread;
        }
        try {
            Class<?> cls = Class.forName(owner, true, loader);
            MethodType type = MethodType.fromMethodDescriptorString(desc, loader);
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MethodHandle h = self ? lookup.findVirtual(cls, name, type) : lookup.findStatic(cls, name, type);
            count = h.type().parameterCount();
            spread = h.asSpreader(Object[].class, count).asType(MethodType.methodType(Object.class, Object[].class));
            return spread;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("OPWGB: " + where + ": can't find its handler " + owner + "." + name + desc, e);
        }
    }

    private volatile Class<?> type;

    /** A class by its binary name, as the handler's class loader sees it: found once, kept (one per handler). */
    Class<?> type(String binary) {
        Class<?> t = type;
        if (t == null) {
            try {
                t = Class.forName(binary, false, loader);
            } catch (ClassNotFoundException e) {
                throw new IllegalStateException("OPWGB: " + where + ": can't find " + binary, e);
            }
            type = t;
        }
        return t;
    }

    @Override
    public String toString() {
        return owner + "." + name + desc;
    }
}
