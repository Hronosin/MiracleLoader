package net.fabricmc.fabric.api.resource;

import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;

/** Miracle Embroidery's stand-in for Fabric API's (resource loader v0): how a built-in pack is turned on, as v1's {@link PackActivationType}. */
public enum ResourcePackActivationType {
    NORMAL(PackActivationType.NORMAL),
    DEFAULT_ENABLED(PackActivationType.DEFAULT_ENABLED),
    ALWAYS_ENABLED(PackActivationType.ALWAYS_ENABLED);

    final PackActivationType replacement;

    ResourcePackActivationType(PackActivationType replacement) {
        this.replacement = replacement;
    }

    public boolean isEnabledByDefault() {
        return this == DEFAULT_ENABLED || this == ALWAYS_ENABLED;
    }
}
