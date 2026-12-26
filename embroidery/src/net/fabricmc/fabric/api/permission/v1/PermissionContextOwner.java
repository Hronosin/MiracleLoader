package net.fabricmc.fabric.api.permission.v1;

import io.github.hronosin.miracle.embroidery.Warrants;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.PermissionLevel;

/**
 * Whoever may hold permissions, as Fabric API's: entities, command sources and (26.4) parse
 * contexts implement it (Embroidery makes them). Each check asks {@link PermissionEvents#ON_REQUEST};
 * with no permissions mod answering, the default given is the answer, as under Fabric with none.
 */
public interface PermissionContextOwner {

    /** This one's context: an entity's, a command source's, a parse context's. */
    default PermissionContext getPermissionContext() {
        return Warrants.contextOf(this);
    }

    default TriState checkPermission(Identifier permission) {
        Boolean value = checkPermission(PermissionNode.of(permission));
        return TriState.of(value);
    }

    default boolean checkPermission(Identifier permission, boolean fallback) {
        Boolean value = checkPermission(PermissionNode.of(permission));
        return value != null ? value : fallback;
    }

    /** Whether this has {@code permission}; nobody answering, whether its level is {@code level} or above. */
    default boolean checkPermission(Identifier permission, PermissionLevel level) {
        PermissionLevel own = getPermissionContext().permissionLevel();
        return checkPermission(PermissionNode.of(permission), own.isEqualOrHigherThan(level));
    }

    default <T> T checkPermission(PermissionNode<T> node) {
        return checkPermission(node, null);
    }

    default <T> T checkPermission(PermissionNode<T> node, T fallback) {
        T value = PermissionEvents.ON_REQUEST.invoker().handlePermissionRequest(getPermissionContext(), node);
        return value != null ? value : fallback;
    }
}
