package net.fabricmc.fabric.api.permission.v1;

import com.mojang.serialization.Codec;
import io.github.hronosin.miracle.embroidery.Warrants;
import java.util.Objects;
import java.util.function.Predicate;
import net.minecraft.resources.Identifier;

/** A permission, and the type of its value, as Fabric API's. */
public interface PermissionNode<T> {

    static PermissionNode<Boolean> of(Identifier key) {
        Objects.requireNonNull(key, "key can't be null!");
        return new Warrants.Node<>(key, Codec.BOOL, Warrants.BOOLEAN);
    }

    static PermissionNode<Boolean> of(String namespace, String path) {
        Objects.requireNonNull(namespace, "namespace can't be null!");
        Objects.requireNonNull(path, "path can't be null!");
        return of(Identifier.fromNamespaceAndPath(namespace, path));
    }

    static PermissionNode<Integer> ofInteger(Identifier key) {
        Objects.requireNonNull(key, "key can't be null!");
        return new Warrants.Node<>(key, Codec.INT, Warrants.INTEGER);
    }

    static PermissionNode<Integer> ofInteger(String namespace, String path) {
        Objects.requireNonNull(namespace, "namespace can't be null!");
        Objects.requireNonNull(path, "path can't be null!");
        return ofInteger(Identifier.fromNamespaceAndPath(namespace, path));
    }

    static PermissionNode<String> ofString(Identifier key) {
        Objects.requireNonNull(key, "key can't be null!");
        return new Warrants.Node<>(key, Codec.STRING, Warrants.STRING);
    }

    static PermissionNode<String> ofString(String namespace, String path) {
        Objects.requireNonNull(namespace, "namespace can't be null!");
        Objects.requireNonNull(path, "path can't be null!");
        return ofString(Identifier.fromNamespaceAndPath(namespace, path));
    }

    static <T> PermissionNode<T> ofCustom(Identifier key, Codec<T> codec, Class<T> checkedClass) {
        Objects.requireNonNull(key, "key can't be null!");
        return new Warrants.Node<>(key, codec, o -> checkedClass.isAssignableFrom(o.getClass()));
    }

    static <T> PermissionNode<T> ofCustom(String namespace, String path, Codec<T> codec, Class<T> checkedClass) {
        Objects.requireNonNull(namespace, "namespace can't be null!");
        Objects.requireNonNull(path, "path can't be null!");
        Objects.requireNonNull(codec, "codec can't be null!");
        Objects.requireNonNull(checkedClass, "checkedClass can't be null!");
        return ofCustom(Identifier.fromNamespaceAndPath(namespace, path), codec, checkedClass);
    }

    static <T> PermissionNode<T> ofCustom(Identifier key, Codec<T> codec, Predicate<Object> castValidator) {
        Objects.requireNonNull(key, "key can't be null!");
        Objects.requireNonNull(codec, "codec can't be null!");
        Objects.requireNonNull(castValidator, "castValidator can't be null!");
        return new Warrants.Node<>(key, codec, castValidator);
    }

    static <T> PermissionNode<T> ofCustom(String namespace, String path, Codec<T> codec, Predicate<Object> castValidator) {
        Objects.requireNonNull(namespace, "namespace can't be null!");
        Objects.requireNonNull(path, "path can't be null!");
        return ofCustom(Identifier.fromNamespaceAndPath(namespace, path), codec, castValidator);
    }

    /** {@code value} as this node's type: null stays null, anything else not of it is refused. */
    T cast(Object value);

    Identifier key();

    Codec<T> codec();
}
