package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import net.minecraft.core.dispenser.DispenseBehaviorIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntityType;

import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * 26.4: built-in registries are filled and frozen by a BuiltinRegistryBuilder (one for the game's,
 * one for the client's own); renderers are client registries, filled by bootstrap(registry);
 * a spawn egg is an item that spawns and is dispensed as one.
 */
public final class Creation {

    static native void create();

    static native java.util.List<Spring> springs();

    static native void enlistBeings(Function<EntityType<?>, EntityRendererProvider<?>> theirs,
                                    BiConsumer<EntityType<?>, EntityRendererProvider<?>> add);

    static Item.Properties eggOf(Item.Properties p, EntityType<?> type) {
        return p.spawns(type).dispensed(DispenseBehaviorIds.SPAWN_EGG);
    }

    static void onFreeze(Rgct rgct) {
        rgct.target("net.minecraft.core.registries.BuiltinRegistryBuilder")
                .method("freeze", "()V")
                .atHead(self -> {
                    if (Builders.isGames(self)) {
                        create();
                    }
                });
    }

    static void afterFreeze(Rgct rgct, Runnable then) {
        rgct.target("net.minecraft.core.registries.BuiltinRegistryBuilder")
                .method("freeze", "()V")
                .atReturn(self -> {
                    if (Builders.isGames(self)) {
                        then.run();
                    }
                });
    }

    @SuppressWarnings("unchecked")
    static void onRenderers(Rgct rgct) {
        rgct.target("net.minecraft.client.renderer.entity.EntityRenderers")
                .method("bootstrap", "(Lnet/minecraft/core/WritableRegistry;)V")
                .interceptReturn(ctx -> {
                    WritableRegistry<EntityRendererProvider<?>> r = (WritableRegistry<EntityRendererProvider<?>>) ctx.arg(0);
                    enlistBeings(t -> r.getValue(Builders.keyOf(r, BuiltInRegistries.ENTITY_TYPE.getKey(t))),
                            (t, p) -> Registry.register(r, Builders.keyOf(r, BuiltInRegistries.ENTITY_TYPE.getKey(t)), p));
                });
    }

    @SuppressWarnings("unchecked")
    static void onShrineLooks(Rgct rgct) {
        rgct.target("net.minecraft.client.renderer.blockentity.BlockEntityRenderers")
                .method("bootstrap", "(Lnet/minecraft/core/WritableRegistry;)V")
                .interceptReturn(ctx -> {
                    WritableRegistry<BlockEntityRendererProvider<?, ?>> r = (WritableRegistry<BlockEntityRendererProvider<?, ?>>) ctx.arg(0);
                    Iconostasis.enlistInto(
                            (BlockEntityType<?> t) -> r.containsKey(Builders.keyOf(r, BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(t))),
                            (t, p) -> Registry.register(r, Builders.keyOf(r, BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(t)), p));
                });
    }

}
