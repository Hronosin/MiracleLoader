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
 * its picture a part of its texture in the particle atlas.
 */
class NebulaParticle extends SingleQuadParticle {

    private static final int FULL_BRIGHT = 0xF000F0;

    private final Snowstorm.Particle p;
    private final NebulaClient.Loaded loaded;
    private final double ox;
    private final double oy;
    private final double oz;

    NebulaParticle(ClientLevel level, NebulaEmitter emitter, Snowstorm.Particle p) {
        super(level, emitter.ox + p.x[0], emitter.oy + p.x[1], emitter.oz + p.x[2], emitter.loaded.sprite());
        this.p = p;
        this.loaded = emitter.loaded;
        this.ox = emitter.ox;
        this.oy = emitter.oy;
        this.oz = emitter.oz;
        this.gravity = 0;
        this.friction = 1;
        this.hasPhysics = false;
        this.lifetime = Integer.MAX_VALUE;
        float side = (float) (p.fx.collisionRadius * 2);
        setSize(side, side);
        settle();
        this.oRoll = this.roll;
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
