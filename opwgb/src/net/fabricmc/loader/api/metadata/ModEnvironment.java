package net.fabricmc.loader.api.metadata;

import net.fabricmc.api.EnvType;

/** OPWGB's stand-in for Fabric's: where a mod runs. */
public enum ModEnvironment {
    CLIENT, SERVER, UNIVERSAL;

    public boolean matches(EnvType type) {
        return switch (this) {
            case CLIENT -> type == EnvType.CLIENT;
            case SERVER -> type == EnvType.SERVER;
            case UNIVERSAL -> true;
        };
    }
}
