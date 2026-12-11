package net.fabricmc.loader.api.entrypoint;

import net.fabricmc.loader.api.ModContainer;

/** OPWGB's stand-in for Fabric's: one mod's entrypoint for a key, and the mod. */
public interface EntrypointContainer<T> {
    T getEntrypoint();

    ModContainer getProvider();

    default String getDefinition() {
        return "";
    }
}
