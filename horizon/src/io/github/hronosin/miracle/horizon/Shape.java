package io.github.hronosin.miracle.horizon;

import java.util.ArrayList;
import java.util.List;

/**
 * A region of space: a sphere, a box, a cylinder, a cone, a thick line, or several of them
 * together. It can say whether a point is inside and which blocks it covers; {@link Singularity}
 * asks the world what's in it, {@link Hawking} draws it.
 *
 * <pre>{@code
 * Shape blast = Shape.sphere(center, 4);
 * Shape breath = Shape.cone(eye, look, 30, 8);   // 30 degrees wide, 8 blocks long
 * for (int[] b : blast.blocks()) { ... }        // {x, y, z} of every block whose center is inside
 * }</pre>
 *
 * <p>A size that is negative or not a number (a radius, a height, a length, an angle) makes an
 * empty shape: nothing is inside, and its bounds are the one point it was made at. So is
 * {@code union()} of nothing, at the origin.
 */
public interface Shape {

    boolean contains(Vec p);

    /** The smallest box around the shape: {min, max}. */
    Vec[] bounds();

    static Shape sphere(Vec center, double radius) {
        if (!(radius >= 0)) {
            return nothing(center);
        }
        double r2 = radius * radius;
        return of(p -> p.sub(center).lengthSquared() <= r2,
                center.sub(Vec.ONE.mul(radius)), center.add(Vec.ONE.mul(radius)));
    }

    static Shape box(Vec a, Vec b) {
        Vec min = new Vec(Math.min(a.x(), b.x()), Math.min(a.y(), b.y()), Math.min(a.z(), b.z()));
        Vec max = new Vec(Math.max(a.x(), b.x()), Math.max(a.y(), b.y()), Math.max(a.z(), b.z()));
        return of(p -> p.x() >= min.x() && p.x() <= max.x() && p.y() >= min.y() && p.y() <= max.y()
                && p.z() >= min.z() && p.z() <= max.z(), min, max);
    }

    /** Upright: its base centered on {@code base}, {@code height} tall. */
    static Shape cylinder(Vec base, double radius, double height) {
        if (!(radius >= 0) || !(height >= 0)) {
            return nothing(base);
        }
        double r2 = radius * radius;
        return of(p -> {
            double dx = p.x() - base.x();
            double dz = p.z() - base.z();
            return p.y() >= base.y() && p.y() <= base.y() + height && dx * dx + dz * dz <= r2;
        }, base.add(-radius, 0, -radius), base.add(radius, height, radius));
    }

    /**
     * From {@code apex} along {@code direction}, {@code angleDegrees} wide in total (its half on
     * either side), {@code length} long: a breath, a flashlight, a shotgun. From 180 degrees on, a
     * cone that wide would have no end, so {@code length} is how far from the apex it reaches, any
     * way: 360 is a ball.
     */
    static Shape cone(Vec apex, Vec direction, double angleDegrees, double length) {
        if (!(angleDegrees >= 0) || !(length >= 0)) {
            return nothing(apex);
        }
        Vec d = direction.normalize();
        double cos = Math.cos(Math.toRadians(Math.min(angleDegrees, 360) / 2));
        if (angleDegrees >= 180) {
            double l2 = length * length;
            return of(p -> {
                Vec v = p.sub(apex);
                double l = v.length();
                return l * l <= l2 && (l < 1e-9 || v.dot(d) / l >= cos);
            }, apex.sub(Vec.ONE.mul(length)), apex.add(Vec.ONE.mul(length)));
        }
        double reach = length / Math.max(cos, 1e-6);
        return of(p -> {
            Vec v = p.sub(apex);
            double along = v.dot(d);
            if (along < 0 || along > length) {
                return false;
            }
            double l = v.length();
            return l < 1e-9 || along / l >= cos;
        }, apex.sub(Vec.ONE.mul(reach)), apex.add(Vec.ONE.mul(reach)));
    }

    /** Everything within {@code radius} of the segment from {@code a} to {@code b}: a beam. */
    static Shape line(Vec a, Vec b, double radius) {
        if (!(radius >= 0)) {
            return nothing(a);
        }
        Vec ab = b.sub(a);
        double l2 = Math.max(ab.lengthSquared(), 1e-12);
        double r2 = radius * radius;
        Vec min = new Vec(Math.min(a.x(), b.x()) - radius, Math.min(a.y(), b.y()) - radius, Math.min(a.z(), b.z()) - radius);
        Vec max = new Vec(Math.max(a.x(), b.x()) + radius, Math.max(a.y(), b.y()) + radius, Math.max(a.z(), b.z()) + radius);
        return of(p -> {
            double t = Math.max(0, Math.min(1, p.sub(a).dot(ab) / l2));
            return p.sub(a.add(ab.mul(t))).lengthSquared() <= r2;
        }, min, max);
    }

