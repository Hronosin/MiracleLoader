package com.llamalad7.mixinextras.injector.wrapoperation;

/**
 * OPWGB's stand-in for MixinExtras': the wrapped call, for a {@code @WrapOperation} handler to make
 * once, never, or with other values (RGCT's {@code original}).
 */
@FunctionalInterface
public interface Operation<R> {
    R call(Object... args);
}
