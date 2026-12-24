package net.fabricmc.fabric.api.event;

import io.github.hronosin.miracle.embroidery.Invokers;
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
    public static <T> Event<T> create(Class<T> type) {
        return create(type, Behavior.INVOKE_ALL);
    }

    /** An event whose invoker combines the listeners' answers as {@code behavior} says, exceptions passed on. */
    public static <T> Event<T> create(Class<T> type, Behavior behavior) {
        return create(type, behavior, ExceptionHandling.PROPAGATE);
    }

    public static <T> Event<T> create(Class<T> type, Behavior behavior, ExceptionHandling exceptions) {
        return createArrayBacked(type, invoker(type, behavior, exceptions));
    }

    /** An invoker factory for {@link #createArrayBacked(Class, Function)}, by behavior. */
    public static <T> Function<T[], T> invoker(Class<T> type, Behavior behavior) {
        return invoker(type, behavior, ExceptionHandling.PROPAGATE);
    }

    public static <T> Function<T[], T> invoker(Class<T> type, Behavior behavior, ExceptionHandling exceptions) {
        return Invokers.of(type, behavior, exceptions);
    }

    /** An invoker factory asking the listeners until one answers other than {@code pass} (by identity); else {@code pass}. */
    public static <T> Function<T[], T> invokerUntil(Class<T> type, Object pass) {
        return invokerUntil(type, pass, ExceptionHandling.PROPAGATE);
    }

    public static <T> Function<T[], T> invokerUntil(Class<T> type, Object pass, ExceptionHandling exceptions) {
        return Invokers.until(type, pass, exceptions);
    }

    public static <T> Function<T[], T> invokerUntil(Class<T> type, int pass) {
        return invokerUntil(type, pass, ExceptionHandling.PROPAGATE);
    }

    public static <T> Function<T[], T> invokerUntil(Class<T> type, int pass, ExceptionHandling exceptions) {
        return Invokers.until(type, Integer.valueOf(pass), exceptions);
    }

    public static <T> Function<T[], T> invokerUntil(Class<T> type, long pass) {
        return invokerUntil(type, pass, ExceptionHandling.PROPAGATE);
    }

    public static <T> Function<T[], T> invokerUntil(Class<T> type, long pass, ExceptionHandling exceptions) {
        return Invokers.until(type, Long.valueOf(pass), exceptions);
    }

    public static <T> Function<T[], T> invokerUntil(Class<T> type, float pass) {
        return invokerUntil(type, pass, ExceptionHandling.PROPAGATE);
    }

    public static <T> Function<T[], T> invokerUntil(Class<T> type, float pass, ExceptionHandling exceptions) {
        return Invokers.until(type, Float.valueOf(pass), exceptions);
    }

    public static <T> Function<T[], T> invokerUntil(Class<T> type, double pass) {
        return invokerUntil(type, pass, ExceptionHandling.PROPAGATE);
    }

    public static <T> Function<T[], T> invokerUntil(Class<T> type, double pass, ExceptionHandling exceptions) {
        return Invokers.until(type, Double.valueOf(pass), exceptions);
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

    /** How an invoker made by behavior combines the listeners' answers. */
    public enum Behavior {
        /** Every listener, returning nothing. */
        INVOKE_ALL,
        /** The first answer that isn't null; else null. */
        FIRST_NON_NULL,
        /** The listeners until one answers false: then false; else true. */
        STOP_ON_FALSE,
        /** The listeners until one answers true: then true; else false. */
        STOP_ON_TRUE,
        /** Every listener: true if all answered true. */
        ALL_TRUE,
        /** Every listener: true if any answered true. */
        ANY_TRUE,
        /** Every listener, each given what the one before returned, in the parameter of the return type. */
        CHAIN
    }

    /** What an invoker made by behavior does with a listener's exception (an Error is always passed on). */
    public enum ExceptionHandling {
        /** Passed on at once. */
        PROPAGATE,
        /** Skipped, as if the listener had passed. */
        SUPPRESS,
        /** Skipped, and logged. */
        SUPPRESS_AND_LOG,
        /** Skipped until the others are done, then thrown, later ones added as suppressed. */
        ADD_SUPPRESSED
    }
}
