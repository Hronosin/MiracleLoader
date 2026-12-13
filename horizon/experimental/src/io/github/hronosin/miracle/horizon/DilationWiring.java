package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;

/**
 * Dilation's hooks, registered in transform(), on the server's side of every game (the
 * singleplayer one too): entities' ticks, block entities' ticks and random block ticks. Each
 * looks at one boolean and goes on its way while there's no bubble anywhere.
 */
final class DilationWiring {

    private DilationWiring() {
    }

    static void install(Rgct rgct) {
        rgct.target("net.minecraft.server.level.ServerLevel")
                .method("tickNonPassenger", "(Lnet/minecraft/world/entity/Entity;)V")
                .interceptHead(ctx -> {
                    if (Dilation.any && !DilationHooks.again && DilationHooks.entity(ctx.self(), ctx.arg(0))) {
                        ctx.cancel();
                    }
                });
        rgct.target("net.minecraft.world.level.Level")
                .method("tickBlockEntities", "()V")
                .interceptHead(ctx -> DilationHooks.blockEntitiesOf(ctx.self()))
                .interceptReturn(ctx -> DilationHooks.blockEntitiesOf(null))
                .wrapVoid(Rgct.call("net.minecraft.world.level.block.entity.TickingBlockEntity", "tick", "()V"),
                        (Object ticker, Redirect.Do1<Object> original) -> DilationHooks.blockEntity(ticker, original));
        rgct.target("net.minecraft.server.level.ServerLevel")
                .method("tickChunk", "(Lnet/minecraft/world/level/chunk/LevelChunk;I)V")
                .wrapVoid(Rgct.call("net.minecraft.world.level.block.state.BlockState", "randomTick",
                                "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"),
                        (Object state, Object level, Object pos, Object random, Redirect.Do4<Object, Object, Object, Object> original) ->
                                DilationHooks.randomTick(state, level, pos, random, original));
    }
}
