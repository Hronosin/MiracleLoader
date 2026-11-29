package io.github.hronosin.miracle.horizon;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.NoRenderParticle;

import java.util.Random;

/**
 * One nebula playing at a point: an invisible particle, like the game's explosion emitter, whose
 * ticks make the effect's particles. It goes when the effect's emitter is done; the particles it
 * made live on by themselves.
 */
final class NebulaEmitter extends NoRenderParticle {

    final NebulaClient.Loaded loaded;
    final Snowstorm.Emitter emitter;
    final double ox;
    final double oy;
    final double oz;

    NebulaEmitter(ClientLevel level, double x, double y, double z, Nebula n, NebulaClient.Loaded loaded, long seed) {
        super(level, x, y, z);
        this.loaded = loaded;
        this.emitter = new Snowstorm.Emitter(loaded.fx(), new Random(seed), n.lasting);
        this.ox = x;
        this.oy = y;
        this.oz = z;
    }

    @Override
    public void tick() {
        int count = emitter.tick();
        for (int i = 0; i < count; i++) {
            Minecraft.getInstance().particleEngine.add(new NebulaParticle(level, this, emitter.spawn()));
        }
        if (emitter.done) {
            remove();
        }
    }
}
