package test.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.Event;

/** The mod's entrypoint, Fabric's way; it names a Fabric API class, so Miracle Embroidery is wanted. */
public final class FixtureMod implements ModInitializer {
    static Event<Runnable> event;

    @Override
    public void onInitialize() {
        if (event != null) {
            event.register(() -> { });
        }
    }
}
