package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.client.particle.ParticleResources;

/**
 * 26.4: built-in registries are filled and frozen by a BuiltinRegistryBuilder (the game's, and the
 * client's own); particle providers are a client registry, filled by ParticleResources.bootstrap.
 */
final class HawkingTypes {

    static native void register();

    static void onFreeze(Rgct rgct) {
        rgct.target("net.minecraft.core.registries.BuiltinRegistryBuilder").method("freeze", "()V")
                .atHead(self -> {
                    if (Builders.isGames(self)) {
                        register();
                    }
                });
    }

    static void onProviders(Rgct rgct) {
        rgct.target("net.minecraft.client.particle.ParticleResources")
                .method("bootstrap", "(Lnet/minecraft/core/WritableRegistry;)V")
                .interceptReturn(ctx -> HawkingClient.providersVia(ParticleResources.class, null, ctx.arg(0)));
    }
}
