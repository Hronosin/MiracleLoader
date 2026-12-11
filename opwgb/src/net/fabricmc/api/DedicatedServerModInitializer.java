package net.fabricmc.api;

/** OPWGB's stand-in for Fabric's: a translated mod's "server" entrypoint, run on a dedicated server only. */
@FunctionalInterface
public interface DedicatedServerModInitializer {
    void onInitializeServer();
}
