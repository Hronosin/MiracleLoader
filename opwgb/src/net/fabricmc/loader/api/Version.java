package net.fabricmc.loader.api;

/** OPWGB's stand-in for Fabric's: a version, as the mod wrote it. */
public interface Version extends Comparable<Version> {
    String getFriendlyString();
}
