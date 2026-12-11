package net.fabricmc.loader.api.entrypoint;

/** OPWGB's stand-in for Fabric's: run before the mods' main entrypoints, as early as OPWGB can. */
@FunctionalInterface
public interface PreLaunchEntrypoint {
    void onPreLaunch();
}
