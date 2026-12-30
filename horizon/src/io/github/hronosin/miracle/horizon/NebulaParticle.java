package io.github.hronosin.miracle.horizon;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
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
class NebulaParticle extends SingleQuadParticle implements Snowstorm.Sink, SingleQuadParticle.FacingCameraMode {

    private static final int FULL_BRIGHT = 0xF000F0;

    private final Snowstorm.Particle p;
    private final NebulaClient.Loaded loaded;
    private final NebulaEmitter host;
    /** Its own spin (radians), turned in {@link #setRotation}: the game's roll would come after the tilt. */
    private float spin;
    private float oSpin;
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
        this.oSpin = this.spin;
        p.sink = this;
        p.created();
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        oSpin = spin;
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
        if (p.collides && NebulaAir.clear(level, getBoundingBox(), want[0], want[1], want[2])) {
            setBoundingBox(getBoundingBox().move(want[0], want[1], want[2]));     // nothing there to hit
        } else if (p.collides) {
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
        spin = (float) Math.toRadians(p.rotation);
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

    /** Not square and fixed in the world: a row of squares (see {@link NebulaQuads}). Same on 1.21.11 (its fallback). */
    @Override
    protected void extractRotatedQuad(QuadParticleRenderState state, Quaternionf q, float x, float y, float z, float partialTick) {
        int n = NebulaQuads.count(p);
        if (n <= 1) {
            super.extractRotatedQuad(state, q, x, y, z, partialTick);
            return;
        }
        int color = ARGB.colorFromFloat(alpha, rCol, gCol, bCol);
        int light = getLightCoords(partialTick);
        for (int i = 0; i < n; i++) {
            float[] t = NebulaQuads.tile(p, q, i, n, getU0(), getU1(), getV0(), getV1());
            state.add(getLayer(), x + t[0], y + t[1], z + t[2], q.x, q.y, q.z, q.w, t[3], t[4], t[5], t[6], t[7], color, light);
        }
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

    /** It turns itself: the game's roll stays 0, and its spin comes after the facing, before the tilt. */
    @Override
    public FacingCameraMode getFacingCameraMode() {
        return this;
    }

    /**
     * How it faces, from its facing mode; then its spin; then, not being square, the tilt about
     * its long side that makes the other side look as long as the file says. Quads fixed to a
     * direction or a plane are turned to show their front to the camera.
     */
    @Override
    public void setRotation(Quaternionf q, Camera camera, float partialTick) {
        Snowstorm.Facing facing = p.fx.facing;
        Vec3 eye = camera.position();
        double px = Mth.lerp(partialTick, xo, x);
        double py = Mth.lerp(partialTick, yo, y);
        double pz = Mth.lerp(partialTick, zo, z);
        Vector3f dir = switch (facing) {
            case DIRECTION_X, DIRECTION_Y, DIRECTION_Z, LOOKAT_DIRECTION -> direction();
            default -> null;                 // the others don't point anywhere: nothing to make, every frame
        };
        switch (facing) {
            case Y -> FacingCameraMode.LOOKAT_Y.setRotation(q, camera, partialTick);
            case DIRECTION_X -> q.rotationTo(1, 0, 0, dir.x, dir.y, dir.z);
            case DIRECTION_Y -> q.rotationTo(0, 1, 0, dir.x, dir.y, dir.z);
            case DIRECTION_Z -> q.rotationTo(0, 0, 1, dir.x, dir.y, dir.z);
            case LOOKAT_DIRECTION -> {
                // Y along the direction, the face turned about it towards the camera.
                Vector3f toEye = new Vector3f((float) (eye.x - px), (float) (eye.y - py), (float) (eye.z - pz));
                Vector3f face = toEye.sub(new Vector3f(dir).mul(toEye.dot(dir)));
                if (face.lengthSquared() < 1e-12f) {
                    face.set(dir.y, dir.z, dir.x);           // looking straight along it: any face will do
                    face.sub(new Vector3f(dir).mul(face.dot(dir)));
                }
                face.normalize();
                Vector3f side = new Vector3f(dir).cross(face);
                q.setFromNormalized(new Matrix3f(side, dir, face));
            }
            case EMITTER_XY, EMITTER_XZ, EMITTER_YZ -> {
                q.rotationY(local && p.fx.localRotation ? (float) -Math.toRadians(host.yaw) : 0);
                if (facing == Snowstorm.Facing.EMITTER_XZ) {
                    q.rotateX((float) (-Math.PI / 2));
                } else if (facing == Snowstorm.Facing.EMITTER_YZ) {
                    q.rotateY((float) (Math.PI / 2));
                }
            }
            default -> FacingCameraMode.LOOKAT_XYZ.setRotation(q, camera, partialTick);
        }
        if (facing != Snowstorm.Facing.XYZ && facing != Snowstorm.Facing.Y && facing != Snowstorm.Facing.LOOKAT_DIRECTION) {
            Vector3f front = q.transform(new Vector3f(0, 0, 1));
            if (front.x * (eye.x - px) + front.y * (eye.y - py) + front.z * (eye.z - pz) < 0) {
                q.rotateY((float) Math.PI);
            }
        }
        float s = Mth.lerp(partialTick, oSpin, spin);
        if (s != 0) {
            q.rotateZ(s);
        }
        if (p.tilt > 1e-4 && NebulaQuads.facesCamera(facing)) {      // fixed in the world: a row instead (below)
            if (p.wide) {
                q.rotateX((float) p.tilt);
            } else {
                q.rotateY((float) p.tilt);
            }
        }
    }

    /** Where it points, length 1 (up, if it points nowhere). */
    private Vector3f direction() {
        double[] d = local ? host.turn(p.direction) : p.direction;
        Vector3f dir = new Vector3f((float) d[0], (float) d[1], (float) d[2]);
        if (dir.lengthSquared() < 1e-12f) {
            dir.set(0, 1, 0);
        }
        return dir.normalize();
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
