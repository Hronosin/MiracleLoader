package io.github.hronosin.miracle.horizon;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.NoRenderParticle;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Random;

/**
 * One nebula playing: an invisible particle, like the game's explosion emitter, whose ticks make
 * the effect's particles. It stands at a point, or (0.8) follows an entity: then it moves with it
 * (its travel counted for the file's travel events), turns with its body, takes its box for
 * {@code emitter_shape_entity_aabb}, and ends when the entity is gone or the effect is stopped.
 * The particles it made live on by themselves, unless the file keeps them in its local space.
 * It is also where its events land: effects, sounds and logs at the point it stands.
 */
final class NebulaEmitter extends NoRenderParticle implements Snowstorm.Sink {

    /** Farther than this in one tick is a teleport, not travel: no footsteps all the way. */
    static final double TELEPORT = 16;

    final Nebula nebula;
    final NebulaClient.Loaded loaded;
    final Snowstorm.Emitter emitter;
    /** What it follows, or null. */
    final Entity bound;
    /** How many events deep it was made (0: by the game or a mod). */
    final int depth;
    double ox;
    double oy;
    double oz;
    /** The followed entity's body turn, degrees. */
    float yaw;

    NebulaEmitter(ClientLevel level, double x, double y, double z, Nebula n, NebulaClient.Loaded loaded, long seed,
                  Entity bound, int depth, Map<String, Double> given) {
        super(level, x, y, z);
        this.nebula = n;
        this.loaded = loaded;
        this.bound = bound;
        this.depth = depth;
        this.ox = x;
        this.oy = y;
        this.oz = z;
        if (bound != null) {
            follow();
        }
        // Following something, it lasts as long as that does; standing at a point, `lasting` at most.
        this.emitter = new Snowstorm.Emitter(loaded.fx(), new Random(seed), bound == null ? n.lasting : Double.POSITIVE_INFINITY, this, given);
        if (bound != null) {
            emitter.box = box();
        }
    }

    @Override
    public void tick() {
        if (bound != null) {
            if (bound.isRemoved()) {
                emitter.end();
            } else {
                double moved = follow();
                emitter.box = box();
                if (moved <= TELEPORT) {
                    emitter.moved(moved);
                }
            }
        }
        int count = emitter.tick();
        for (int i = 0; i < count; i++) {
            Minecraft.getInstance().particleEngine.add(new NebulaParticle(level, this, emitter.spawn()));
        }
        if (emitter.done) {
            remove();
            NebulaClient.forget(this);
        }
    }

    /** Catches up with the entity; how far that was. */
    private double follow() {
        Vec3 at = bound.position();
        double dx = at.x - ox;
        double dy = at.y - oy;
        double dz = at.z - oz;
        ox = at.x;
        oy = at.y;
        oz = at.z;
        setPos(ox, oy, oz);
        yaw = bound instanceof LivingEntity living ? living.yBodyRot : bound.getYRot();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private double[] box() {
        AABB b = bound.getBoundingBox();
        return new double[]{b.minX - ox, b.minY - oy, b.minZ - oz, b.maxX - ox, b.maxY - oy, b.maxZ - oz};
    }

    /** {@code local} turned with the followed entity's body, if the file asks (local space rotation). */
    double[] turn(double[] local) {
        if (bound == null || !loaded.fx().localRotation) {
            return local;
        }
        double a = Math.toRadians(yaw);
        double c = Math.cos(a);
        double s = Math.sin(a);
        return new double[]{local[0] * c - local[2] * s, local[1], local[0] * s + local[2] * c};
    }

    @Override
    public void effect(String id, String type, Map<String, Double> given, double[] velocity) {
        NebulaClient.effect(level, nebula, id, type, given, velocity, ox, oy, oz, type.equals("emitter_bound") ? bound : null, depth);
    }

    @Override
    public void sound(String id) {
        NebulaClient.sound(level, nebula, ox, oy, oz, id);
    }

    @Override
    public void log(String text) {
        NebulaClient.log(nebula, text);
    }
}