    /** In any of them; of none, an empty shape. */
    static Shape union(Shape... shapes) {
        if (shapes.length == 0) {
            return nothing(Vec.ZERO);
        }
        Vec min = shapes[0].bounds()[0];
        Vec max = shapes[0].bounds()[1];
        for (Shape s : shapes) {
            Vec[] b = s.bounds();
            min = new Vec(Math.min(min.x(), b[0].x()), Math.min(min.y(), b[0].y()), Math.min(min.z(), b[0].z()));
            max = new Vec(Math.max(max.x(), b[1].x()), Math.max(max.y(), b[1].y()), Math.max(max.z(), b[1].z()));
        }
        Shape[] all = shapes.clone();
        Vec lo = min;
        Vec hi = max;
        return new Shape() {
            @Override
            public boolean contains(Vec p) {
                for (Shape s : all) {
                    if (s.contains(p)) {
                        return true;
                    }
                }
                return false;
            }

            @Override
            public Vec[] bounds() {
                return new Vec[] {lo, hi};
            }

            /** Part by part: shapes far apart don't make a box of everything between them to look through. */
            @Override
            public List<int[]> blocks() {
                record Cell(int x, int y, int z) {
                }
                java.util.Set<Cell> seen = new java.util.HashSet<>();
                List<int[]> out = new ArrayList<>();
                for (Shape s : all) {
                    for (int[] b : s.blocks()) {
                        if (seen.add(new Cell(b[0], b[1], b[2]))) {
                            out.add(b);
                        }
                    }
                }
                return out;
            }
        };
    }

    /** In this one but not in {@code hole}: a hollow sphere is {@code sphere(c, 5).minus(sphere(c, 4))}. */
    default Shape minus(Shape hole) {
        Shape self = this;
        Vec[] b = bounds();
        return of(p -> self.contains(p) && !hole.contains(p), b[0], b[1]);
    }

    /**
     * Every block whose center is inside, as {x, y, z}, looked for in the box of {@link #bounds()}.
     * A box with more blocks than a list can hold (2<sup>31</sup> - 1), or with no end, is
     * refused ({@code IllegalArgumentException}): it would never finish.
     */
    default List<int[]> blocks() {
        Vec[] b = bounds();
        long x0 = cell(b[0].x());
        long y0 = cell(b[0].y());
        long z0 = cell(b[0].z());
        long x1 = cell(b[1].x());
        long y1 = cell(b[1].y());
        long z1 = cell(b[1].z());
        List<int[]> out = new ArrayList<>();
        if (x1 < x0 || y1 < y0 || z1 < z0) {
            return out;
        }
        double cells = (double) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1);
        if (cells > Integer.MAX_VALUE || x0 < Integer.MIN_VALUE || x1 > Integer.MAX_VALUE || y0 < Integer.MIN_VALUE
                || y1 > Integer.MAX_VALUE || z0 < Integer.MIN_VALUE || z1 > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("A shape from " + b[0] + " to " + b[1] + " has too many blocks to list ("
                    + (Double.isFinite(cells) ? String.format(java.util.Locale.ROOT, "%.3g", cells) : "no end") + ").");
        }
        for (long x = x0; x <= x1; x++) {
            for (long y = y0; y <= y1; y++) {
                for (long z = z0; z <= z1; z++) {
                    if (contains(new Vec(x + 0.5, y + 0.5, z + 0.5))) {
                        out.add(new int[] {(int) x, (int) y, (int) z});
                    }
                }
            }
        }
        return out;
    }

    /** The block a coordinate is in, as a long (an infinite one is far beyond any int: refused above). */
    private static long cell(double v) {
        return Double.isNaN(v) ? 0 : v >= 0x1p62 ? Long.MAX_VALUE / 2 : v <= -0x1p62 ? Long.MIN_VALUE / 2 : (long) Math.floor(v);
    }

    /** Nothing at all, standing at a point. */
    private static Shape nothing(Vec at) {
        return of(p -> false, at, at);
    }

    /** A shape from a test and its bounds. */
    static Shape of(java.util.function.Predicate<Vec> inside, Vec min, Vec max) {
        return new Shape() {
            @Override
            public boolean contains(Vec p) {
                return inside.test(p);
            }

            @Override
            public Vec[] bounds() {
                return new Vec[] {min, max};
            }
        };
    }
}
