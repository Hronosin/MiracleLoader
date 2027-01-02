package net.fabricmc.fabric.api.loot.v3;

/** Miracle Embroidery's stand-in for Fabric API's: where a loot table came from. */
public enum LootTableSource {
    /** The game's own data. */
    VANILLA(true),
    /** A mod's built-in data. */
    MOD(true),
    /** A data pack's (not built in). */
    DATA_PACK(false),
    /** Replaced by a {@code LootTableEvents.REPLACE} listener. */
    REPLACED(true);

    private final boolean builtin;

    LootTableSource(boolean builtin) {
        this.builtin = builtin;
    }

    /** Whether it comes with the game or a mod (anything but a data pack). */
    public boolean isBuiltin() {
        return builtin;
    }
}
