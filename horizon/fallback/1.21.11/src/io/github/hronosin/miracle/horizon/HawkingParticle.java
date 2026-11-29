package io.github.hronosin.miracle.horizon;

import net.minecraft.client.particle.SingleQuadParticle;

/** 1.21.11: the light a particle is drawn with is getLightColor (26.1 renamed it getLightCoords). */
abstract class HawkingParticle extends SingleQuadParticle {

    private Radiation r;      // the real class's, declared so this compiles

    HawkingParticle() {
        super(null, 0, 0, 0, null);
    }

    /** 26.x's name: nothing calls it here, and its body names what 1.21.11 lacks, so it's replaced. */
    protected int getLightCoords(float partialTick) {
        return 0;
    }

    @Override
    protected int getLightColor(float partialTick) {
        return r.glows ? 0xF000F0 : super.getLightColor(partialTick);
    }
}
