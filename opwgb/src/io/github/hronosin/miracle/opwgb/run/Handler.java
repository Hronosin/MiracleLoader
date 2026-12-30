package io.github.hronosin.miracle.opwgb.run;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;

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
    private volatile Invoker invoker;
    private volatile int count = -1;

    /**
     * The handler, called (since 1.50): a small class made for it, whose one method takes the values out of the
     * array, unboxes them and calls the handler by name. Before, a spread method handle in a field: one the JIT
     * couldn't see through, so no handler was ever inlined into the game's method, and every call paid for the
     * handle's way in (a seventh of what the translated mods' hooks cost on a client with Sodium and Iris).
     */
    public interface Invoker {
        Object invoke(Object[] values) throws Throwable;
    }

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
        Invoker h = invoker;
        if (h == null) {
            h = resolve();
        }
        if (values.length != count) {
            throw new IllegalArgumentException("OPWGB: " + where + ": " + owner + "." + name + desc + " takes " + count
                    + " value(s), given " + values.length);
        }
        try {
            return h.invoke(values);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new RuntimeException(t);
        }
    }

    private synchronized Invoker resolve() {
        if (invoker != null) {
            return invoker;
        }
        try {
            Class<?> cls = Class.forName(owner, true, loader);
            MethodType type = MethodType.fromMethodDescriptorString(desc, loader);
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            MethodHandle h = self ? lookup.findVirtual(cls, name, type) : lookup.findStatic(cls, name, type);
            Invoker made = made(cls, type);
            if (made == null) {           // a handler this class loader can't name: through the handle, as before
                MethodHandle spread = h.asSpreader(Object[].class, h.type().parameterCount())
                        .asType(MethodType.methodType(Object.class, Object[].class));
                made = values -> (Object) spread.invokeExact(values);
            }
            count = h.type().parameterCount();
            invoker = made;
            return made;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("OPWGB: " + where + ": can't find its handler " + owner + "." + name + desc, e);
        }
    }

    /** The handler's own class, made and loaded beside this one; null when it can't see the handler's class. */
    private Invoker made(Class<?> cls, MethodType type) {
        try {
            ClassLoader here = Handler.class.getClassLoader();
            if (Class.forName(cls.getName(), false, here) != cls) {
                return null;
            }
            List<Class<?>> named = new java.util.ArrayList<>(type.parameterList());
            named.add(type.returnType());
            for (Class<?> p : named) {      // each type it names, the same class from here: else it'd fail late
                Class<?> e = p;
                while (e.isArray()) {
                    e = e.getComponentType();
                }
                if (!e.isPrimitive() && Class.forName(e.getName(), false, here) != e) {
                    return null;
                }
            }
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }
        try {
            byte[] bytes = Invokers.make(cls, name, type, self);
            MethodHandles.Lookup hidden = MethodHandles.lookup().defineHiddenClass(bytes, true);
            return (Invoker) hidden.findConstructor(hidden.lookupClass(), MethodType.methodType(void.class)).invoke();
        } catch (Throwable t) {
            // the class should always be made: say so, once a handler, and go the slower way
            System.out.println("[OPWGB/WARN] " + where + ": its handler " + owner + "." + name + desc
                    + " is called through a method handle (" + t + ")");
            return null;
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
