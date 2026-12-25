package io.github.hronosin.miracle.toolchain;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.BuiltinRegistryBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/** 26.4 only: which BuiltinRegistryBuilder is the game's, and keys in client registries. */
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
                throw new IllegalStateException("MiracleToolChain: BuiltInRegistries has no BUILDER in this version", e);
            }
        }
        return builder == g;
    }

    /** A client registry's key for a game object's id (an entity type's renderer is keyed by the type's id). */
    static <T> ResourceKey<T> keyOf(Registry<T> registry, Identifier id) {
        return ResourceKey.create(registry.key(), id);
    }

    /** Our shrines' renderers join the client's registry of them (Creation.onShrineLooks). */
    @SuppressWarnings("unchecked")
    static void enlistShrineLooks(Object registry) {
        net.minecraft.core.WritableRegistry<net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider<?, ?>> r =
                (net.minecraft.core.WritableRegistry<net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider<?, ?>>) registry;
        Iconostasis.enlistInto(
                (net.minecraft.world.level.block.entity.BlockEntityType<?> t) -> r.containsKey(keyOf(r, BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(t))),
                (t, p) -> Registry.register(r, keyOf(r, BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(t)), p));
    }

    /** Our beings' renderers join the client's registry of them (Creation.onRenderers). */
    @SuppressWarnings("unchecked")
    static void enlistBeings(Object registry) {
        net.minecraft.core.WritableRegistry<net.minecraft.client.renderer.entity.EntityRendererProvider<?>> r =
                (net.minecraft.core.WritableRegistry<net.minecraft.client.renderer.entity.EntityRendererProvider<?>>) registry;
        Creation.enlistBeings(t -> r.getValue(keyOf(r, BuiltInRegistries.ENTITY_TYPE.getKey(t))),
                (t, p) -> Registry.register(r, keyOf(r, BuiltInRegistries.ENTITY_TYPE.getKey(t)), p));
    }
}
