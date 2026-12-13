package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.core.Direction;

/**
 * 1.21.11: the game's fluid drawing is LiquidBlockRenderer, which shades a face by asking the
 * level for the shade of its direction, and makes its corners one by one (colors as three floats).
 * Mirrored the same way as on 26.x.
 */
final class JetLooks {

    private JetLooks() {
    }

    /** The 26.x drawing's upside-down part: here it's in install. */
    static void upsideDown(Rgct rgct, Rgct.MethodTarget tesselate, String heightDesc) {
    }

    static void install(Rgct rgct) {
        Rgct.MethodTarget tesselate = rgct.target("net.minecraft.client.renderer.block.LiquidBlockRenderer").method("tesselate",
                        "(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;"
                                + "Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/level/block/state/BlockState;"
                                + "Lnet/minecraft/world/level/material/FluidState;)V")
                .interceptHead(ctx -> JetHooks.begin(ctx.arg(1), ctx.arg(4)))
                .interceptReturn(ctx -> JetHooks.end());
        tesselate.wrap(Rgct.call("net.minecraft.core.BlockPos", "above", "()Lnet/minecraft/core/BlockPos;"),
                (Object pos, Redirect.Call1<Object, Object> original) -> JetHooks.vertical(pos, original, true));
        tesselate.wrap(Rgct.call("net.minecraft.core.BlockPos", "below", "()Lnet/minecraft/core/BlockPos;"),
                (Object pos, Redirect.Call1<Object, Object> original) -> JetHooks.vertical(pos, original, false));
        tesselate.modifyArg(Rgct.call("net.minecraft.world.level.BlockAndTintGetter", "getShade",
                        "(Lnet/minecraft/core/Direction;Z)F"), 0,
                (Direction d) -> JetHooks.jet() && d.getAxis() == Direction.Axis.Y ? d.getOpposite() : d);
        rgct.target("net.minecraft.client.renderer.block.LiquidBlockRenderer").method("getHeight", "(Lnet/minecraft/world/level/BlockAndTintGetter;"
                        + "Lnet/minecraft/world/level/material/Fluid;Lnet/minecraft/core/BlockPos;"
                        + "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/material/FluidState;)F")
                .wrap(Rgct.call("net.minecraft.core.BlockPos", "above", "()Lnet/minecraft/core/BlockPos;"),
                        (Object pos, Redirect.Call1<Object, Object> original) -> JetHooks.vertical(pos, original, true));
        rgct.target("net.minecraft.client.renderer.block.LiquidBlockRenderer").method("vertex", "(Lcom/mojang/blaze3d/vertex/VertexConsumer;FFFFFFFFI)V")
                .interceptHead(ctx -> {
                    if (JetHooks.mirroring()) {
                        ctx.cancel();
                        Object[] rest = new Object[9];
                        for (int i = 0; i < 9; i++) {
                            rest[i] = ctx.arg(i + 1);
                        }
                        JetHooks.corner(ctx.self(), ctx.arg(0), rest);
                    }
                });
    }
}
