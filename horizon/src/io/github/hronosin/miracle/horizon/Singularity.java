package io.github.hronosin.miracle.horizon;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.random.RandomGenerator;

/**
 * Singularity (boring name: Raycast): what a ray hits, and what's inside a {@link Shape}. Works
 * on both sides; on the server it's the truth, on the client it's what the player sees.
 *
 * <pre>{@code
 * Singularity.Hit hit = Singularity.look(player, 32);
 * if (hit.entity() != null) { ... }                       // looking at a mob, within 32 blocks
 * for (LivingEntity e : Singularity.entities(level, Shape.sphere(center, 5), LivingEntity.class)) { ... }
 * }</pre>
 */
public final class Singularity {

    private Singularity() {
    }

    /** What a ray hit: a block, an entity, or nothing ({@code where} is then the ray's end). */
    public record Hit(Vec where, BlockPos block, Entity entity) {

        public boolean missed() {
            return block == null && entity == null;
        }

        public double distanceFrom(Vec from) {
            return where.distance(from);
        }
    }

    /** What an entity is looking at, blocks and entities both, within {@code range} blocks. */
    public static Hit look(Entity looker, double range) {
        Vec from = Geodesic.eyes(looker);
        return ray(looker.level(), from, from.add(Geodesic.look(looker).mul(range)), looker, e -> e.isPickable() && !e.isSpectator());
    }

