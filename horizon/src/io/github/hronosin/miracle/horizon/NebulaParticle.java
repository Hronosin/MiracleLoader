package io.github.hronosin.miracle.horizon;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * One particle of a nebula, as the game sees it: {@link Snowstorm.Particle} says how it moves and
 * looks, this moves it through the world (stopping at blocks when the file asks) and draws it,
 * its picture a part of its texture in the particle atlas. In the emitter's local space (0.8) it
 * rides along with what the emitter follows instead. Its events land where it is.
 */
class NebulaParticle extends SingleQuadParticle implements Snowstorm.Sink {

    private static final int FULL_BRIGHT = 0xF000F0;

    private final Snowstorm.Particle p;
    private final NebulaClient.Loaded loaded;
    private final NebulaEmitter host;
    /** Riding in the emitter's local space: placed from where the emitter is now, each tick. */
    private final boolean local;
    private final double ox;
    private final double oy;
    private final double oz;

    NebulaParticle(ClientLevel level, NebulaEmitter emitter, Snowstorm.Particle p) {
        super(level, emitter.ox, emitter.oy, emitter.oz, emitter.loaded.sprite());
        this.p = p;
        this.host = emitter;
        this.loaded = emitter.loaded;
        this.local = p.fx.localPosition && emitter.bound != null;
        this.ox = emitter.ox;
        this.oy = emitter.oy;
        this.oz = emitter.oz;
        this.gravity = 0;
        this.friction = 1;
        this.hasPhysics = false;
        this.lifetime = Integer.MAX_VALUE;
        float side = (float) (p.fx.collisionRadius * 2);
        setSize(side, side);
        double[] at = local ? emitter.turn(p.x) : p.x;
        setPos(ox + at[0], oy + at[1], oz + at[2]);
        xo = x;
        yo = y;
        zo = z;
        if (p.fx.localVelocity && emitter.bound != null && !local) {
            Vec3 d = emitter.bound.getDeltaMovement();    // blocks a tick; Bedrock's speeds are a second
            p.v[0] += d.x * 20;
            p.v[1] += d.y * 20;
            p.v[2] += d.z * 20;
        }
        settle();
        this.oRoll = this.roll;
        p.sink = this;
        p.created();
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        oRoll = roll;
        if (!p.tick()) {
            remove();
            return;
        }
        if (local) {
            double[] to = {p.x[0] + p.step[0], p.x[1] + p.step[1], p.x[2] + p.step[2]};
            if (!p.moved(to, new boolean[3])) {
                remove();
                return;
            }
            double[] at = host.turn(to);
            setPos(host.ox + at[0], host.oy + at[1], host.oz + at[2]);
            settle();
            return;
        }
        double[] want = p.step;
        boolean[] stopped = new boolean[3];
        if (p.collides) {
            Vec3 got = Entity.collideBoundingBox((Entity) null, new Vec3(want[0], want[1], want[2]), getBoundingBox(), level, List.of());
            double[] moved = {got.x, got.y, got.z};
            for (int i = 0; i < 3; i++) {
                stopped[i] = Math.abs(moved[i] - want[i]) > 1e-7;
            }
            setBoundingBox(getBoundingBox().move(got));
        } else {
            setBoundingBox(getBoundingBox().move(want[0], want[1], want[2]));
        }
        setLocationFromBoundingbox();
        if (!p.moved(new double[] {x - ox, y - oy, z - oz}, stopped) || inForbiddenBlock()) {
            remove();
            return;
        }
        settle();
    }

    /** The file's {@code particle_expire_if_in_blocks} / {@code _not_in_blocks}. */
    private boolean inForbiddenBlock() {
        if (p.fx.expireIn.isEmpty() && p.fx.expireNotIn.isEmpty()) {
            return false;
        }
        String block = BuiltInRegistries.BLOCK.getKey(level.getBlockState(BlockPos.containing(x, y, z)).getBlock()).toString();
        return p.fx.expireIn.contains(block) || (!p.fx.expireNotIn.isEmpty() && !p.fx.expireNotIn.contains(block));
    }

    private void settle() {
        quadSize = (float) p.size;
        roll = (float) Math.toRadians(p.rotation);
        rCol = (float) p.r;
        gCol = (float) p.g;
        bCol = (float) p.b;
        alpha = (float) p.a;
    }

    @Override
    public void effect(String id, String type, java.util.Map<String, Double> given, double[] velocity) {
        NebulaClient.effect(level, host.nebula, id, type, given, velocity, x, y, z,
                type.equals("emitter_bound") ? host.bound : null, host.depth);
    }

    @Override
    public void sound(String id) {
        NebulaClient.sound(level, host.nebula, x, y, z, id);
    }

    @Override
    public void log(String text) {
        NebulaClient.log(host.nebula, text);
    }

    @Override
    public void remove() {
        super.remove();
        p.die();
    }

    @Override
    protected float getU0() {
        return sprite.getU((float) p.u0);
    }

    @Override
    protected float getU1() {
        return sprite.getU((float) p.u1);
    }

    @Override
    protected float getV0() {
        return sprite.getV((float) p.v0);
    }

    @Override
    protected float getV1() {
        return sprite.getV((float) p.v1);
    }

    @Override
    public FacingCameraMode getFacingCameraMode() {
        return p.fx.facing == Snowstorm.Facing.Y ? FacingCameraMode.LOOKAT_Y : FacingCameraMode.LOOKAT_XYZ;
    }

    @Override
    protected Layer getLayer() {
        return loaded.layer();
    }

    @Override
    protected int getLightCoords(float partialTick) {
        return p.fx.lit ? super.getLightCoords(partialTick) : FULL_BRIGHT;
    }
}
