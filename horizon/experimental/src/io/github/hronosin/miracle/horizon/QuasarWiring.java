package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.rgct.Rgct;

/**
 * Quasar's hooks, registered in transform(): the game's two lookups of light for drawing, and
 * nothing else. Blocks, fluids, block entities, particles and weather ask one static method for
 * packed light coordinates; entities ask their renderer for their block light. Both are only
 * looked at on the way out, and made brighter where a light of Quasar's is.
 */
final class QuasarWiring {

    private QuasarWiring() {
    }

    static void install(Rgct rgct) {
        Mods.Game game = Mods.game();
        if (!game.client()) {
            return;
        }
        if (Wormhole.compare(game.version(), "26.2") >= 0) {
            rgct.target(only("net.minecraft.util.LightCoordsUtil")).method(only("getLightCoords"), only(
                    "(Lnet/minecraft/util/LightCoordsUtil$BrightnessGetter;Lnet/minecraft/world/level/BlockAndLightGetter;"
                            + "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I"))
                    .interceptReturn(ctx -> {
                        int v = QuasarHooks.coords(ctx.returnValue(), ctx.arg(3));
                        if (v != -1) {
                            ctx.setReturnValue(v);
                        }
                    });
        } else {
            rgct.target("net.minecraft.client.renderer.LevelRenderer").method(only("getLightCoords"), only(
                    "(Lnet/minecraft/client/renderer/LevelRenderer$BrightnessGetter;Lnet/minecraft/world/level/BlockAndLightGetter;"
                            + "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I"))
                    .interceptReturn(ctx -> {
                        int v = QuasarHooks.coords(ctx.returnValue(), ctx.arg(3));
                        if (v != -1) {
                            ctx.setReturnValue(v);
                        }
                    });
        }
        entities(rgct);
    }

    /** Every version alike. */
    static void entities(Rgct rgct) {
        rgct.target("net.minecraft.client.renderer.entity.EntityRenderer")
                .method("getBlockLightLevel", "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/core/BlockPos;)I")
                .interceptReturn(ctx -> {
                    int v = QuasarHooks.level(ctx.returnValue(), ctx.arg(1));
                    if (v != -1) {
                        ctx.setReturnValue(v);
                    }
                });
    }

    /** A name not every version has: passed through, out of baking's sight. */
    static String only(String name) {
        return new StringBuilder(name).toString();
    }
}
