package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;

/**
 * How a {@link Jet} looks: the game's own fluid drawing, upside down. A jet's surface is at the
 * bottom of a block, where the game draws a fluid's at the top; so while the game draws a jet,
 * up is down for it: it looks below for what it'd look for above (the neighbor that makes a
 * column, the one that hides the surface), lights the surface as a top and the bottom as a
 * bottom, and every corner it makes is mirrored in the block's middle, each face's corners
 * turned the other way round so the face still looks out. Registered in transform(), on clients.
 */
final class JetLooks {

    static final String RENDERER = "net.minecraft.client.renderer.block.FluidRenderer";
    static final String TESSELATE = "(Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/client/renderer/block/FluidRenderer$Output;Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/world/level/material/FluidState;)V";
    static final String HEIGHT = "(Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/world/level/material/Fluid;"
            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/world/level/material/FluidState;)F";
    static final String POS = "net.minecraft.core.BlockPos";
    static final String POS_DESC = "()Lnet/minecraft/core/BlockPos;";
    static final String LIGHTING = "net.minecraft.world.level.CardinalLighting";

    private JetLooks() {
    }

    static void install(Rgct rgct) {
        Rgct.MethodTarget tesselate = rgct.target(RENDERER).method("tesselate", TESSELATE)
                .interceptHead(ctx -> JetHooks.begin(ctx.arg(1), ctx.arg(4)))
                .interceptReturn(ctx -> JetHooks.end());
        upsideDown(rgct, tesselate, HEIGHT);
        tesselate.wrap(Rgct.call(LIGHTING, "up", "()F"),
                (Object lighting, Redirect.Call1<Object, Object> original) -> JetHooks.light(lighting, original, true));
        tesselate.wrap(Rgct.call(LIGHTING, "down", "()F"),
                (Object lighting, Redirect.Call1<Object, Object> original) -> JetHooks.light(lighting, original, false));
        // every corner the game makes for a fluid comes through here (since 26.1, until 26.4)
        rgct.target(RENDERER).method("vertex", "(Lcom/mojang/blaze3d/vertex/VertexConsumer;FFFIFFI)V")
                .interceptHead(ctx -> {
                    if (JetHooks.mirroring()) {
                        ctx.cancel();
                        JetHooks.corner(ctx.self(), ctx.arg(0), new Object[]{ctx.arg(1), ctx.arg(2), ctx.arg(3), ctx.arg(4),
                                ctx.arg(5), ctx.arg(6), ctx.arg(7)});
                    }
                });
    }

    /** Above is below while a jet is drawn: in the drawing itself, and where it asks how high a neighbor's fluid stands. */
    static void upsideDown(Rgct rgct, Rgct.MethodTarget tesselate, String heightDesc) {
        tesselate.wrap(Rgct.call(POS, "above", POS_DESC),
                (Object pos, Redirect.Call1<Object, Object> original) -> JetHooks.vertical(pos, original, true));
        tesselate.wrap(Rgct.call(POS, "below", POS_DESC),
                (Object pos, Redirect.Call1<Object, Object> original) -> JetHooks.vertical(pos, original, false));
        rgct.target(RENDERER).method("getHeight", heightDesc)
                .wrap(Rgct.call(POS, "above", POS_DESC),
                        (Object pos, Redirect.Call1<Object, Object> original) -> JetHooks.vertical(pos, original, true));
    }
}
