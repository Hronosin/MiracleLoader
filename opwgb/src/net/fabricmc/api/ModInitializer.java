package net.fabricmc.api;

/** OPWGB's stand-in for Fabric's: a translated mod's "main" entrypoint, run when the mods launch. */
@FunctionalInterface
public interface ModInitializer {
    void onInitialize();
}
