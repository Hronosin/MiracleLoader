package com.llamalad7.mixinextras.sugar.ref;

/** MixinExtras' {@code LocalRef}, stood in for by OPWGB: a local of the method a handler reads and sets. */
public interface LocalRef<T> {
    T get();

    void set(T value);
}
