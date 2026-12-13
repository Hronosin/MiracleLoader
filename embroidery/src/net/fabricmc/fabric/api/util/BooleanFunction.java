package net.fabricmc.fabric.api.util;

/** Miracle Embroidery's stand-in for Fabric API's: a function of a boolean. */
@FunctionalInterface
public interface BooleanFunction<R> {
    R apply(boolean value);
}
