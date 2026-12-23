package net.fabricmc.fabric.api.event;

import io.github.hronosin.miracle.embroidery.Woven;
import net.minecraft.resources.Identifier;

import java.util.function.Function;

/** Miracle Embroidery's stand-in for Fabric API's: makes events. */
public final class EventFactory {

    private EventFactory() {
    }

    /**
     * An event whose invoker calls every listener, in order, and returns nothing (Fabric's
     * {@code INVOKE_ALL}, a listener's exception passed on): for listeners returning {@code void}.
     */
    @SuppressWarnings("unchecked")
    public static <T> Event<T> create(Class<T> type) {
        if (!type.isInterface()) {
            throw new IllegalArgumentException("EventFactory.create(" + type.getName() + "): an interface");
        }
        return createArrayBacked(type, listeners -> (T) java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return switch (method.getName()) {
                            case "equals" -> proxy == args[0];
                            case "hashCode" -> System.identityHashCode(proxy);
                            default -> "invoker of " + type.getName();
                        };
                    }
                    if (method.isDefault()) {
                        return java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args);
                    }
                    for (T listener : listeners) {
                        try {
                            method.invoke(listener, args);
                        } catch (java.lang.reflect.InvocationTargetException e) {
                            throw e.getCause();
                        }
                    }
                    return null;
                }));
    }

    /** An event whose invoker {@code invokerFactory} makes from the array of listeners. */
    public static <T> Event<T> createArrayBacked(Class<? super T> type, Function<T[], T> invokerFactory) {
        return new Woven<>(type, null, invokerFactory, new Identifier[]{Event.DEFAULT_PHASE});
    }

    /** {@link #createArrayBacked(Class, Function)}, with {@code emptyInvoker} while nobody listens. */
    public static <T> Event<T> createArrayBacked(Class<T> type, T emptyInvoker, Function<T[], T> invokerFactory) {
        return new Woven<>(type, emptyInvoker, invokerFactory, new Identifier[]{Event.DEFAULT_PHASE});
    }

    /** An event whose phases {@code defaultPhases} come in that order ({@link Event#DEFAULT_PHASE} among them). */
    public static <T> Event<T> createWithPhases(Class<? super T> type, Function<T[], T> invokerFactory, Identifier... defaultPhases) {
        boolean hasDefault = false;
        for (Identifier p : defaultPhases) {
            hasDefault |= p.equals(Event.DEFAULT_PHASE);
        }
        if (!hasDefault) {
            throw new IllegalArgumentException("The default phases must include Event.DEFAULT_PHASE");
        }
        return new Woven<>(type, null, invokerFactory, defaultPhases.clone());
    }

    public static String getHandlerName(Object handler) {
        return handler.getClass().getName();
    }

    public static boolean isProfilingEnabled() {
        return false;
    }

    /** Fabric rebuilds every invoker here; Embroidery's are rebuilt whenever a listener comes. */
    public static void invalidate() {
    }
}
