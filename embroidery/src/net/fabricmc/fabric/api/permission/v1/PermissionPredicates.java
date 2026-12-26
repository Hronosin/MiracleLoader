package net.fabricmc.fabric.api.permission.v1;

import io.github.hronosin.miracle.embroidery.Warrants;
import java.util.function.Predicate;
import net.minecraft.resources.Identifier;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.server.permissions.PermissionSetSupplier;

/**
 * Requirements for commands, as Fabric API's: asked of whoever holds permissions; anyone else
 * gets the fallback (false, the value given, or the vanilla level).
 */
public final class PermissionPredicates {

    private PermissionPredicates() {
    }

    public static <T extends PermissionContextOwner> Predicate<T> require(Identifier permission) {
        return new Warrants.CommandCheck<>(owner -> owner.checkPermission(permission, false), o -> false);
    }

    public static <T extends PermissionContextOwner> Predicate<T> require(Identifier permission, boolean fallback) {
        return new Warrants.CommandCheck<>(owner -> owner.checkPermission(permission, fallback), o -> fallback);
    }

    public static <T extends PermissionContextOwner> Predicate<T> require(Identifier permission, PermissionLevel level) {
        return new Warrants.CommandCheck<>(owner -> owner.checkPermission(permission, level), o -> o instanceof PermissionSetSupplier s
                && s.permissions().hasPermission(new Permission.HasCommandLevel(level)));
    }

    public static <T extends PermissionContextOwner> Predicate<T> require(PermissionNode<Boolean> node) {
        return new Warrants.CommandCheck<>(owner -> owner.checkPermission(node, false), o -> false);
    }

    public static <T extends PermissionContextOwner> Predicate<T> require(PermissionNode<Boolean> node, boolean fallback) {
        return new Warrants.CommandCheck<>(owner -> owner.checkPermission(node, fallback), o -> fallback);
    }

    public static <T extends PermissionContextOwner> Predicate<T> require(PermissionNode<Boolean> node, PermissionLevel level) {
        return new Warrants.CommandCheck<>(owner -> owner.checkPermission(node,
                owner.getPermissionContext().permissionLevel().isEqualOrHigherThan(level)), o -> o instanceof PermissionSetSupplier s
                && s.permissions().hasPermission(new Permission.HasCommandLevel(level)));
    }

    public static <T extends PermissionContextOwner> Predicate<T> custom(Predicate<PermissionContext> predicate, boolean fallback) {
        return new Warrants.CommandCheck<>(owner -> predicate.test(owner.getPermissionContext()), o -> fallback);
    }
}