    /**
     * The first thing between {@code from} and {@code to}: a solid block (by its collision shape),
     * or an entity matching {@code entities} (null: blocks only), whichever comes first.
     * {@code ignore} (may be null) is never hit, usually whoever is looking or shooting. Only loaded
     * chunks are looked at, and none is loaded for it: the ray ends where the first chunk that isn't
     * loaded begins (a miss, if nothing came before). A ray from or to a point that isn't finite
     * hits nothing.
     */
    public static Hit ray(Level level, Vec from, Vec to, Entity ignore, Predicate<Entity> entities) {
        if (!finite(from) || !finite(to)) {
            return new Hit(to, null, null);
        }
        Vec3 a = Geodesic.vec3(from);
        Vec3 b = Geodesic.vec3(to);
        // the server would load (or make) every chunk the ray crosses, on its own thread: stop where they end
        double loaded = loadedUntil(level, a, b);
        if (loaded < 1) {
            double back = 1e-6 / Math.max(a.distanceTo(b), 1e-6);
            b = a.lerp(b, Math.max(0, loaded - back));
        }
        // the game's CollisionContext.of(entity) refuses null: with no one to ignore, the empty context
        CollisionContext context = ignore == null ? CollisionContext.empty() : CollisionContext.of(ignore);
        BlockHitResult block = level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, context));
        Vec3 end = block.getType() == HitResult.Type.MISS ? b : block.getLocation();
        if (entities != null) {
            AABB box = new AABB(Math.min(a.x, end.x), Math.min(a.y, end.y), Math.min(a.z, end.z),
                    Math.max(a.x, end.x), Math.max(a.y, end.y), Math.max(a.z, end.z)).inflate(1);
            EntityHitResult hit = ProjectileUtil.getEntityHitResult(level, ignore, a, end, box,
                    e -> e != ignore && entities.test(e), 0.3f);
            if (hit != null) {
                return new Hit(Geodesic.vec(hit.getLocation()), null, hit.getEntity());
            }
        }
        if (block.getType() == HitResult.Type.MISS) {
            return new Hit(to, null, null);
        }
        return new Hit(Geodesic.vec(block.getLocation()), block.getBlockPos().immutable(), null);
    }

    /**
     * How far along from {@code a} to {@code b} (0 to 1) the chunks stay loaded: 1 if they all are.
     * Column by column, as the segment crosses them seen from above.
     */
    static double loadedUntil(Level level, Vec3 a, Vec3 b) {
        int cx = Math.floorDiv((int) Math.floor(a.x), 16);
        int cz = Math.floorDiv((int) Math.floor(a.z), 16);
        int ex = Math.floorDiv((int) Math.floor(b.x), 16);
        int ez = Math.floorDiv((int) Math.floor(b.z), 16);
        double dx = b.x - a.x;
        double dz = b.z - a.z;
        int stepX = dx > 0 ? 1 : dx < 0 ? -1 : 0;
        int stepZ = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        double nextX = stepX == 0 ? Double.POSITIVE_INFINITY : ((stepX > 0 ? cx + 1 : cx) * 16.0 - a.x) / dx;
        double nextZ = stepZ == 0 ? Double.POSITIVE_INFINITY : ((stepZ > 0 ? cz + 1 : cz) * 16.0 - a.z) / dz;
        double deltaX = stepX == 0 ? Double.POSITIVE_INFINITY : 16 / Math.abs(dx);
        double deltaZ = stepZ == 0 ? Double.POSITIVE_INFINITY : 16 / Math.abs(dz);
        double t = 0;
        while (true) {
            if (!level.hasChunk(cx, cz)) {
                return t;
            }
            if ((cx == ex && cz == ez) || t >= 1) {
                return 1;
            }
            if (nextX < nextZ) {
                t = nextX;
                cx += stepX;
                nextX += deltaX;
            } else {
                t = nextZ;
                cz += stepZ;
                nextZ += deltaZ;
            }
            if (t > 1) {
                return 1;
            }
        }
    }

    private static boolean finite(Vec v) {
        return Double.isFinite(v.x()) && Double.isFinite(v.y()) && Double.isFinite(v.z());
    }

    /** Whether nothing solid stands between two points. */
    public static boolean clear(Level level, Vec from, Vec to) {
        return ray(level, from, to, null, null).missed();
    }

    /** Every entity of a class inside a shape (by the middle of its body), nearest the shape's center first. */
    public static <T extends Entity> List<T> entities(Level level, Shape shape, Class<T> type) {
        return entities(level, shape, type, e -> true);
    }

    public static <T extends Entity> List<T> entities(Level level, Shape shape, Class<T> type, Predicate<? super T> filter) {
        Vec[] b = shape.bounds();
        List<T> out = new ArrayList<>();
        if (!(b[0].x() <= b[1].x() && b[0].y() <= b[1].y() && b[0].z() <= b[1].z())) {
            return out;              // bounds that aren't numbers, or turned inside out: nothing is inside
        }
        Vec center = b[0].lerp(b[1], 0.5);
        if (!finite(center)) {
            center = Vec.ZERO;
        }
        Predicate<Entity> wanted = e -> type.isInstance(e) && e.isAlive();
        Iterable<? extends Entity> near;
        if (b[1].x() - b[0].x() > WIDEST || b[1].z() - b[0].z() > WIDEST) {
            // the game looks through a box section column by section column: a wide one takes ages,
            // and one wider than the world overflows its keys. Every entity there is, then.
            near = everyone(level);
        } else {
            AABB box = new AABB(b[0].x(), b[0].y(), b[0].z(), b[1].x(), b[1].y(), b[1].z());
            near = level.getEntities((Entity) null, box, wanted);
        }
        for (Entity e : near) {
            if (wanted.test(e)) {
                T t = type.cast(e);
                if (shape.contains(Geodesic.middle(e)) && filter.test(t)) {
                    out.add(t);
                }
            }
        }
        Vec c = center;
        out.sort(Comparator.comparingDouble(e -> Geodesic.middle(e).distance(c)));
        return out;
    }

    /** Wider than this (blocks, east-west or north-south), {@link #entities} goes through every entity in the level. */
    static final double WIDEST = 2048;

    /** Every entity in a level: the server's, or (in a class of its own) the client's. */
    private static Iterable<? extends Entity> everyone(Level level) {
        if (level instanceof net.minecraft.server.level.ServerLevel server) {
            List<Entity> all = new ArrayList<>();
            server.getAllEntities().forEach(all::add);
            return all;
        }
        return SingularityClient.everyone(level);
    }

    /** Every block position inside a shape (by its center). */
    public static List<BlockPos> blocks(Shape shape) {
        List<BlockPos> out = new ArrayList<>();
        for (int[] b : shape.blocks()) {
            out.add(Geodesic.block(b));
        }
        return out;
    }

    /**
     * A random spot within {@code radius} of {@code center} where a mob can stand: a sturdy top
     * under its feet, no collision and no fluid in the two blocks above. Only loaded chunks are
     * looked at. Returns the middle of the block, at the height of the feet.
     */
    public static Optional<Vec> somewhere(Level level, Vec center, double radius, RandomGenerator rng) {
        int top = (int) Math.floor(center.y() + radius);
        int bottom = (int) Math.floor(center.y() - radius);
        for (int i = 0; i < 64; i++) {
            double a = rng.nextDouble() * Math.PI * 2;
            double r = radius * Math.sqrt(rng.nextDouble());
            int x = (int) Math.floor(center.x() + Math.cos(a) * r);
            int z = (int) Math.floor(center.z() + Math.sin(a) * r);
            for (int y = top; y >= bottom; y--) {
                BlockPos feet = new BlockPos(x, y, z);
                if (!level.isLoaded(feet)) {
                    break;
                }
                if (standable(level, feet)) {
                    return Optional.of(new Vec(x + 0.5, y, z + 0.5));
                }
            }
        }
        return Optional.empty();
    }

    /** Whether a mob fits with its feet in this block; never in a chunk that isn't loaded (none is loaded to find out). */
    public static boolean standable(Level level, BlockPos feet) {
        if (!level.isLoaded(feet)) {
            return false;
        }
        BlockPos below = feet.below();
        BlockPos head = feet.above();
        return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)
                && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                && level.getBlockState(head).getCollisionShape(level, head).isEmpty()
                && level.getFluidState(feet).isEmpty()
                && level.getFluidState(head).isEmpty();
    }
}
