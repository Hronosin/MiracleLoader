package net.fabricmc.fabric.api.permission.v1;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.entity.player.Player;

/**
 * Fabric API's permission checks on whoever may hold permissions (an entity, a command source;
 * Embroidery makes them implement it). Without a permissions mod to ask, as under Fabric with none,
 * each node answers its default: the vanilla level, or the value given. Permission nodes, contexts
 * and their events aren't stitched yet.
 */
public interface PermissionContextOwner {

    /** Whether this has {@code node}; with nobody to ask, whether it has {@code level}, as vanilla says. */
    default boolean checkPermission(Identifier node, PermissionLevel level) {
        PermissionSet set = switch (this) {
            case Player p -> p.permissions();
            case CommandSourceStack s -> s.permissions();
            default -> PermissionSet.NO_PERMISSIONS;
        };
        return level == PermissionLevel.ALL || set.hasPermission(new Permission.HasCommandLevel(level));
    }

    /** Whether this has {@code node}; with nobody to ask, {@code fallback}. */
    default boolean checkPermission(Identifier node, boolean fallback) {
        return fallback;
    }
}
