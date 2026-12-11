package io.github.hronosin.miracle.horizon;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.BuiltinRegistryBuilder;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/** 26.4 only: which BuiltinRegistryBuilder is the game's. */
final class Builders {

    private static volatile Object games;

    private Builders() {
    }

    /** Whether this builder fills the game's registries (BuiltInRegistries), not the client's own. */
    static boolean isGames(Object builder) {
        Object g = games;
        if (g == null) {
            try {
                VarHandle h = MethodHandles.privateLookupIn(BuiltInRegistries.class, MethodHandles.lookup())
                        .findStaticVarHandle(BuiltInRegistries.class, "BUILDER", BuiltinRegistryBuilder.class);
                games = g = h.get();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Event Horizon: BuiltInRegistries has no BUILDER in this version", e);
            }
        }
        return builder == g;
    }
}
