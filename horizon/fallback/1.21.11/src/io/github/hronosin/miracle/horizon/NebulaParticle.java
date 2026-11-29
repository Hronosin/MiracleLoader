package io.github.hronosin.miracle.horizon;

import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.QuadParticleRenderState;
import net.minecraft.util.ARGB;
import org.joml.Quaternionf;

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

    /** The real class's, with 1.21.11's render state (another package) and its name for the light. */
    @Override
    protected void extractRotatedQuad(QuadParticleRenderState state, Quaternionf q, float x, float y, float z, float partialTick) {
        int n = NebulaQuads.count(p);
        if (n <= 1) {
            super.extractRotatedQuad(state, q, x, y, z, partialTick);
            return;
        }
        int color = ARGB.colorFromFloat(alpha, rCol, gCol, bCol);
        int light = getLightColor(partialTick);
        for (int i = 0; i < n; i++) {
            float[] t = NebulaQuads.tile(p, q, i, n, getU0(), getU1(), getV0(), getV1());
            state.add(getLayer(), x + t[0], y + t[1], z + t[2], q.x, q.y, q.z, q.w, t[3], t[4], t[5], t[6], t[7], color, light);
        }
    }
}
