package io.github.hronosin.miracle.horizon;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.SimpleParticleType;

import java.util.function.Supplier;

/**
 * A particle of a mod's own (0.6), made by {@link Hawking#radiation}: how it moves, how long it
 * lives, how it looks over its life. The same settings on both sides, so set them in
 * {@code onLaunch()}, where both sides run them. Its pictures are the game's way:
 * {@code assets/<ns>/particles/<name>.json} lists textures from {@code textures/particle/}
 * ({@code miracle scribe particle <name>} writes a pair).
 *
 * <pre>{@code
 * SPARK = Hawking.radiation("mymod:spark")
 *         .lifetime(10, 20).gravity(0.5f).size(0.15f, 0f).color(0xFFE080, 0xFF4000).glows();
 * Hawking.burst(level, SPARK.get(), at, 30, 0.2);      // server: everyone near sees it
 * }</pre>
 * {@code get()} is the particle type, made when the game builds its registries: any
 * {@code ParticleOptions} parameter takes it, {@code /particle mymod:spark} too.
 */
public final class Radiation implements Supplier<ParticleOptions> {

    final String id;
    volatile int minLife = 20;
    volatile int maxLife = 20;
    volatile float gravity;
    volatile float friction = 0.98f;
    volatile float sizeFrom = 0.2f;
    volatile float sizeTo = 0.2f;
    volatile int colorFrom = 0xFFFFFF;
    volatile int colorTo = 0xFFFFFF;
    volatile float alphaFrom = 1f;
    volatile float alphaTo = 1f;
    volatile boolean glows;
    volatile boolean collides;
    volatile boolean animated;
    volatile Lensing.Pipeline pipeline;

    /** Made at the registries' freeze. */
    volatile SimpleParticleType type;
    /** Client: the layer it's drawn in, and for which resource reload. */
    volatile Object layer;
    volatile int layerFor = -1;

    Radiation(String id) {
        this.id = id;
    }

    /** How long it lives, in ticks. */
    public Radiation lifetime(int ticks) {
        return lifetime(ticks, ticks);
    }

    /** Somewhere between {@code min} and {@code max} ticks, each one its own. */
    public Radiation lifetime(int min, int max) {
        if (min < 1 || max < min) {
            throw new IllegalArgumentException(this + ": lifetime(" + min + ", " + max + ") wants 1 <= min <= max");
        }
        this.minLife = min;
        this.maxLife = max;
        return this;
    }

    /** Pull down: 1 falls like the game's falling particles, 0 (the default) floats, below 0 rises. */
    public Radiation gravity(float gravity) {
        this.gravity = gravity;
        return this;
    }

    /** What's left of its speed after each tick: 0.98 (the default) drifts on, 0.5 stops short. */
    public Radiation friction(float friction) {
        this.friction = friction;
        return this;
    }

    /** Its size, in blocks: about 0.2 by default. */
    public Radiation size(float size) {
        return size(size, size);
    }

    /** Its size at birth and at death, in blocks, changing evenly in between. */
    public Radiation size(float from, float to) {
        this.sizeFrom = from;
        this.sizeTo = to;
        return this;
    }

    /** Tinted {@code 0xRRGGBB} (white, the default, leaves the texture as it is). */
    public Radiation color(int rgb) {
        return color(rgb, rgb);
    }

    /** From one tint at birth to another at death. */
    public Radiation color(int from, int to) {
        this.colorFrom = from & 0xFFFFFF;
        this.colorTo = to & 0xFFFFFF;
        return this;
    }

    /** See-through from {@code from} at birth to {@code to} at death (1 opaque, 0 gone). */
    public Radiation alpha(float from, float to) {
        this.alphaFrom = from;
        this.alphaTo = to;
        return this;
    }

    /** Fades out over its life. */
    public Radiation fades() {
        return alpha(alphaFrom, 0f);
    }

    /** Lit at full brightness, in the dark too: sparks, embers, magic. */
    public Radiation glows() {
        this.glows = true;
        return this;
    }

    /** Stops at blocks instead of flying through them. */
    public Radiation collides() {
        this.collides = true;
        return this;
    }

    /** Its pictures one after another over its life (otherwise one, picked at random, for all of it). */
    public Radiation animated() {
        this.animated = true;
        return this;
    }

    /**
     * Drawn by a Lensing pipeline of your own, {@code like(Lensing.Base.PARTICLE)}: your shaders get
     * what the game's particle shaders get. If it doesn't compile, the game's own is used until
     * resources reload.
     */
    public Radiation through(Lensing.Pipeline pipeline) {
        if (pipeline.base != Lensing.Base.PARTICLE) {
            throw new IllegalArgumentException(this + ": " + pipeline + " isn't like(Lensing.Base.PARTICLE)");
        }
        this.pipeline = pipeline;
        return this;
    }

    public String id() {
        return id;
    }

    /** The particle type, once the game has built its registries. */
    @Override
    public SimpleParticleType get() {
        SimpleParticleType t = type;
        if (t == null) {
            throw new IllegalStateException(this + " doesn't exist yet: it's made when the game builds its registries");
        }
        return t;
    }

    @Override
    public String toString() {
        return "radiation " + id;
    }
}
