package net.fabricmc.fabric.api.item.v1;

/** Miracle Embroidery's stand-in for Fabric API's: where a block transformer came from. */
public enum ResourceSource {
    /** The game's own data. */
    VANILLA(true),
    /** A mod's data (a Miracle mod's, or a Fabric mod's through Embroidery). */
    MOD(true),
    /** A datapack's. */
    DATA_PACK(false);

    private final boolean builtIn;

    ResourceSource(boolean builtIn) {
        this.builtIn = builtIn;
    }

    /** Whether it came with the game or a mod, not a datapack. */
    public boolean isBuiltIn() {
        return builtIn;
    }
}
