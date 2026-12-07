package net.fabricmc.api;

/** A stand-in with the real one's name and shape, for compiling OPWGB's test mods; not Fabric's code. */
public interface ModInitializer {
    void onInitialize();
}
