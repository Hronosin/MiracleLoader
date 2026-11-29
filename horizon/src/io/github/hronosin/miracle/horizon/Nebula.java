package io.github.hronosin.miracle.horizon;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ServerLevel;

import java.util.function.Supplier;

/**
 * A particle effect in Bedrock's format (0.7), made by {@link Hawking#nebula}: what Snowstorm in
 * Blockbench exports, in {@code assets/<ns>/particle_effects/<name>.json} (or
 * {@code <name>.particle.json}, as Snowstorm names it), its texture in
 * {@code textures/particle/}. The file is read on clients, again on every resource reload (F3+T);
 * the server only needs the id.
 *
 * <pre>{@code
 * MAGIC = Hawking.nebula("mymod:magic");           // onLaunch(), both sides
 * MAGIC.play(level, at);                           // server: everyone near sees it
 * }</pre>
 * {@code get()} is a particle type like any other, so {@code /particle mymod:magic} and every
 * {@link Hawking} shape take it: each particle of it is an emitter, playing the effect where it
 * appears. What of the format is played, and what isn't (yet), is in SPEC 9.15; what a file
 * asks for that isn't is logged once.
 */
public final class Nebula implements Supplier<ParticleOptions> {

    final String id;
    volatile double lasting = 10;

    /** Made at the registries' freeze. */
    volatile SimpleParticleType type;
    /** Client: the effect as read, for which resource reload. */
    volatile Object loaded;
    volatile int loadedFor = -1;

    Nebula(String id) {
        this.id = id;
    }

    /**
     * The most seconds one of its emitters plays when the file has it loop (or run by
     * expressions): standing at a point, nothing else would ever stop it. 10 by default.
     */
    public Nebula lasting(double seconds) {
        if (!(seconds > 0)) {
            throw new IllegalArgumentException(this + ": lasting(" + seconds + ") wants more than 0 seconds");
        }
        this.lasting = seconds;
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

    /** Server: the effect at {@code at}, for every player near. */
    public void play(ServerLevel level, Vec at) {
        Supplier<ParticleOptions> self = this;     // through the interface: no game class loaded to check it
        Hawking.emit(level, self.get(), at, Vec.ZERO);
    }

    /** Client: the effect at {@code at}, on this screen only. */
    public void here(Vec at) {
        Supplier<ParticleOptions> self = this;
        Hawking.here(self.get(), at, Vec.ZERO);
    }

    @Override
    public String toString() {
        return "nebula " + id;
    }
}
