package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * 26.4: the game makes a fluid's faces whole (four corners in the block's own coordinates, and
 * the way the face looks) instead of corner by corner, so a jet's are mirrored there: each corner
 * at {@code 1 - y}, the second and fourth swapped, up and down swapped.
 */
final class JetLooks {

    // declarations: the main class's values (not constants here, so they're read from it)
    static String RENDERER;
    static String TESSELATE;
    static String HEIGHT;
    static String LIGHTING;

    private JetLooks() {
    }

    static native void upsideDown(Rgct rgct, Rgct.MethodTarget tesselate, String heightDesc);

    static void install(Rgct rgct) {
        Rgct.MethodTarget tesselate = rgct.target(RENDERER).method("tesselate", TESSELATE)
                .interceptHead(ctx -> JetHooks.begin(ctx.arg(1), ctx.arg(4)))
                .interceptReturn(ctx -> JetHooks.end());
        upsideDown(rgct, tesselate, HEIGHT);
        tesselate.wrap(Rgct.call(LIGHTING, "up", "()F"),
                (Object lighting, Redirect.Call1<Object, Object> original) -> JetHooks.light(lighting, original, true));
        tesselate.wrap(Rgct.call(LIGHTING, "down", "()F"),
                (Object lighting, Redirect.Call1<Object, Object> original) -> JetHooks.light(lighting, original, false));
        rgct.target(RENDERER).method("addFace", "(Lnet/minecraft/client/renderer/chunk/ChunkSectionLayer;"
                        + "Lnet/minecraft/client/renderer/block/FluidRenderer$Output;FFFLorg/joml/Vector3fc;FFLorg/joml/Vector3fc;FF"
                        + "Lorg/joml/Vector3fc;FFLorg/joml/Vector3fc;FFIIILnet/minecraft/core/Direction;Z)V")
                .interceptHead(ctx -> {
                    if (!JetHooks.jet()) {
                        return;
                    }
                    // arg() is what the method was called with: read all first, then set
                    Object[] corner = new Object[12];
                    for (int c = 0; c < 4; c++) {
                        Vector3fc p = (Vector3fc) ctx.arg(5 + 3 * c);
                        corner[3 * c] = new Vector3f(p.x(), 1 - p.y(), p.z());
                        corner[3 * c + 1] = ctx.arg(6 + 3 * c);
                        corner[3 * c + 2] = ctx.arg(7 + 3 * c);
                    }
                    int[] order = {0, 3, 2, 1};
                    for (int c = 0; c < 4; c++) {
                        for (int k = 0; k < 3; k++) {
                            ctx.setArg(5 + 3 * c + k, corner[3 * order[c] + k]);
                        }
                    }
                    Direction d = (Direction) ctx.arg(20);
                    if (d.getAxis() == Direction.Axis.Y) {
                        ctx.setArg(20, d.getOpposite());
                    }
                });
    }
}
