package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.event.EventFactory;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.Objects;
import java.util.function.Function;

/**
 * The invokers {@link EventFactory} makes by behavior: one proxy over the listeners' interface,
 * calling them in order and combining what they answer as Fabric's do. Refusals are checked when
 * the invoker factory is made, in Fabric's words.
 */
public final class Invokers {

    /** How the listeners' answers combine. */
    private enum Mode { VOID, SHORT_CIRCUIT, ALL_MATCH, ANY_MATCH, CHAIN }

    private Invokers() {
    }

    public static <T> Function<T[], T> of(Class<T> type, EventFactory.Behavior behavior, EventFactory.ExceptionHandling exceptions) {
        Objects.requireNonNull(behavior, "Tried to create an invoker factory with a null behavior!");
        return switch (behavior) {
            case INVOKE_ALL -> make(type, Mode.VOID, null, exceptions);
            case FIRST_NON_NULL -> make(type, Mode.SHORT_CIRCUIT, null, exceptions);
            case STOP_ON_FALSE -> make(type, Mode.SHORT_CIRCUIT, Boolean.TRUE, exceptions);
            case STOP_ON_TRUE -> make(type, Mode.SHORT_CIRCUIT, Boolean.FALSE, exceptions);
            case ALL_TRUE -> make(type, Mode.ALL_MATCH, null, exceptions);
            case ANY_TRUE -> make(type, Mode.ANY_MATCH, null, exceptions);
            case CHAIN -> make(type, Mode.CHAIN, null, exceptions);
        };
    }

    /** Listeners asked until one answers other than {@code pass}; {@code pass} if none does. */
    public static <T> Function<T[], T> until(Class<T> type, Object pass, EventFactory.ExceptionHandling exceptions) {
        Function<T[], T> f = make(type, Mode.SHORT_CIRCUIT, pass, exceptions);
        Method m = single(type);
        if (m.getReturnType() == boolean.class) {
            io.github.hronosin.miracle.Log.warn("Miracle Embroidery: " + type.getName() + "." + m.getName()
                    + " returns boolean: instead of invokerUntil, use Behavior.STOP_ON_FALSE or Behavior.STOP_ON_TRUE"
                    + " with EventFactory.create or EventFactory.invoke");
        }
        return f;
    }

    private static Method single(Class<?> type) {
        if (!type.isInterface()) {
            throw new IllegalArgumentException(type.getName() + " is not an interface");
        }
        Method found = null;
        for (Method m : type.getMethods()) {
            if (Modifier.isAbstract(m.getModifiers())) {
                if (found != null) {
                    throw new IllegalArgumentException(type.getName() + " has more than one abstract method, write the invoker factory by hand");
                }
                found = m;
            }
        }
        if (found == null) {
            throw new IllegalArgumentException(type.getName() + " has no abstract method");
        }
        return found;
    }

