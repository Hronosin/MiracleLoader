package net.fabricmc.loader.api.metadata;

import net.fabricmc.loader.api.Version;

import java.util.Map;

/** OPWGB's stand-in for Fabric's: what a mod says about itself. */
public interface ModMetadata {
    String getType();

    String getId();

    Version getVersion();

    String getName();

    String getDescription();

    Map<String, CustomValue> getCustomValues();

    default boolean containsCustomValue(String key) {
        return getCustomValues().containsKey(key);
    }

    default CustomValue getCustomValue(String key) {
        return getCustomValues().get(key);
    }
}
