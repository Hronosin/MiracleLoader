package net.fabricmc.fabric.api.item.v1;

/** Miracle Embroidery's stand-in for Fabric API's (the older name of {@link ResourceSource}): where an enchantment came from. */
public enum EnchantmentSource {
    VANILLA(true),
    MOD(true),
    DATA_PACK(false);

    private final boolean builtin;

    EnchantmentSource(boolean builtin) {
        this.builtin = builtin;
    }

    public boolean isBuiltin() {
        return builtin;
    }

    public ResourceSource toResourceSource() {
        return switch (this) {
            case VANILLA -> ResourceSource.VANILLA;
            case MOD -> ResourceSource.MOD;
            case DATA_PACK -> ResourceSource.DATA_PACK;
        };
    }

    public static EnchantmentSource fromResourceSource(ResourceSource source) {
        return switch (source) {
            case VANILLA -> VANILLA;
            case MOD -> MOD;
            case DATA_PACK -> DATA_PACK;
        };
    }
}
