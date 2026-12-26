package net.fabricmc.fabric.api.permission.v1;

/** A permission context whose keys can be set (Fabric API's). */
public interface MutablePermissionContext extends PermissionContext {

    /** Sets {@code key}; null takes it away. */
    <T> MutablePermissionContext set(PermissionContext.Key<T> key, T value);
}
