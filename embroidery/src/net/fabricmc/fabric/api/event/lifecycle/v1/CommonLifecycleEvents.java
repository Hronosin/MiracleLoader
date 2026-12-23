package net.fabricmc.fabric.api.event.lifecycle.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.RegistryAccess;

/** Miracle Embroidery's stand-in for Fabric API's: what both sides go through. */
public final class CommonLifecycleEvents {

    /**
     * Tags are loaded and bound: on a server as its datapacks load or reload ({@code client}
     * false), on a client as the server sends them ({@code client} true).
     */
    public static final Event<TagsLoaded> TAGS_LOADED = EventFactory.create(TagsLoaded.class);

    private CommonLifecycleEvents() {
    }

    @FunctionalInterface
    public interface TagsLoaded {
        void onTagsLoaded(RegistryAccess registries, boolean client);
    }
}
