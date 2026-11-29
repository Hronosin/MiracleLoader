package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.rgct.Rgct;

/** 1.21.11: the static lookup is LevelRenderer.getLightColor, on a BlockAndTintGetter. */
final class QuasarWiring {

    static void install(Rgct rgct) {
        if (!Mods.game().client()) {
            return;
        }
        rgct.target("net.minecraft.client.renderer.LevelRenderer").method("getLightColor",
                        "(Lnet/minecraft/client/renderer/LevelRenderer$BrightnessGetter;Lnet/minecraft/world/level/BlockAndTintGetter;"
                                + "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I")
                .interceptReturn(ctx -> {
                    int v = QuasarHooks.coords(ctx.returnValue(), ctx.arg(3));
                    if (v != -1) {
                        ctx.setReturnValue(v);
                    }
                });
        entities(rgct);
    }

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
}
