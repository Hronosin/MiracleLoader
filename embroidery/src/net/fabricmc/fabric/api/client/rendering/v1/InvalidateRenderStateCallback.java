package net.fabricmc.fabric.api.client.rendering.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;

/** Miracle Embroidery's stand-in for Fabric API's: the world's drawn chunks are thrown away, to be built again (F3+A, a resource reload). */
@FunctionalInterface
public interface InvalidateRenderStateCallback {
    Event<InvalidateRenderStateCallback> EVENT = EventFactory.createArrayBacked(InvalidateRenderStateCallback.class,
            callbacks -> () -> {
                for (InvalidateRenderStateCallback c : callbacks) {
                    c.onInvalidate();
                }
            });

    void onInvalidate();
}