    @SuppressWarnings("unchecked")
    private static <T> Function<T[], T> make(Class<T> type, Mode mode, Object pass, EventFactory.ExceptionHandling exceptions) {
        Objects.requireNonNull(type, "Tried to create an invoker factory for a null listener type!");
        Objects.requireNonNull(exceptions, "Tried to create an invoker factory with a null exception handling!");
        Method method = single(type);
        Class<?> r = method.getReturnType();
        String named = type.getName() + "." + method.getName();
        int threaded = -1;
        switch (mode) {
            case VOID -> {
                if (r != void.class) {
                    throw new IllegalArgumentException(named + " returns " + r.getName() + ", but INVOKE_ALL needs void");
                }
            }
            case ALL_MATCH, ANY_MATCH -> {
                if (r != boolean.class) {
                    throw new IllegalArgumentException(named + " returns " + r.getName() + ", but "
                            + (mode == Mode.ALL_MATCH ? "ALL_TRUE" : "ANY_TRUE") + " needs boolean");
                }
            }
            case CHAIN -> {
                Class<?>[] ps = method.getParameterTypes();
                for (int i = 0; i < ps.length; i++) {
                    if (ps[i] == r) {
                        if (threaded >= 0) {
                            throw new IllegalArgumentException(named + " has several parameters of its return type " + r.getName()
                                    + ", so CHAIN cannot tell which one receives the result of the previous listener");
                        }
                        threaded = i;
                    }
                }
                if (threaded < 0) {
                    throw new IllegalArgumentException(named + " needs a parameter of its return type " + r.getName() + " for CHAIN");
                }
            }
            case SHORT_CIRCUIT -> {
                if (r == void.class) {
                    throw new IllegalArgumentException(named + " returns void, but the pass value is "
                            + (pass == null ? "null" : "a " + pass.getClass().getName()));
                }
                if (r == boolean.class && !(pass instanceof Boolean)) {
                    throw new IllegalArgumentException(named + " returns boolean: use Behavior.STOP_ON_FALSE or Behavior.STOP_ON_TRUE");
                }
                if (r.isPrimitive() && r != boolean.class) {
                    boolean same = r == int.class && pass instanceof Integer || r == long.class && pass instanceof Long
                            || r == float.class && pass instanceof Float || r == double.class && pass instanceof Double;
                    if (!same) {
                        throw new IllegalArgumentException(named + " returns " + r.getName() + ", but the pass value is "
                                + (pass == null ? "null" : "a " + pass.getClass().getName())
                                + ": only int, long, float and double pass values of the same type are supported");
                    }
                } else if (!r.isPrimitive() && pass != null && !r.isInstance(pass)) {
                    throw new IllegalArgumentException(named + " returns " + r.getName() + ", but the pass value is a " + pass.getClass().getName());
                }
            }
        }
        int chained = threaded;
        return listeners -> (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler(type, method, mode, pass, chained, exceptions, listeners.clone()));
    }

    private static InvocationHandler handler(Class<?> type, Method method, Mode mode, Object pass, int threaded,
                                             EventFactory.ExceptionHandling exceptions, Object[] listeners) {
        boolean primitive = method.getReturnType().isPrimitive();
        return (proxy, m, args) -> {
            if (m.getDeclaringClass() == Object.class) {
                return switch (m.getName()) {
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> "invoker of " + type.getName();
                };
            }
            if (!m.equals(method)) {
                return InvocationHandler.invokeDefault(proxy, m, args);
            }
            Object[] a = args == null ? new Object[0] : args.clone();
            Throwable pending = null;
            boolean all = true;
            boolean any = false;
            for (Object l : listeners) {
                Object got;
                try {
                    got = method.invoke(l, a);
                } catch (InvocationTargetException e) {
                    Throwable t = e.getCause();
                    if (!(t instanceof Exception) || exceptions == EventFactory.ExceptionHandling.PROPAGATE) {
                        if (pending != null) {
                            t.addSuppressed(pending);
                        }
                        throw t;
                    }
                    switch (exceptions) {
                        case SUPPRESS_AND_LOG -> io.github.hronosin.miracle.Log.warn("A listener of " + type.getName()
                                + " threw an exception, skipping it: " + t);
                        case ADD_SUPPRESSED -> {
                            if (pending == null) {
                                pending = t;
                            } else {
                                pending.addSuppressed(t);
                            }
                        }
                        default -> {
                        }
                    }
                    continue;
                }
                switch (mode) {
                    case SHORT_CIRCUIT -> {
                        if (!passes(got, pass, primitive)) {
                            if (pending != null) {
                                throw pending;
                            }
                            return got;
                        }
                    }
                    case ALL_MATCH -> all &= (Boolean) got;
                    case ANY_MATCH -> any |= (Boolean) got;
                    case CHAIN -> a[threaded] = got;
                    default -> {
                    }
                }
            }
            if (pending != null) {
                throw pending;
            }
            return switch (mode) {
                case VOID -> null;
                case SHORT_CIRCUIT -> pass;
                case ALL_MATCH -> all;
                case ANY_MATCH -> any;
                case CHAIN -> a[threaded];
            };
        };
    }

    /** As Fabric compares: primitives by value (as the JVM's ==: NaN never passes, -0.0 is 0.0), references by identity. */
    private static boolean passes(Object got, Object pass, boolean primitive) {
        if (!primitive) {
            return got == pass;
        }
        return switch (pass) {
            case Float f -> (Float) got == f.floatValue();
            case Double d -> (Double) got == d.doubleValue();
            default -> pass.equals(got);
        };
    }
}
