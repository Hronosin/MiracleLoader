package net.fabricmc.fabric.api.resource.v1.pack;

/** Miracle Embroidery's stand-in for Fabric API's: whether a mod's built-in pack is on, and whether a player can turn it off. */
public enum PackActivationType {
    /** Off until a player turns it on. */
    NORMAL,
    /** On until a player turns it off. */
    DEFAULT_ENABLED,
    /** Always on. */
    ALWAYS_ENABLED;

    public boolean isEnabledByDefault() {
        return this != NORMAL;
    }
}
