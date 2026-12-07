package com.llamalad7.mixinextras.injector.wrapoperation;

/** A stand-in with the real one's name and shape, for compiling OPWGB's test mods; not MixinExtras' code. */
@FunctionalInterface
public interface Operation<R> {
    R call(Object... args);
}
