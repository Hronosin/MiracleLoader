package net.fabricmc.api;

/** OPWGB's stand-in for Fabric's: a translated mod's "client" entrypoint, run on the client only. */
@FunctionalInterface
public interface ClientModInitializer {
    void onInitializeClient();
}
