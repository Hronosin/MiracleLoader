package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.rgct.Rgct;

/** 26.2: the water fog's color is an int (a Vector3fc since 26.3). */
final class Fountain {

    private Fountain() {
    }

    static void fog(Rgct rgct) {
        rgct.target("net.minecraft.client.renderer.fog.environment.WaterFogEnvironment")
                .method("getBaseColor", "(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/Camera;IF)I")
                .interceptReturn(ctx -> {
                    int rgb = Spring.fogColor(ctx.arg(0), ctx.arg(1));
                    if (rgb >= 0) {
                        ctx.setReturnValue(0xFF000000 | rgb);
                    }
                });
    }

}
