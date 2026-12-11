package io.github.hronosin.miracle.horizon;

import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;

/**
 * 26.4: translucent particles are drawn in stages (order-independent transparency), each with a
 * pipeline of its own, and a mod's shader can't stand for all of them. Lensing's particle
 * pipelines draw the game's way there, for now; beings' pipelines are as before.
 */
final class LensingGpu {

    static Identifier ANY;

    static native RenderType vanilla(Lensing.Base base, Identifier texture);

    static Object basePipeline(Lensing.Base base) throws ReflectiveOperationException {
        if (base == Lensing.Base.PARTICLE) {
            throw new UnsupportedOperationException("26.4 draws translucent particles in stages (order-independent"
                    + " transparency), and Lensing doesn't make a pipeline for each stage yet");
        }
        return RenderType.class.getMethod("pipeline").invoke(vanilla(base, ANY));
    }
}
