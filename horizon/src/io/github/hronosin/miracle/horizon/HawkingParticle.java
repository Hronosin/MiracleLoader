package io.github.hronosin.miracle.horizon;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.RandomSource;

/** One particle of a {@link Radiation}: its settings over its life. */
final class HawkingParticle extends SingleQuadParticle {

    /** Sky and block light at full: what the game's glowing particles use. */
    static final int FULL_BRIGHT = 0xF000F0;

    private final Radiation r;
    private final SpriteSet sprites;

    HawkingParticle(ClientLevel level, double x, double y, double z, double vx, double vy, double vz,
                    Radiation r, SpriteSet sprites, RandomSource random) {
        super(level, x, y, z, sprites.first());
        this.r = r;
        this.sprites = sprites;
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        this.lifetime = r.minLife + (r.maxLife > r.minLife ? random.nextInt(r.maxLife - r.minLife + 1) : 0);
        this.gravity = r.gravity;
        this.friction = r.friction;
        this.hasPhysics = r.collides;
        if (r.animated) {
            setSpriteFromAge(sprites);
        } else {
            setSprite(sprites.get(random));
        }
        settle(0f);
    }

    @Override
    public void tick() {
        super.tick();
        if (!removed) {
            if (r.animated) {
                setSpriteFromAge(sprites);
            }
            settle(Math.min(1f, age / (float) Math.max(1, lifetime)));
        }
    }

    /** Size, tint and alpha at {@code t} of its life (0 to 1). */
    private void settle(float t) {
        quadSize = r.sizeFrom + (r.sizeTo - r.sizeFrom) * t;
        int a = r.colorFrom;
        int b = r.colorTo;
        rCol = lerp((a >> 16) & 0xFF, (b >> 16) & 0xFF, t) / 255f;
        gCol = lerp((a >> 8) & 0xFF, (b >> 8) & 0xFF, t) / 255f;
        bCol = lerp(a & 0xFF, b & 0xFF, t) / 255f;
        alpha = r.alphaFrom + (r.alphaTo - r.alphaFrom) * t;
    }

    private static float lerp(int a, int b, float t) {
        return a + (b - a) * t;
    }

    @Override
    protected Layer getLayer() {
        return HawkingClient.layer(r);
    }

    @Override
    protected int getLightCoords(float partialTick) {
        return r.glows ? FULL_BRIGHT : super.getLightCoords(partialTick);
    }
}
