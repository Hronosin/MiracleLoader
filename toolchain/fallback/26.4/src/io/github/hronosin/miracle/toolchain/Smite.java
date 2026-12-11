package io.github.hronosin.miracle.toolchain;

import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.server.permissions.PermissionCheck;

/** 26.4: the permission levels moved from Commands to CommandPermissionLevels. */
final class Smite {

    static PermissionCheck owners() {
        return CommandPermissionLevels.LEVEL_OWNERS;
    }
}
