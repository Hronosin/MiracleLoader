package net.fabricmc.fabric.api.event;

import net.minecraft.resources.Identifier;

/**
 * Miracle Embroidery's stand-in for Fabric API's: something that happens, its listeners, and the
 * invoker that calls them all. Made by {@link EventFactory}.
 */
public abstract class Event<T> {

    /** The phase listeners go into unless they say otherwise. */
    public static final Identifier DEFAULT_PHASE = Identifier.fromNamespaceAndPath("fabric", "default");

    protected volatile T invoker;

    /** What calls every listener, in phase order, then in the order they came. */
    public final T invoker() {
        return invoker;
    }

    public abstract void register(T listener);

    public void register(Identifier phase, T listener) {
        register(listener);
    }

    public void addPhaseOrdering(Identifier firstPhase, Identifier secondPhase) {
    }
}
