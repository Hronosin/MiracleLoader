package io.github.hronosin.miracle.horizon;

import net.minecraft.client.particle.SingleQuadParticle;

/** 1.21.11: the light a particle is drawn with is getLightColor (26.1 renamed it getLightCoords). */
abstract class NebulaParticle extends SingleQuadParticle {

    private Snowstorm.Particle p;      // the real class's, declared so this compiles

    NebulaParticle() {
        super(null, 0, 0, 0, null);
    }

    /** 26.x's name: nothing calls it here, and its body names what 1.21.11 lacks, so it's replaced. */
    protected int getLightCoords(float partialTick) {
        return 0;
    }

    @Override
    protected int getLightColor(float partialTick) {
        return p.fx.lit ? super.getLightColor(partialTick) : 0xF000F0;
    }
}
