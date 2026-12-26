package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.permission.v1.PermissionContext;

/** Parse contexts' permission contexts: 26.4's (its fallback); before it the game has none. */
final class Parses {

    private Parses() {
    }

    static PermissionContext other(Object owner) {
        return null;
    }
}
