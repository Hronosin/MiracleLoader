package io.github.hronosin.miracle.horizon;

import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.server.permissions.PermissionCheck;

/** 26.4: the permission levels moved from Commands to CommandPermissionLevels. */
final class Telescope {

    static PermissionCheck gamemasters() {
        return CommandPermissionLevels.LEVEL_GAMEMASTERS;
    }
}
