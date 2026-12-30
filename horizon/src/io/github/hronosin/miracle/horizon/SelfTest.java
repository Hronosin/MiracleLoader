package io.github.hronosin.miracle.horizon;

import java.util.List;
import java.util.Random;

/**
 * Event Horizon's own checks, for the parts that need no game: the math, the shapes, the
 * scheduler. {@code java -cp miracle-loader.jar:miracle-toolchain.jar:event-horizon.jar
 * io.github.hronosin.miracle.horizon.SelfTest}; exits 1 if anything's off.
 */
final class SelfTest {

    private static int passed;
    private static int failed;

    private SelfTest() {
    }

    public static void main(String[] args) {
        try {   // Penrose writes ties nothing settles to <configDir>/miracle/ties.toml: not into the work tree
            java.nio.file.Path config = java.nio.file.Files.createTempDirectory("horizon-selftest");
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                try (var walk = java.nio.file.Files.walk(config)) {
                    walk.sorted(java.util.Comparator.reverseOrder()).forEach(f -> f.toFile().delete());
                } catch (java.io.IOException ignored) {
                    // a temporary folder left behind
                }
            }));
            System.setProperty("miracle.configDir", config.toString());
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        vectors();
        rotations();
        curves();
        easing();
        noise();
        shapes();
        ballistics();
        frames();
        scheduler();
        foam();
        penrose();
        ties();
        wormhole();
        lensing();
        pipelines();
        radiation();
        snowstorm();
        edges();
        Experiments.selfTest(SelfTest::check);
        if (args.length == 2) {
            corpus(java.nio.file.Path.of(args[0]), java.nio.file.Path.of(args[1]));
        }
        System.out.println("event-horizon self-test: " + passed + " passed, " + failed + " failed");
        if (failed > 0) {
            throw new AssertionError(failed + " check(s) failed");   // exits with 1, no System.exit
        }
    }

    /** Calls at the edges (1.2.0): nothing, negatives, not-a-number, no end; each fixed bug of 1.50's hunt. */
    private static void edges() {
        Vec c = new Vec(0.5, 64.5, 0.5);
        Shape none = Shape.union();
        check("edges: union() of nothing is empty, at the origin", !none.contains(Vec.ZERO) && none.blocks().isEmpty()
                && none.bounds()[0].equals(Vec.ZERO) && none.bounds()[1].equals(Vec.ZERO));
        Shape negative = Shape.sphere(c, -6);
        check("edges: a sphere of -6 is empty, its bounds its center", !negative.contains(c) && negative.blocks().isEmpty()
                && negative.bounds()[0].equals(c) && negative.bounds()[1].equals(c));
        check("edges: a NaN radius, a negative height, a negative line radius: empty", !Shape.sphere(c, Double.NaN).contains(c)
                && !Shape.cylinder(c, 1, -2).contains(c) && !Shape.line(c, c.add(3, 0, 0), -1).contains(c)
                && !Shape.cone(c, Vec.UP, Double.NaN, 3).contains(c.add(0, 1, 0)));
        long t0 = System.nanoTime();
        boolean refused = false;
        try {
            Shape.sphere(c, 1e10).blocks();
        } catch (IllegalArgumentException e) {
            refused = e.getMessage().contains("too many blocks");
        }
        check("edges: blocks() of a sphere of 1e10 is refused at once, not counted forever", refused
                && System.nanoTime() - t0 < 1_000_000_000L);
        Shape wide = Shape.cone(c, Vec.UP, 180, 3);
        check("edges: a cone 180 wide reaches its length any way it's open, no further", wide.contains(c.add(2.9, 0.01, 0))
                && wide.contains(c.add(0, 2.9, 0)) && !wide.contains(c.add(3.1, 0.01, 0)) && !wide.contains(c.add(0, -0.5, 0))
                && wide.bounds()[1].equals(c.add(3, 3, 3)));
        check("edges: a cone 360 wide is a ball", Shape.cone(c, Vec.UP, 360, 3).blocks().size() == Shape.sphere(c, 3).blocks().size());
        check("edges: a cone 179 wide still goes only its length along", !Shape.cone(c, Vec.UP, 179, 3).contains(c.add(0, 3.1, 0))
                && Shape.cone(c, Vec.UP, 179, 3).contains(c.add(20, 0.2, 0)));
        t0 = System.nanoTime();
        List<int[]> far = Shape.union(Shape.sphere(c, 2), Shape.sphere(c.add(1e6, 0, 0), 2), Shape.sphere(c, 2)).blocks();
        check("edges: a union's blocks part by part: far apart, at once, none twice", far.size() == 66
                && System.nanoTime() - t0 < 1_000_000_000L);
        check("edges: blocks() past the ints is refused, not wrapped", refusedBlocks(Shape.box(new Vec(2.147483e9, 0, 0), new Vec(2.147484e9, 0, 0))));
        // Hawking's points
        check("edges: a circle, a sphere, a helix of -1 points: none", Hawking.circle(c, Vec.UP, 2, -1).isEmpty()
                && Hawking.sphere(c, 2, -1).isEmpty() && Hawking.helix(c, 1, 2, 3, -1).isEmpty());
        t0 = System.nanoTime();
        int wideOutline = Hawking.outline(wide, 0.5).size();
        int farOutline = Hawking.outline(Shape.sphere(new Vec(1e17, 0, 0), 2), 0.5).size();
        check("edges: outlines of a cone 180 wide and of a sphere at 1e17 end", wideOutline > 0 && farOutline >= 0
                && System.nanoTime() - t0 < 2_000_000_000L);
        check("edges: an outline every NaN blocks: nothing", Hawking.outline(Shape.sphere(c, 2), Double.NaN).isEmpty());
        // curves, noise, rotations
        Curve line = Curve.line(Vec.ZERO, Vec.ONE);
        check("edges: sample(0) is the start; sample(-1) nothing", line.sample(0).equals(List.of(Vec.ZERO)) && line.sample(-1).isEmpty());
        check("edges: evenly(1) is the start; evenly(0), evenly(-3) nothing", line.evenly(1).equals(List.of(Vec.ZERO))
                && line.evenly(0).isEmpty() && line.evenly(-3).isEmpty());
        check("edges: fbm of no octaves is 0", new Noise(1).fbm(0.3, 0.4, 0.5, 0) == 0);
        check("edges: a turn about no axis is no turn", Quat.axisAngle(Vec.ZERO, 90).equals(Quat.IDENTITY));
        // ballistics past 400 ticks
        Vec from = Vec.ZERO;
        Vec to = new Vec(4000, 0, 0);
        java.util.Optional<Vec> shot = Ballistics.aim(from, to, 20, Ballistics.Body.VACUUM, true);
        int landsAt = -1;
        if (shot.isPresent()) {
            for (int n = 1; n < 3000 && landsAt < 0; n++) {
                landsAt = Ballistics.after(from, shot.get(), n, Ballistics.Body.VACUUM).near(to, 1e-6) ? n : -1;
            }
        }
        check("edges: the lob 4000 blocks off at 20 a tick in a vacuum flies more than 400 ticks, and lands", shot.isPresent()
                && shot.get().length() <= 20 + 1e-9 && landsAt > 440);
        check("edges: aim still says no when it can't (2000 blocks at 3 a tick, in air or not)",
                Ballistics.aim(from, new Vec(2000, 0, 0), 3, Ballistics.Body.LIVING, false).isEmpty()
                && Ballistics.aim(from, new Vec(2000, 0, 0), 3, Ballistics.Body.VACUUM, false).isEmpty() && Ballistics.aim(from, to, Double.NaN,
                        Ballistics.Body.VACUUM, false).isEmpty());
        double y = 0;
        double vy = 100;
        double top = 0;
        for (int n = 0; n < 5000; n++) {             // a mob's way: gravity first, then the move
            y += vy;
            vy = (vy - 0.08) * 1;
            top = Math.max(top, y);
        }
        check("edges: apex at 100 a tick in a vacuum: the true top, past 400 ticks", near(Ballistics.apex(100, Ballistics.Body.VACUUM), top));
        // the scheduler: an Error of a task's own, times(0)
        Redshift clock = Redshift.client();
        StringBuilder log = new StringBuilder();
        clock.in(1, () -> {
            throw new AssertionError("a task's own");
        });
        clock.in(1, () -> log.append("after"));
        Redshift.Task never = clock.repeat(1, () -> log.append("x")).times(0);
        boolean ticked = true;
        try {
            for (int i = 0; i < 4; i++) {
                clock.tick();
            }
        } catch (Throwable t) {
            ticked = false;
        }
        check("edges: a task's own Error cancels it, the clock ticks on", ticked && log.toString().equals("after"));
        check("edges: times(0) runs not at all", never.cancelled() && !log.toString().contains("x"));
        clock.reset();
        // randomness
        boolean ring = false;
        QuantumFoam.Pool<String> pa = QuantumFoam.pool();
        QuantumFoam.Pool<String> pb = QuantumFoam.pool();
        pa.add(pb, 1);
        try {
            pb.add(pa, 1);
        } catch (IllegalArgumentException e) {
            ring = true;
        }
        check("edges: pools in a ring are refused, not rolled forever", ring);
        t0 = System.nanoTime();
        QuantumFoam.Pity rare = QuantumFoam.pity(1e-6);
        QuantumFoam.Pity rarer = QuantumFoam.pity(1e-4);
        check("edges: pity(1e-6) and pity(1e-4) are worked out at once, and right", System.nanoTime() - t0 < 500_000_000L
                && Math.abs(QuantumFoam.Pity.rate(QuantumFoam.Pity.stepFor(1e-6)) / 1e-6 - 1) < 1e-6
                && Math.abs(QuantumFoam.Pity.rate(QuantumFoam.Pity.stepFor(1e-4)) / 1e-4 - 1) < 1e-6
                && rare.longest() > rarer.longest());
        check("edges: inside an empty union, a sphere of -2, an endless cone: empty", QuantumFoam.seeded(1).inside(Shape.union()).isEmpty()
                && QuantumFoam.seeded(1).inside(Shape.sphere(c, -2)).isEmpty()
                && QuantumFoam.seeded(1).inside(Shape.box(new Vec(Double.NEGATIVE_INFINITY, 0, 0), Vec.ONE)).isEmpty());
        // values
        Penrose.Number power = Penrose.number("selftest:edges_power", 5).range(0, 100);
        Penrose.Layer bad = Penrose.touch("selftest:edges_power").add(ctx -> {
            throw new StackOverflowError("a formula's own");
        });
        check("edges: a formula's own Error: that layer doesn't count", power.get("someone") == 5.0);
        bad.remove();
        Penrose.Layer m1 = Penrose.touch("selftest:edges_power").add(Double.MAX_VALUE);
        Penrose.Layer m2 = Penrose.touch("selftest:edges_power").add(Double.MAX_VALUE);
        Penrose.Layer zero = Penrose.touch("selftest:edges_power").multiply(0);
        check("edges: adds that overflow, times 0: no number, so the base, inside the owner's range", power.getAsDouble() == 5.0
                && power.explain(null).contains("not a number: back to 5.0"));
        m1.remove();
        m2.remove();
        zero.remove();
        check("edges: Faults: an assertion, a stack overflow are the mod's; out of memory isn't",
                Faults.contained(new AssertionError()) && Faults.contained(new StackOverflowError())
                        && Faults.contained(new IllegalStateException()) && !Faults.contained(new OutOfMemoryError()));
    }

    private static boolean refusedBlocks(Shape s) {
        try {
            s.blocks();
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }

    private static void check(String what, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    private static void vectors() {
        Vec a = new Vec(1, 2, 3);
        Vec b = new Vec(4, -5, 6);
        check("vec: dot", near(a.dot(b), 4 - 10 + 18));
        check("vec: cross is square to both", near(a.cross(b).dot(a), 0) && near(a.cross(b).dot(b), 0));
        check("vec: normalize", near(b.normalize().length(), 1) && Vec.ZERO.normalize().equals(Vec.ZERO));
        check("vec: look south, west, up", Vec.look(0, 0).near(Vec.SOUTH, 1e-9) && Vec.look(90, 0).near(Vec.WEST, 1e-9)
                && Vec.look(0, -90).near(Vec.UP, 1e-9));
        Vec l = Vec.look(37, -21);
        check("vec: yaw and pitch round trip", near(l.yaw(), 37) && near(l.pitch(), -21));
        check("vec: angle", near(Vec.EAST.angleTo(Vec.UP), 90) && near(Vec.EAST.angleTo(Vec.WEST), 180));
        check("vec: reflect off the floor", new Vec(1, -1, 0).reflect(Vec.UP).near(new Vec(1, 1, 0), 1e-9));
        check("vec: rotate", Vec.SOUTH.rotate(Vec.UP, 90).near(Vec.EAST, 1e-9));
        check("vec: block", java.util.Arrays.equals(new Vec(-0.5, 2.9, 3).block(), new int[] {-1, 2, 3}));
    }

    private static void rotations() {
        Random r = new Random(7);
        boolean ok = true;
        for (int i = 0; i < 50; i++) {
            double yaw = r.nextDouble() * 360 - 180;
            double pitch = r.nextDouble() * 180 - 90;
            ok &= Quat.yawPitch(yaw, pitch).rotate(Vec.SOUTH).near(Vec.look(yaw, pitch), 1e-9);
        }
        check("quat: yaw and pitch look where the game looks", ok);
        Vec from = new Vec(1, 2, -1);
        Vec to = new Vec(-3, 0.5, 2);
        check("quat: between", Quat.between(from, to).rotate(from.normalize()).near(to.normalize(), 1e-9));
        check("quat: between opposites", Quat.between(Vec.UP, Vec.DOWN).rotate(Vec.UP).near(Vec.DOWN, 1e-9));
        Quat q = Quat.axisAngle(Vec.UP, 120);
        check("quat: slerp halfway", near(Quat.IDENTITY.slerp(q, 0.5).angle(), 60));
        check("quat: inverse undoes", q.inverse().mul(q).rotate(Vec.EAST).near(Vec.EAST, 1e-9));
        check("quat: composition", Quat.axisAngle(Vec.UP, 90).mul(Quat.axisAngle(Vec.UP, 90)).rotate(Vec.SOUTH)
                .near(Vec.NORTH, 1e-9));
    }

    private static void curves() {
        Vec a = Vec.ZERO;
        Vec b = new Vec(10, 0, 0);
        Curve bz = Curve.bezier(a, new Vec(5, 10, 0), b);
        check("curve: bezier ends", bz.at(0).near(a, 1e-9) && bz.at(1).near(b, 1e-9));
        check("curve: quadratic bezier middle", bz.at(0.5).near(new Vec(5, 5, 0), 1e-9));
        Vec[] pts = {Vec.ZERO, new Vec(3, 1, 0), new Vec(6, -2, 1), new Vec(9, 0, 4)};
        Curve through = Curve.through(pts);
        boolean passes = true;
        for (int i = 0; i < pts.length; i++) {
            passes &= through.at((double) i / (pts.length - 1)).near(pts[i], 1e-6);
        }
        check("curve: through every point", passes);
        check("curve: line length", Math.abs(Curve.line(a, b).length() - 10) < 1e-9);
        List<Vec> even = bz.evenly(9);
        double first = even.get(0).distance(even.get(1));
        boolean evenly = even.size() == 9 && even.get(8).near(b, 1e-6);
        for (int i = 1; i < even.size(); i++) {
            evenly &= Math.abs(even.get(i - 1).distance(even.get(i)) - first) < first * 0.02;
        }
        check("curve: evenly spaced", evenly);
        check("curve: direction", Curve.line(a, b).direction(0.5).near(Vec.EAST, 1e-6));
    }

    private static void easing() {
        boolean ends = true;
        for (Ease e : Ease.values()) {
            ends &= near(e.applyAsDouble(0), 0) && Math.abs(e.applyAsDouble(1) - 1) < 1e-3;
        }
        check("ease: every one goes from 0 to 1", ends);
        check("ease: clamps", near(Ease.LINEAR.applyAsDouble(2), 1) && near(Ease.IN_QUAD.between(10, 20, 0.5), 12.5));
        check("ease: back overshoots", Ease.OUT_BACK.applyAsDouble(0.7) > 1);
    }

    private static void noise() {
        Noise n = new Noise(42);
        Noise same = new Noise(42);
        Noise other = new Noise(43);
        check("noise: the same seed, the same noise", n.at(1.3, 2.7, -0.4) == same.at(1.3, 2.7, -0.4));
        check("noise: another seed, other noise", n.at(1.3, 2.7, -0.4) != other.at(1.3, 2.7, -0.4));
        check("noise: zero on whole numbers", near(n.at(3, -2, 7), 0));
        double lo = 0;
        double hi = 0;
        for (int i = 0; i < 2000; i++) {
            double v = n.fbm(i * 0.137, i * 0.071, i * 0.019, 4);
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        check("noise: fbm stays near -1..1 and varies", lo > -1.2 && hi < 1.2 && hi - lo > 0.5);
        check("noise: smooth", Math.abs(n.at(0.50, 0.3, 0.2) - n.at(0.501, 0.3, 0.2)) < 0.01);
    }

    private static void shapes() {
        Vec c = new Vec(0.5, 64.5, 0.5);
        Shape s = Shape.sphere(c, 2);
        check("shape: sphere contains", s.contains(c.add(1.9, 0, 0)) && !s.contains(c.add(2.1, 0, 0)));
        check("shape: sphere blocks", s.blocks().size() == 33);
        Shape hollow = Shape.sphere(c, 3).minus(Shape.sphere(c, 2));
        check("shape: hollow", !hollow.contains(c) && hollow.contains(c.add(2.5, 0, 0)));
        Shape cone = Shape.cone(Vec.ZERO, Vec.SOUTH, 60, 10);
        check("shape: cone", cone.contains(new Vec(0, 0, 5)) && cone.contains(new Vec(2.5, 0, 5))
                && !cone.contains(new Vec(3.5, 0, 5)) && !cone.contains(new Vec(0, 0, -1)) && !cone.contains(new Vec(0, 0, 11)));
        Shape beam = Shape.line(Vec.ZERO, new Vec(10, 0, 0), 0.5);
        check("shape: line", beam.contains(new Vec(5, 0.4, 0)) && !beam.contains(new Vec(5, 0.6, 0)) && !beam.contains(new Vec(11, 0, 0)));
        Shape cyl = Shape.cylinder(Vec.ZERO, 1, 3);
        check("shape: cylinder", cyl.contains(new Vec(0.5, 2.9, 0.5)) && !cyl.contains(new Vec(0, 3.1, 0)));
        check("shape: box and union", Shape.union(Shape.box(Vec.ZERO, Vec.ONE), Shape.box(new Vec(5, 5, 5), new Vec(6, 6, 6)))
                .blocks().size() == 2);
        check("shape: outline of a sphere is a shell", Hawking.outline(Shape.sphere(Vec.ZERO, 3), 0.5).stream()
                .allMatch(p -> p.length() > 2.2 && p.length() <= 3.0 + 1e-9));
    }

    private static void ballistics() {
        Vec from = new Vec(0, 64, 0);
        Vec to = new Vec(12, 70, -5);
        for (Ballistics.Body body : new Ballistics.Body[] {Ballistics.Body.LIVING, Ballistics.Body.ARROW, Ballistics.Body.VACUUM}) {
            Vec v = Ballistics.inTicks(from, to, 25, body);
            check("ballistics: lands in exactly that many ticks " + body, Ballistics.after(from, v, 25, body).near(to, 1e-9));
            // step it the way the game does
            Vec p = from;
            Vec vel = v;
            for (int i = 0; i < 25; i++) {
                p = p.add(vel);
                double vy = body.gravityFirst() ? (vel.y() - body.gravity()) * body.dragUp()
                        : vel.y() * body.dragUp() - body.gravity();
                vel = new Vec(vel.x() * body.dragSide(), vy, vel.z() * body.dragSide());
            }
            check("ballistics: the same as the game's own steps " + body, p.near(to, 1e-9));
        }
        var low = Ballistics.aim(from, new Vec(20, 64, 0), 1.5, Ballistics.Body.ARROW, false);
        var high = Ballistics.aim(from, new Vec(20, 64, 0), 1.5, Ballistics.Body.ARROW, true);
        check("ballistics: flat and lobbed shots", low.isPresent() && high.isPresent() && low.get().y() < high.get().y()
                && low.get().length() <= 1.5 && high.get().length() <= 1.5 && high.get().length() > 1.4);
        check("ballistics: out of range", Ballistics.aim(from, new Vec(1000, 64, 0), 1, Ballistics.Body.ARROW, false).isEmpty());
        check("ballistics: apex in a vacuum", near(Ballistics.apex(0.42, Ballistics.Body.VACUUM), 0.42 * 6 - 0.08 * 15));
        check("ballistics: a player's jump is about 1.25 blocks", Math.abs(Ballistics.apex(0.42, Ballistics.Body.LIVING) - 1.25) < 0.02);
    }

    private static void frames() {
        Geodesic.Frame f = Geodesic.Frame.of(new Vec(0, 65.62, 0), 0, 0);
        check("frame: right of south is west", f.right().near(Vec.WEST, 1e-9) && f.up().near(Vec.UP, 1e-9));
        check("frame: to world and back", f.toWorld(-1, 0, 2).near(new Vec(1, 65.62, 2), 1e-9)
                && f.toLocal(f.toWorld(3, -1, 4)).near(new Vec(3, -1, 4), 1e-9));
        Geodesic.Frame up = Geodesic.Frame.of(Vec.ZERO, 0, -90);
        check("frame: looking up, forward is up", up.forward().near(Vec.UP, 1e-9));
    }

    private static void scheduler() {
        Redshift clock = Redshift.client(); // no game here: tick it by hand
        StringBuilder log = new StringBuilder();
        clock.in(2, () -> log.append("a"));
        clock.in(0, () -> log.append("0"));
        Redshift.Task rep = clock.repeat(3, () -> log.append("r")).times(2);
        double[] last = {-1};
        int[] calls = {0};
        clock.during(4, t -> {
            last[0] = t;
            calls[0]++;
        });
        for (int i = 0; i < 10; i++) {
            clock.tick();
        }
        check("redshift: order and repeats", log.toString().equals("0arr") && !rep.cancelled());
        check("redshift: over ends at exactly 1", calls[0] == 4 && last[0] == 1.0);
        Redshift.Task cancelled = clock.in(1, () -> log.append("x"));
        cancelled.cancel();
        clock.tick();
        clock.tick();
        check("redshift: cancelled never runs", !log.toString().contains("x"));
        clock.reset();
    }

    private static void foam() {
        QuantumFoam.Foam a = QuantumFoam.seeded(1);
        QuantumFoam.Foam b = QuantumFoam.seeded(1);
        boolean same = true;
        for (int i = 0; i < 100; i++) {
            same &= a.nextLong() == b.nextLong();
        }
        check("foam: the same seed, the same stream", same);
        check("foam: another seed, another stream", QuantumFoam.seeded(1).nextLong() != QuantumFoam.seeded(2).nextLong());
        check("foam: the same key, the same stream", QuantumFoam.keyed(5, "mymod:daily", 3, true).nextLong()
                == QuantumFoam.keyed(5, "mymod:daily", 3, true).nextLong());
        check("foam: another key, another stream", QuantumFoam.keyed(5, "mymod:daily", 3).nextLong()
                != QuantumFoam.keyed(5, "mymod:daily", 4).nextLong());
        check("foam: 1 and 1L are the same key, \"1\" isn't", QuantumFoam.keyed(5, 1).nextLong() == QuantumFoam.keyed(5, 1L).nextLong()
                && QuantumFoam.keyed(5, 1).nextLong() != QuantumFoam.keyed(5, "1").nextLong());
        java.util.UUID u = java.util.UUID.fromString("f81d4fae-7dec-11d0-a765-00a0c91e6bf6");
        check("foam: UUIDs and Vecs as keys", QuantumFoam.keyed(9, u, new Vec(1, 2, 3)).nextLong()
                == QuantumFoam.keyed(9, java.util.UUID.fromString(u.toString()), new Vec(1, 2, 3)).nextLong());
        QuantumFoam.Foam used = QuantumFoam.keyed(7, "x");
        used.nextLong();
        used.nextLong();
        check("foam: fork doesn't care about draws", used.fork("y").nextLong() == QuantumFoam.keyed(7, "x").fork("y").nextLong());
        boolean refused = false;
        try {
            QuantumFoam.keyed(1, new Object());
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        check("foam: an unusable key is refused", refused);
        check("foam: a world's secret isn't its seed, and is stable", QuantumFoam.secret(42) != 42
                && QuantumFoam.secret(42) == QuantumFoam.secret(42) && QuantumFoam.secret(42) != QuantumFoam.secret(43));

        QuantumFoam.Foam r = QuantumFoam.seeded(99);
        int lo = Integer.MAX_VALUE;
        int hi = Integer.MIN_VALUE;
        for (int i = 0; i < 10_000; i++) {
            int v = r.between(-3, 3);
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        check("foam: between includes both ends", lo == -3 && hi == 3);
        check("foam: between on the edge", r.between(Integer.MAX_VALUE - 1, Integer.MAX_VALUE) >= Integer.MAX_VALUE - 1);
        List<Integer> nums = List.of(1, 2, 3, 4, 5, 6, 7, 8);
        List<Integer> sample = r.sample(nums, 5);
        check("foam: sample is distinct", sample.size() == 5 && new java.util.HashSet<>(sample).size() == 5 && nums.containsAll(sample));
        List<Integer> sh = r.shuffled(nums);
        check("foam: shuffled keeps everything", sh.size() == 8 && new java.util.HashSet<>(sh).equals(new java.util.HashSet<>(nums)));
        Vec sum = Vec.ZERO;
        boolean unit = true;
        for (int i = 0; i < 20_000; i++) {
            Vec d = r.direction();
            unit &= near(d.length(), 1);
            sum = sum.add(d);
        }
        check("foam: directions are unit and even", unit && sum.length() / 20_000 < 0.02);
        Shape ball = Shape.sphere(new Vec(10, 64, 10), 3);
        boolean in = true;
        for (int i = 0; i < 200; i++) {
            in &= r.inside(ball).map(ball::contains).orElse(false);
        }
        check("foam: points inside a shape", in);

        QuantumFoam.Pool<String> loot = QuantumFoam.<String>pool().add("diamond", 1).add("iron", 9).add("dirt", 90);
        java.util.Map<String, Integer> seen = new java.util.HashMap<>();
        for (int i = 0; i < 200_000; i++) {
            seen.merge(loot.roll(r), 1, Integer::sum);
        }
        check("foam: pool weights", Math.abs(seen.get("dirt") / 200_000.0 - 0.9) < 0.005
                && Math.abs(seen.get("iron") / 200_000.0 - 0.09) < 0.004 && Math.abs(seen.get("diamond") / 200_000.0 - 0.01) < 0.002);
        QuantumFoam.Pool<String> rare = QuantumFoam.<String>pool().add("star", 1).add("moon", 3);
        QuantumFoam.Pool<String> chest = QuantumFoam.<String>pool().add(rare, 1).add("moon", 1).nothing(2);
        check("foam: chance of, nested pools included", near(chest.chanceOf("moon"), 0.25 * 0.75 + 0.25)
                && near(chest.chanceOf("star"), 0.0625) && near(chest.chanceOf(null), 0.5));
        check("foam: outcomes", chest.outcomes().containsAll(java.util.Arrays.asList("star", "moon", null)) && chest.outcomes().size() == 3);
        check("foam: an empty pool rolls nothing", QuantumFoam.<String>pool().roll(r) == null);
        boolean negative = false;
        try {
            QuantumFoam.<String>pool().add("x", -1);
        } catch (IllegalArgumentException e) {
            negative = true;
        }
        check("foam: negative weights refused", negative);
        QuantumFoam.Pool<String> named = QuantumFoam.pool("selftest:named");
        named.add("a", 1);
        check("foam: named pools are listed", QuantumFoam.named().get("selftest:named") == named);
        boolean twice = false;
        try {
            QuantumFoam.pool("selftest:named");
        } catch (IllegalArgumentException e) {
            twice = true;
        }
        check("foam: pool names are unique", twice);
        check("foam: histogram", QuantumFoam.histogram(loot, 1000).startsWith("null, 1000 rolls")
                && QuantumFoam.histogram(loot, 1000).contains("dirt:"));

        QuantumFoam.Bag<String> bag = QuantumFoam.bag(List.of("a", "b", "c", "d"));
        boolean deals = true;
        String last = null;
        boolean noRepeat = true;
        for (int round = 0; round < 300; round++) {
            java.util.Set<String> got = new java.util.HashSet<>();
            for (int i = 0; i < 4; i++) {
                String s = bag.next(r);
                noRepeat &= !s.equals(last);
                last = s;
                got.add(s);
            }
            deals &= got.size() == 4;
        }
        check("foam: a bag deals everything once a round", deals);
        check("foam: a bag never repeats across a reshuffle", noRepeat);

        QuantumFoam.Pity pity = QuantumFoam.pity(0.25);
        check("foam: pity's step gives exactly its chance", Math.abs(QuantumFoam.Pity.rate(QuantumFoam.Pity.stepFor(0.25)) - 0.25) < 1e-9);
        int hits = 0;
        int streak = 0;
        int longest = 0;
        for (int i = 0; i < 200_000; i++) {
            if (pity.roll("p", r)) {
                hits++;
                streak = 0;
            } else {
                longest = Math.max(longest, ++streak);
            }
        }
        check("foam: pity hits as often as it says", Math.abs(hits / 200_000.0 - 0.25) < 0.005);
        check("foam: pity's dry streaks are short", longest < pity.longest() && pity.longest() <= 12);
        pity.roll("q", QuantumFoam.seeded(3));
        check("foam: pity streaks are per owner", pity.streak("q") <= 1 && pity.streak("nobody") == 0);
        QuantumFoam.reset();
        check("foam: reset forgets streaks", pity.streak("p") == 0 && pity.streak("q") == 0);
    }

    private enum Weather { CLEAR, RAIN, THUNDER }

    private static void penrose() {
        Penrose.Number blade = Penrose.number("selftest:blade", 7).range(0, 100);
        Penrose.touch("selftest:blade").by("swordplus").add(2);
        Penrose.touch("selftest:blade").by("enchanty").multiply(1.5);
        Penrose.Layer cap = Penrose.touch("selftest:blade").by("mymod").clamp(0, 12);
        check("penrose: clamp((base + adds) * factors)", blade.getAsDouble() == 12.0);
        cap.remove();
        check("penrose: removing a layer, and the cache notices", blade.getAsDouble() == 13.5);
        check("penrose: owner and explain", blade.explain(null).contains("+ 2.0 (swordplus)") && blade.explain(null).contains("× 1.5 (enchanty)")
                && blade.explain(null).startsWith("selftest:blade = 13.5"));
        check("penrose: apply to a base of one's own", blade.apply(10, null) == 18.0);

        // the same result to the last bit, whatever the order
        Random rnd = new Random(1);
        boolean stable = true;
        double expected = Double.NaN;
        List<Object[]> ops = new java.util.ArrayList<>();
        for (int i = 0; i < 30; i++) {
            ops.add(new Object[] {"mod" + rnd.nextInt(6), rnd.nextInt(3), rnd.nextDouble() * 3 - 1});
        }
        for (int trial = 0; trial < 200; trial++) {
            String id = "selftest:shuffle_" + trial;
            Penrose.Number n = Penrose.number(id, 0.1);
            List<Object[]> order = new java.util.ArrayList<>(ops);
            java.util.Collections.shuffle(order, rnd);
            for (Object[] op : order) {
                Penrose.Touch<Object> t = Penrose.touch(id).by((String) op[0]);
                double x = (double) op[2];
                switch ((int) op[1]) {
                    case 0 -> t.add(x);
                    case 1 -> t.multiply(1 + x / 10);
                    default -> t.add(x / 7);
                }
            }
            double v = n.getAsDouble();
            if (trial == 0) {
                expected = v;
            } else {
                stable &= Double.doubleToLongBits(v) == Double.doubleToLongBits(expected);
            }
        }
        check("penrose: any load order, the same bits", stable);

        Penrose.Number speed = Penrose.number("selftest:speed", 1);
        Penrose.touch("selftest:speed").by("a").set(2);
        Penrose.touch("selftest:speed").by("b").priority(5).set(3);
        check("penrose: the highest priority set wins", speed.getAsDouble() == 3.0 && speed.conflicts(null).isEmpty());
        Penrose.touch("selftest:speed").by("c").priority(5).set(4);
        check("penrose: a tie with different values: nobody wins", speed.getAsDouble() == 1.0
                && speed.conflicts(null).size() == 1 && speed.conflicts(null).get(0).contains("'b' sets 3.0")
                && speed.conflicts(null).get(0).contains("'c' sets 4.0"));
        Penrose.touch("selftest:speed").by("b").priority(5).set(4);
        check("penrose: within a mod, its last set counts; agreeing is fine", speed.getAsDouble() == 4.0 && speed.conflicts(null).isEmpty());

        Penrose.Number hp = Penrose.number("selftest:hp", 20).range(1, 30);
        Penrose.touch("selftest:hp").by("x").clamp(0, 5);
        Penrose.touch("selftest:hp").by("y").clamp(10, 50);
        check("penrose: ranges that don't overlap: none applies, the owner's range still does", hp.getAsDouble() == 20.0
                && hp.conflicts(null).size() == 1);
        Penrose.touch("selftest:hp").by("z").add(100);
        check("penrose: the owner's range is last", hp.getAsDouble() == 30.0);

        Penrose.Number ctx = Penrose.number("selftest:ctx", 10);
        Penrose.touch("selftest:ctx", String.class).by("s").add(5);
        Penrose.touch("selftest:ctx", Integer.class).by("i").when(i -> i > 3).multiply(2);
        Penrose.touch("selftest:ctx").by("f").add(o -> o instanceof Integer i ? i : 0);
        check("penrose: typed and conditional layers", ctx.getAsDouble() == 10.0 && ctx.getAsDouble("hi") == 15.0
                && ctx.getAsDouble(2) == 12.0 && ctx.getAsDouble(4) == 28.0);
        Penrose.touch("selftest:ctx").by("bad").when(o -> o.toString().isEmpty()).add(1000);
        check("penrose: a condition that throws doesn't count", ctx.getAsDouble() == 10.0);

        Penrose.touch("selftest:late").by("early").add(3);
        check("penrose: touched before declared, waiting", Penrose.declared("selftest:late").isEmpty()
                && Penrose.layers("selftest:late").size() == 1);
        check("penrose: declared later picks them up", Penrose.number("selftest:late", 1).getAsDouble() == 4.0);
        boolean again = false;
        try {
            Penrose.number("selftest:late", 2);
        } catch (IllegalArgumentException e) {
            again = true;
        }
        check("penrose: one declaration per id", again);
        boolean badId = false;
        try {
            Penrose.touch("No Spaces Please");
        } catch (IllegalArgumentException e) {
            badId = true;
        }
        check("penrose: ids look like mod:name", badId);

        Penrose.Choice<Boolean> pvp = Penrose.flag("selftest:pvp", true);
        Penrose.touch("selftest:pvp").by("peace").set(false);
        Penrose.touch("selftest:pvp").by("chaos").add(1);
        check("penrose: flags take set, and nothing else", !pvp.get() && pvp.conflicts(null).size() == 1);
        Penrose.Choice<Weather> weather = Penrose.choice("selftest:weather", Weather.CLEAR);
        Penrose.touch("selftest:weather").by("storms").priority(1).set(Weather.THUNDER);
        Penrose.touch("selftest:weather").by("wrong").priority(2).set("RAIN");
        check("penrose: choices, and a wrong type doesn't count", weather.get() == Weather.THUNDER
                && weather.explain(null).contains("THUNDER (storms, priority 1)"));
        check("penrose: everything is listed", Penrose.ids().containsAll(List.of("selftest:blade", "selftest:pvp", "selftest:late")));
    }

    /** Ties between sets (with MiracleLoader 1.45): each way one settles, the ones that don't, and any order. */
    private static void ties() {
        io.github.hronosin.miracle.api.Ties.reread();
        Penrose.Number s = Penrose.number("selftest:tie_suggest", 1);
        Penrose.touch("selftest:tie_suggest").by("a").suggest(5);
        check("ties: a suggestion alone counts", s.getAsDouble() == 5.0 && s.conflicts(null).isEmpty());
        Penrose.touch("selftest:tie_suggest").by("b").set(2);
        Penrose.touch("selftest:tie_suggest").by("c").priority(9).suggest(7);
        check("ties: a set beats suggestions, at any priority", s.getAsDouble() == 2.0 && s.conflicts(null).isEmpty()
                && s.explain(null).contains("settled by a set over a suggestion"));

        Penrose.Number twoSuggest = Penrose.number("selftest:tie_suggests", 1);
        Penrose.touch("selftest:tie_suggests").by("a").suggest(5);
        Penrose.touch("selftest:tie_suggests").by("b").suggest(6);
        check("ties: two suggestions that disagree, nothing declared: a conflict, the base stays",
                twoSuggest.getAsDouble() == 1.0 && twoSuggest.conflicts(null).size() == 1
                        && twoSuggest.conflicts(null).getFirst().contains("'a' suggests 5.0"));
        twoSuggest.merge(io.github.hronosin.miracle.api.Ties.Merge.MAX);
        check("ties: the owner's merge folds suggestions too", twoSuggest.getAsDouble() == 6.0);

        Penrose.Number ins = Penrose.number("selftest:tie_insist", 1);
        Penrose.touch("selftest:tie_insist").by("a").set(2);
        Penrose.touch("selftest:tie_insist").by("b").insist(3);
        Penrose.touch("selftest:tie_insist").by("c").set(4);
        check("ties: an insist wins over sets", ins.getAsDouble() == 3.0 && ins.explain(null).contains("settled by insist"));
        Penrose.touch("selftest:tie_insist").by("d").priority(1).set(9);
        check("ties: a higher priority still comes first", ins.getAsDouble() == 9.0);

        Penrose.Number two = Penrose.number("selftest:tie_insists", 1).merge(io.github.hronosin.miracle.api.Ties.Merge.MAX);
        Penrose.touch("selftest:tie_insists").by("a").insist(2);
        Penrose.touch("selftest:tie_insists").by("b").insist(3);
        Penrose.touch("selftest:tie_insists").by("c").yieldTo("a").set(4);
        check("ties: two insists still conflict, a merge and yields notwithstanding", two.getAsDouble() == 1.0
                && two.conflicts(null).size() == 1 && two.conflicts(null).getFirst().contains("'b' insists on 3.0"));

        Penrose.Number y = Penrose.number("selftest:tie_yield", 1);
        Penrose.touch("selftest:tie_yield").by("a").yieldTo("b").set(2);
        Penrose.touch("selftest:tie_yield").by("b").set(3);
        check("ties: a mod that yields steps out", y.getAsDouble() == 3.0
                && y.explain(null).contains("'a' yields to 'b': 'b''s 3.0 stands"));
        Penrose.Number circle = Penrose.number("selftest:tie_circle", 1);
        Penrose.touch("selftest:tie_circle").by("a").yieldTo("b").set(2);
        Penrose.touch("selftest:tie_circle").by("b").yieldTo("a").set(3);
        check("ties: yields in a circle settle nothing", circle.getAsDouble() == 1.0 && circle.conflicts(null).size() == 1);

        Penrose.Number max = Penrose.number("selftest:tie_max", 0).merge(io.github.hronosin.miracle.api.Ties.Merge.MAX);
        Penrose.Number min = Penrose.number("selftest:tie_min", 0).merge(io.github.hronosin.miracle.api.Ties.Merge.MIN);
        Penrose.Number mean = Penrose.number("selftest:tie_mean", 0).merge(io.github.hronosin.miracle.api.Ties.Merge.MEAN);
        for (String id : List.of("selftest:tie_max", "selftest:tie_min", "selftest:tie_mean")) {
            Penrose.touch(id).by("a").set(2);
            Penrose.touch(id).by("b").set(5);
            Penrose.touch(id).by("c").set(3);
            Penrose.touch(id).by("d").add(1);
        }
        check("ties: the owner's merge: max, min, mean (and the adds still on top)", max.getAsDouble() == 6.0
                && min.getAsDouble() == 3.0 && near(mean.getAsDouble(), 10.0 / 3 + 1)
                && max.explain(null).contains("settled by merge max") && max.conflicts(null).isEmpty());
        Penrose.Choice<Boolean> any = Penrose.flag("selftest:tie_any", false).merge(io.github.hronosin.miracle.api.Ties.Merge.ANY);
        Penrose.Choice<Boolean> all = Penrose.flag("selftest:tie_all", true).merge(io.github.hronosin.miracle.api.Ties.Merge.ALL);
        for (String id : List.of("selftest:tie_any", "selftest:tie_all")) {
            Penrose.touch(id).by("a").set(true);
            Penrose.touch(id).by("b").set(false);
        }
        check("ties: a flag's any and all", any.get() && !all.get());
        Penrose.Choice<List<String>> union = Penrose.choice("selftest:tie_union", List.of("dirt"))
                .merge(io.github.hronosin.miracle.api.Ties.Merge.UNION);
        Penrose.touch("selftest:tie_union").by("b").set(List.of("gold", "iron"));
        Penrose.touch("selftest:tie_union").by("a").set(List.of("iron", "coal"));
        check("ties: a list's union, in the order of the mods' ids", union.get().equals(List.of("iron", "coal", "gold")));
        check("ties: a merge that doesn't fit the value is refused",
                throwsIae(() -> Penrose.number("selftest:tie_bad", 0).merge(io.github.hronosin.miracle.api.Ties.Merge.ANY))
                        && throwsIae(() -> Penrose.flag("selftest:tie_bad2", true).merge(io.github.hronosin.miracle.api.Ties.Merge.MAX))
                        && throwsIae(() -> Penrose.choice("selftest:tie_bad3", "x").merge(io.github.hronosin.miracle.api.Ties.Merge.UNION)));

        // the player as the judge: written down, picked, settled on the "next start"
        java.nio.file.Path file = io.github.hronosin.miracle.api.Ties.file();
        Penrose.Number judged = Penrose.number("selftest:tie_judged", 1);
        Penrose.touch("selftest:tie_judged").by("left").set(2);
        Penrose.touch("selftest:tie_judged").by("right").set(3);
        String text = "";
        try {
            judged.getAsDouble();
            judged.getAsDouble();
            text = java.nio.file.Files.readString(file);
        } catch (java.io.IOException e) {
            check("ties: ties.toml is written: " + e, false);
        }
        String key = "tie-" + text.lines().filter(l -> l.contains("Penrose selftest:tie_judged | left, right"))
                .map(l -> l.substring(4, l.indexOf(' '))).findFirst().orElse("?");
        check("ties: a tie nothing settles is written down once, with both values", judged.getAsDouble() == 1.0
                && text.contains("#   'left' sets 2.0") && text.contains("#   'right' sets 3.0")
                && text.split("Penrose selftest:tie_judged", -1).length == 3 && !key.equals("tie-?"));
        try {
            java.nio.file.Files.writeString(file, text.replace("pick-" + key.substring(4) + " = \"\"",
                    "pick-" + key.substring(4) + " = \"right\""));
        } catch (java.io.IOException e) {
            check("ties: ties.toml is written to: " + e, false);
        }
        io.github.hronosin.miracle.api.Ties.reread();
        check("ties: the player's pick settles it from the next start", judged.getAsDouble() == 3.0
                && judged.explain(null).contains("the player picked 'right'")
                && io.github.hronosin.miracle.api.Ties.report().stream().anyMatch(l -> l.contains("settled by the player")));
        circle.getAsDouble();     // read again after the "new start": open again
        check("ties: the report (what /horizon ties shows) lists what settled each tie, then those still open",
                io.github.hronosin.miracle.api.Ties.report().stream().anyMatch(l -> l.startsWith("Penrose selftest:tie_judged: settled by the player"))
                        && io.github.hronosin.miracle.api.Ties.report().stream().anyMatch(l -> l.startsWith("Penrose selftest:tie_circle: 'a' sets")
                        && l.endsWith("Not settled: pick in " + file + ".")));

        // the core promise: whatever order the words come in, the same outcome, to the bit
        Object[][] words = {
            {"a", "set", 2.0, 0, ""}, {"b", "insist", 7.0, 0, ""}, {"c", "set", 3.0, 0, "d"}, {"d", "suggest", 11.0, 3, ""},
            {"e", "set", 5.0, 1, ""}, {"f", "set", 13.0, 1, "e"}, {"g", "insist", 17.0, 1, ""}, {"h", "suggest", 0.5, 0, ""}
        };
        String[] how = {"one insist at the top", "yields at the top", "a merge at the top", "two insists"};
        double[] expected = {7 + 0.5, 5 + 0.6, 9 + 0.6, 1 + 0.8};
        for (int scene = 0; scene < how.length; scene++) {
            String want = null;
            boolean same = true;
            double first = Double.NaN;
            Random r = new Random(scene);
            for (int order = 0; order < 120; order++) {
                String id = "selftest:tie_order_" + scene + "_" + order;
                Penrose.Number n = Penrose.number(id, 1);
                if (scene == 2) {
                    n.merge(io.github.hronosin.miracle.api.Ties.Merge.MEAN);
                }
                List<Object[]> shuffled = new java.util.ArrayList<>(List.of(words));
                java.util.Collections.shuffle(shuffled, r);
                for (Object[] w : shuffled) {
                    int prio = (int) w[3];
                    if (scene == 0 && prio == 1) {
                        continue;                       // only the priority 0 words: b insists
                    }
                    if (scene == 1 && (w[0].equals("g") || w[0].equals("b"))) {
                        continue;                       // no insists: f yields to e
                    }
                    if (scene == 2 && w[1].equals("insist")) {
                        continue;                       // no insists: e and f merge at the mean
                    }
                    Penrose.Touch<Object> t = Penrose.touch(id).by((String) w[0]).priority(prio);
                    if (!((String) w[4]).isEmpty() && scene != 2) {
                        t = t.yieldTo((String) w[4]);
                    }
                    double v = scene == 3 && w[0].equals("e") ? 23.0 : (double) w[2];
                    switch ((String) w[1]) {
                        case "set" -> t.set(v);
                        case "insist" -> t.insist(v);
                        default -> t.suggest(v);
                    }
                    if (scene == 3 && w[0].equals("e")) {
                        Penrose.touch(id).by("e2").priority(1).insist(29.0);
                    }
                    t.add(0.1);
                }
                String got = Long.toHexString(Double.doubleToLongBits(n.getAsDouble())) + " " + n.conflicts(null).size();
                if (want == null) {
                    want = got;
                    first = n.getAsDouble();
                } else {
                    same &= got.equals(want);
                }
            }
            check("ties: " + how[scene] + ": 120 orders, one outcome (" + first + ")", same && near(first, expected[scene])
                    && (scene == 3) == !want.endsWith(" 0"));
        }
    }

    private static void wormhole() {
        java.util.function.Function<String, String> up = String::toUpperCase;
        java.util.function.Function<String, String> down = String::toLowerCase;
        Wormhole.Offer a = Wormhole.offer("selftest:case", up);
        check("wormhole: one offer, found", Wormhole.seek("selftest:case", java.util.function.Function.class).orElse(null) == up);
        check("wormhole: the wrong type finds nothing", Wormhole.seek("selftest:case", Runnable.class).isEmpty()
                && Wormhole.seek("selftest:nobody", Object.class).isEmpty());
        Wormhole.Offer b = Wormhole.offer("selftest:case", down).priority(5);
        check("wormhole: the higher priority wins; all() lists both", Wormhole.seek("selftest:case", Object.class).orElse(null) == down
                && Wormhole.all("selftest:case", Object.class).equals(List.of(down, up)));
        Wormhole.Offer same = Wormhole.offer("selftest:case", down).priority(5);
        check("wormhole: the same offer twice is no tie", Wormhole.seek("selftest:case", Object.class).orElse(null) == down);
        Wormhole.Offer c = Wormhole.offer("selftest:case", (java.util.function.Function<String, String>) String::strip).priority(5);
        check("wormhole: a tie: nobody wins", Wormhole.seek("selftest:case", Object.class).isEmpty()
                && Wormhole.report().contains("selftest:case: nobody wins"));
        c.withdraw();
        same.withdraw();
        check("wormhole: withdrawn", Wormhole.seek("selftest:case", Object.class).orElse(null) == down
                && Wormhole.report().contains("  <- wins") && a.mod().equals("event-horizon"));
        b.withdraw();
        a.withdraw();
        check("wormhole: all gone", Wormhole.all("selftest:case", Object.class).isEmpty());
        Wormhole.Bridge bridge = Wormhole.to("create>=6.0");
        check("wormhole: no game, no bridge", !bridge.possible() && !bridge.open("nowhere.Bridge")
                && bridge.state() == Wormhole.State.CLOSED && bridge.why().equals("no MiracleLoader running"));
        boolean twice = false;
        try {
            bridge.open("nowhere.Bridge");
        } catch (IllegalStateException e) {
            twice = true;
        }
        check("wormhole: a bridge opens once", twice && Wormhole.bridges().contains(bridge)
                && Wormhole.report().contains("event-horizon -> create >= 6.0: closed (no MiracleLoader running) [nowhere.Bridge]"));
        boolean bad = false;
        try {
            Wormhole.to("Not A Mod");
        } catch (IllegalArgumentException e) {
            bad = true;
        }
        check("wormhole: mod ids are checked", bad);
        check("wormhole: versions compare like the loader's", Wormhole.compare("1.10", "1.9") > 0 && Wormhole.compare("6.0", "6") == 0
                && Wormhole.compare("6.0.1-beta", "6.0.2") < 0);
    }

    private static final String CLASSIC_VSH = String.join("\n",
            "#version 150",
            "",
            "#moj_import <minecraft:projection.glsl>",
            "",
            "in vec3 Position;",
            "in vec4 Color;",
            "",
            "out vec4 vertexColor;",
            "flat out int glow;",
            "",
            "void helper(in vec3 a, out vec3 b) {",
            "    b = a;",
            "}",
            "",
            "void main() {",
            "    gl_Position = ProjMat * vec4(Position, 1.0);",
            "    vertexColor = Color;",
            "}");

    /** Shaped like 26.1's pipeline: the constructor takes its colour target before the depth state. */
    static final class Fake261 {
        private final String location;
        private final String vertexShader;
        private final String fragmentShader;
        private final List<String> samplers;
        private final List<Integer> uniforms;
        private final Object depth;
        private final boolean cull;
        private final Long colorTargetState;
        private final int sortKey;

        Fake261(String l, String v, String f, List<String> s, List<Integer> u, Long target, Object depth, boolean cull, int key) {
            location = l; vertexShader = v; fragmentShader = f; samplers = s; uniforms = u; colorTargetState = target;
            this.depth = depth; this.cull = cull; sortKey = key;
        }
    }

    /** Shaped like 26.3's: shaders by stage, lists held where the constructor takes arrays, two ints. */
    static final class Fake263 {
        private final String location;
        private final java.util.Map<String, String> shaders;
        private final java.util.Collection<Character> groups;
        private final List<Long> colorTargetStates;
        private final boolean cull;
        private final List<Double> formats;
        private final int pushConstantSize;
        private final int sortKey;

        Fake263(String l, java.util.Map<String, String> sh, java.util.Collection<Character> g, Long[] targets, boolean cull,
                Double[] formats, int push, int key) {
            location = l; shaders = sh; groups = g; colorTargetStates = List.of(targets); this.cull = cull;
            this.formats = List.of(formats); pushConstantSize = push; sortKey = key;
        }
    }

    private static Object copied(Object base, java.util.Map<String, Object> changes) throws ReflectiveOperationException {
        List<java.lang.reflect.Field> fields = new java.util.ArrayList<>();
        java.util.Map<String, Object> values = new java.util.LinkedHashMap<>();
        for (java.lang.reflect.Field f : base.getClass().getDeclaredFields()) {
            f.setAccessible(true);
            fields.add(f);
            values.put(f.getName(), f.get(base));
        }
        values.putAll(changes);
        return LensingCopy.construct(base.getClass(), fields, values);
    }

    private static void pipelines() {
        Lensing.Pipeline p = Lensing.pipeline("mymod:glow");
        check("pipelines: shaders default to <ns>:core/<name>", p.vertex.equals("mymod:core/glow") && p.fragment.equals("mymod:core/glow"));
        check("pipelines: CUTOUT unless said", p.base == Lensing.Base.CUTOUT && p.blend == null && p.cull == null);
        p.like(Lensing.Base.EYES).blend(Lensing.Blend.ADDITIVE).cull(true).shaders("mymod:core/a", "mymod:core/b");
        check("pipelines: settings kept", p.base == Lensing.Base.EYES && p.blend == Lensing.Blend.ADDITIVE && p.cull
                && p.vertex.equals("mymod:core/a") && p.fragment.equals("mymod:core/b"));
        check("pipelines: an id without a namespace is refused", throwsIae(() -> Lensing.pipeline("glow")));
        check("pipelines: a shader id without one too", throwsIae(() -> Lensing.pipeline("a:b").shaders("x", "a:y")));
        try {
            Fake261 a = new Fake261("minecraft:pipeline/entity", "minecraft:core/entity", "minecraft:core/entity",
                    List.of("Sampler0"), List.of(7), 1L, "depth", false, 42);
            Fake261 b = (Fake261) copied(a, java.util.Map.of("location", "m:pipeline/glow", "vertexShader", "m:core/v",
                    "fragmentShader", "m:core/f", "cull", true, "colorTargetState", 9L));
            check("pipelines: 26.1-shaped copy, each field from its own", b.location.equals("m:pipeline/glow")
                    && b.vertexShader.equals("m:core/v") && b.fragmentShader.equals("m:core/f") && b.samplers.equals(List.of("Sampler0"))
                    && b.uniforms.equals(List.of(7)) && b.depth.equals("depth") && b.cull && b.colorTargetState == 9L && b.sortKey == 42);
            Fake263 c = new Fake263("minecraft:pipeline/entity", java.util.Map.of("VERTEX", "x", "FRAGMENT", "y"), List.of('g'),
                    new Long[] {1L, 2L}, false, new Double[] {0.5}, 16, 42);
            Fake263 d = (Fake263) copied(c, java.util.Map.of("colorTargetStates", List.of(9L, 2L)));
            check("pipelines: 26.3-shaped copy, lists into arrays, ints in order", d.colorTargetStates.equals(List.of(9L, 2L))
                    && d.formats.equals(List.of(0.5)) && d.pushConstantSize == 16 && d.sortKey == 42 && d.groups.equals(List.of('g'))
                    && d.shaders.get("VERTEX").equals("x"));
        } catch (ReflectiveOperationException | RuntimeException e) {
            check("pipelines: copies made (" + e + ")", false);
        }
    }

    private static void radiation() {
        Radiation r = Hawking.radiation("selftest:spark").lifetime(5, 9).gravity(0.5f).size(0.3f, 0f)
                .color(0xFF0000, 0x0000FF).fades().glows().animated();
        check("radiation: settings kept", r.minLife == 5 && r.maxLife == 9 && r.gravity == 0.5f && r.sizeFrom == 0.3f
                && r.sizeTo == 0f && r.colorFrom == 0xFF0000 && r.colorTo == 0x0000FF && r.alphaTo == 0f && r.glows && r.animated);
        check("radiation: once per id", throwsIae(() -> Hawking.radiation("selftest:spark")));
        check("radiation: an id with a namespace", throwsIae(() -> Hawking.radiation("spark")));
        check("radiation: a lifetime of at least a tick", throwsIae(() -> Hawking.radiation("selftest:a").lifetime(0)));
        check("radiation: through a particle pipeline only",
                throwsIae(() -> Hawking.radiation("selftest:b").through(Lensing.pipeline("selftest:glow"))));
        Lensing.Pipeline particles = Lensing.pipeline("selftest:sparkle").like(Lensing.Base.PARTICLE);
        check("radiation: a particle pipeline taken", Hawking.radiation("selftest:c").through(particles).pipeline == particles);
        check("radiation: not made before the registries", throwsIse(() -> r.get()));
    }

    /** Facing modes and directions (0.9). */
    private static void billboards() {
        java.util.function.BiFunction<String, String, Snowstorm.Effect> fx = (mode, extra) -> Snowstorm.read("selftest:b", """
                {"particle_effect": {"description": {"basic_render_parameters": {"texture": "textures/particle/a"}},
                  "components": {"minecraft:emitter_rate_instant": {"num_particles": 1}, "minecraft:emitter_lifetime_once": {},
                    "minecraft:emitter_shape_point": {"direction": [0, 0, 1]}, "minecraft:particle_initial_speed": 2,
                    "minecraft:particle_appearance_billboard": {"size": [0.4, 0.1], "facing_camera_mode": "%s" %s}%s}}}"""
                .formatted(mode, "", extra));
        Snowstorm.Effect streak = fx.apply("direction_x", "");
        Snowstorm.Emitter e = new Snowstorm.Emitter(streak, new java.util.Random(6), 10);
        e.tick();
        Snowstorm.Particle p = e.spawn();
        check("billboards: direction_x, pointing where it goes", streak.facing == Snowstorm.Facing.DIRECTION_X
                && near(p.direction[2], 2) && near(p.direction[0], 0) && streak.notes.isEmpty());
        check("billboards: wide, turned so it looks a quarter as tall", near(p.size, 0.4) && p.wide && near(Math.cos(p.tilt), 0.25));
        java.util.Map<String, Snowstorm.Facing> modes = java.util.Map.of("lookat_direction", Snowstorm.Facing.LOOKAT_DIRECTION,
                "direction_z", Snowstorm.Facing.DIRECTION_Z, "emitter_transform_xz", Snowstorm.Facing.EMITTER_XZ,
                "rotate_y", Snowstorm.Facing.Y, "lookat_xyz", Snowstorm.Facing.XYZ);
        boolean all = true;
        for (var m : modes.entrySet()) {
            all &= fx.apply(m.getKey(), "").facing == m.getValue();
        }
        check("billboards: Bedrock's facing modes by name", all);
        Snowstorm.Effect odd = fx.apply("sideways", "");
        check("billboards: a mode Bedrock doesn't have is said", odd.facing == Snowstorm.Facing.XYZ
                && odd.notes.stream().anyMatch(n -> n.contains("sideways")));
        Snowstorm.Effect custom = Snowstorm.read("selftest:c", """
                {"particle_effect": {"description": {"basic_render_parameters": {"texture": "textures/particle/a"}},
                  "components": {"minecraft:emitter_rate_instant": {}, "minecraft:particle_initial_speed": 0,
                    "minecraft:particle_appearance_billboard": {"size": [0.1, 0.1], "facing_camera_mode": "direction_y",
                      "direction": {"mode": "custom", "custom_direction": [1, "v.particle_age", 0]}}}}}""");
        Snowstorm.Emitter ce = new Snowstorm.Emitter(custom, new java.util.Random(7), 10);
        ce.tick();
        Snowstorm.Particle cp = ce.spawn();
        check("billboards: a custom direction, by Molang", near(cp.direction[0], 1) && near(cp.direction[1], 0));
        Snowstorm.Effect still = fx.apply("direction_z", "");
        Snowstorm.Emitter se = new Snowstorm.Emitter(still, new java.util.Random(8), 10);
        se.tick();
        Snowstorm.Particle sp = se.spawn();
        sp.v = new double[]{0, 0.001, 0};
        sp.tick();
        check("billboards: too slow to say, the last direction stays", near(sp.direction[2], 2));
    }

    /** Bedrock's events and what follows an entity (0.8), without a game: what reaches the sink, and when. */
    private static void events() {
        String json = """
                {"particle_effect": {
                  "description": {"identifier": "selftest:ident", "basic_render_parameters": {"texture": "textures/particle/a"}},
                  "events": {
                    "born": {"expression": "v.count = v.count + 1;", "log": "born"},
                    "bell": {"sound_effect": {"event_name": "minecraft:block.note_block.bell"}},
                    "pick": {"randomize": [{"weight": 1, "log": "a"}, {"weight": 0, "log": "b"}]},
                    "boom": {"particle_effect": {"effect": "selftest:child", "type": "emitter", "pre_effect_expression": "v.power = 3;"}},
                    "seq": {"sequence": [{"log": "one"}, {"log": "two"}]},
                    "hit": {"particle_effect": {"effect": "minecraft:flame", "type": "particle_with_velocity"}},
                    "gone": {"log": "particle gone"},
                    "walk": {"log": "walked"},
                    "step": {"log": "step"}
                  },
                  "components": {
                    "minecraft:emitter_lifetime_events": {"creation_event": "born", "expiration_event": ["boom", "seq"],
                      "timeline": {"0.1": "bell", "0.2": "pick"}, "travel_distance_events": {"1.5": "walk"},
                      "looping_travel_distance_events": [{"distance": 1, "effects": ["step"]}]},
                    "minecraft:emitter_lifetime_once": {"active_time": 0.5},
                    "minecraft:emitter_rate_instant": {"num_particles": 2},
                    "minecraft:emitter_shape_entity_aabb": {},
                    "minecraft:emitter_local_space": {"position": true, "rotation": true, "velocity": true},
                    "minecraft:particle_initial_speed": [0, -5, 0],
                    "minecraft:particle_lifetime_expression": {"max_lifetime": 1},
                    "minecraft:particle_lifetime_events": {"expiration_event": "gone", "timeline": {"0.05": "nope"}},
                    "minecraft:particle_motion_collision": {"events": [{"event": "hit", "min_speed": 4}]},
                    "minecraft:particle_appearance_billboard": {"size": [0.1, 0.1]}
                  }}}""";
        Snowstorm.Effect fx = Snowstorm.read("selftest:events", json);
        check("events: a name that isn't in events is said", fx.notes.size() == 1 && fx.notes.getFirst().contains("nope"));
        check("events: local space and identifier", fx.localPosition && fx.localRotation && fx.localVelocity
                && "selftest:ident".equals(fx.identifier));
        java.util.List<String> got = new java.util.ArrayList<>();
        Snowstorm.Sink sink = new Snowstorm.Sink() {
            @Override
            public void effect(String id, String type, java.util.Map<String, Double> given, double[] velocity) {
                got.add("effect " + id + " " + type + " " + given + (velocity == null ? "" : " " + java.util.Arrays.toString(velocity)));
            }

            @Override
            public void sound(String id) {
                got.add("sound " + id);
            }

            @Override
            public void log(String text) {
                got.add("log " + text);
            }
        };
        Snowstorm.Emitter e = new Snowstorm.Emitter(fx, new java.util.Random(3), 10, sink, java.util.Map.of());
        check("events: creation runs its expression and logs", got.equals(java.util.List.of("log born"))
                && e.frame.get(fx.names.slot("v.count")) == 1);
        e.box = new double[]{-0.3, 0, -0.3, 0.3, 1.8, 0.3};
        int n = 0;
        for (int i = 0; i < 6; i++) {
            n += e.tick();
        }
        check("events: an emitter's timeline, by its age", got.contains("sound minecraft:block.note_block.bell")
                && got.contains("log a") && !got.contains("log b") && n == 2);
        Snowstorm.Particle p = e.spawn();
        check("entity_aabb: inside the box it follows", p.x[0] >= -0.3 && p.x[0] <= 0.3 && p.x[1] >= 0 && p.x[1] <= 1.8);
        got.clear();
        e.moved(0.7);
        e.moved(0.9);
        e.moved(0.5);
        check("events: travel, once at 1.5 and every 1 block", got.equals(java.util.List.of("log walked", "log step", "log step")));
        got.clear();
        p.sink = sink;
        p.created();
        p.tick();
        p.moved(p.x.clone(), new boolean[]{false, true, false});
        check("events: a collision hard enough, with the speed it hit at",
                got.equals(java.util.List.of("effect minecraft:flame particle_with_velocity {} [0.0, -5.0, 0.0]")));
        got.clear();
        p.die();
        p.die();
        check("events: expiration once", got.equals(java.util.List.of("log particle gone")));
        got.clear();
        for (int i = 0; i < 10 && !e.done; i++) {
            e.tick();
        }
        check("events: an emitter's end, with what pre_effect_expression hands on",
                got.equals(java.util.List.of("effect selftest:child emitter {variable.power=3.0}", "log one", "log two")));
        Snowstorm.Effect child = Snowstorm.read("selftest:child", """
                {"particle_effect": {"description": {"basic_render_parameters": {"texture": "textures/particle/a"}},
                  "components": {"minecraft:emitter_initialization": {"creation_expression": "v.twice = v.power * 2;"},
                    "minecraft:emitter_rate_instant": {}, "minecraft:particle_appearance_billboard": {"size": [1, 1]}}}}""");
        Snowstorm.Emitter ce = new Snowstorm.Emitter(child, new java.util.Random(4), 10, Snowstorm.Sink.NONE,
                java.util.Map.of("variable.power", 3.0, "variable.unknown", 9.0));
        check("events: a child effect gets its variables by name", ce.frame.get(child.names.slot("v.twice")) == 6
                && child.names.find("v.unknown") == -1);
        Snowstorm.Emitter point = new Snowstorm.Emitter(fx, new java.util.Random(5), 10);
        point.tick();
        Snowstorm.Particle q = point.spawn();
        check("entity_aabb: following nothing, a point", q.x[0] == 0 && q.x[1] == 0 && q.x[2] == 0);
    }

    /** Bedrock particle files, as Snowstorm writes them, played without a game. */
    private static void snowstorm() {
        String burst = """
                {
                  "format_version": "1.10.0",
                  "particle_effect": {
                    "description": {
                      "identifier": "snowstorm:burst",
                      "basic_render_parameters": {"material": "particles_add", "texture": "textures/particle/sheet"}
                    },
                    "curves": {
                      "variable.grow": {"type": "linear", "input": "v.particle_age", "horizontal_range": "v.particle_lifetime",
                                        "nodes": [0, 1, 0.5]},
                      "variable.smooth": {"type": "catmull_rom", "input": "v.particle_age", "horizontal_range": 2,
                                          "nodes": [9, 0, 1, 9]}
                    },
                    "events": {"pop": {"sound_effect": {"event_name": "random.pop"}}},
                    "components": {
                      "minecraft:emitter_initialization": {"creation_expression": "v.hue = 0.25;"},
                      "minecraft:emitter_local_space": {"position": true},
                      "minecraft:emitter_rate_instant": {"num_particles": 40},
                      "minecraft:emitter_lifetime_once": {"active_time": 0.5},
                      "minecraft:emitter_shape_sphere": {"offset": [0, 1, 0], "radius": 2, "surface_only": true, "direction": "outwards"},
                      "minecraft:particle_initial_speed": 4,
                      "minecraft:particle_lifetime_expression": {"max_lifetime": 1},
                      "minecraft:particle_motion_dynamic": {"linear_acceleration": [0, -10, 0]},
                      "minecraft:particle_appearance_billboard": {
                        "size": ["v.grow * 0.2", "v.grow * 0.2"], "facing_camera_mode": "lookat_xyz",
                        "uv": {"texture_width": 32, "texture_height": 8,
                               "flipbook": {"base_UV": [0, 0], "size_UV": [8, 8], "step_UV": [8, 0], "max_frame": 4,
                                            "stretch_to_lifetime": true}}
                      },
                      "minecraft:particle_appearance_tinting": {"color": {"interpolant": "v.particle_age / v.particle_lifetime",
                        "gradient": {"0.0": "#FFFF0000", "1.0": "#000000FF"}}}
                    }
                  }
                }""";
        Snowstorm.Effect fx = Snowstorm.read("selftest:burst", burst);
        check("snowstorm: material and texture", fx.material == Snowstorm.Material.ADD && "selftest:sheet".equals(fx.texture));
        check("snowstorm: events and local space are read now, without a word", fx.notes.isEmpty() && fx.events.containsKey("pop"));
        Snowstorm.Emitter e = new Snowstorm.Emitter(fx, new java.util.Random(1), 10);
        int first = e.tick();
        int second = e.tick();
        check("snowstorm: an instant emitter makes them all at once", first == 40 && second == 0);
        java.util.List<Snowstorm.Particle> ps = new java.util.ArrayList<>();
        for (int i = 0; i < first; i++) {
            ps.add(e.spawn());
        }
        boolean onSphere = true;
        boolean outwards = true;
        for (Snowstorm.Particle p : ps) {
            double dx = p.x[0];
            double dy = p.x[1] - 1;
            double dz = p.x[2];
            onSphere &= near(Math.sqrt(dx * dx + dy * dy + dz * dz), 2);
            outwards &= near(p.v[0] * dx + p.v[1] * dy + p.v[2] * dz, 4 * 2);   // speed 4 along the radius
        }
        check("snowstorm: on the sphere's surface, around its offset", onSphere);
        check("snowstorm: outwards at the initial speed", outwards);
        Snowstorm.Particle p = ps.getFirst();
        double vy = p.v[1];
        for (int i = 0; i < 10; i++) {
            p.tick();
            p.moved(new double[]{p.x[0] + p.step[0], p.x[1] + p.step[1], p.x[2] + p.step[2]}, new boolean[3]);
        }
        check("snowstorm: acceleration, in blocks a second", near(p.v[1], vy - 5));
        check("snowstorm: a linear curve, by age over lifetime", Math.abs(p.size - 0.2) < 1e-9);   // age 0.5 of 1: nodes 0, 1, 0.5
        int frameNo = (int) Math.floor(p.age / p.lifetime * 4);
        check("snowstorm: a flipbook stretched over its life", (frameNo == 1 || frameNo == 2) && near(p.u0, frameNo * 8 / 32.0)
                && near(p.u1, (frameNo + 1) * 8 / 32.0) && near(p.v0, 0) && near(p.v1, 1));
        check("snowstorm: a gradient, #AARRGGBB", near(p.r, 0.5) && near(p.g, 0) && near(p.b, 0.5) && near(p.a, 0.5));
        check("snowstorm: catmull_rom runs through its inner nodes",
                near(Snowstorm.curve(fx.curves.get(1), 0), 0) && near(Snowstorm.curve(fx.curves.get(1), 1), 1));
        check("snowstorm: the emitter's variables, seen by its particles", p.frame.get(fx.names.slot("v.hue")) == 0.25);
        for (int i = 0; i < 20 && p.tick(); i++) {
            p.moved(p.x, new boolean[3]);
        }
        check("snowstorm: a particle dies at its lifetime, and the emitter knows", p.dead && e.alive == first - 1);
        for (int i = 0; i < 20; i++) {
            e.tick();
        }
        check("snowstorm: a once emitter ends after its active time", e.done);

        String fountain = """
                {"format_version": "1.10.0", "particle_effect": {
                  "description": {"identifier": "x:y", "basic_render_parameters": {"material": "particles_alpha", "texture": "textures/blocks/stone"}},
                  "components": {
                    "minecraft:emitter_rate_steady": {"spawn_rate": 20, "max_particles": 3},
                    "minecraft:emitter_lifetime_looping": {"active_time": 1},
                    "minecraft:emitter_shape_disc": {"radius": 1, "plane_normal": "y", "direction": [0, 1, 0]},
                    "minecraft:particle_initial_speed": 2,
                    "minecraft:particle_lifetime_expression": {"max_lifetime": "v.particle_random_1 + 1"},
                    "minecraft:particle_kill_plane": [0, 1, 0, -0.5],
                    "minecraft:particle_motion_collision": {"enabled": true, "coefficient_of_restitution": 0.5},
                    "minecraft:particle_appearance_billboard": {"size": [0.1, 0.3], "uv": {"texture_width": 16, "texture_height": 16, "uv": [4, 4], "uv_size": [8, 8]}},
                    "minecraft:particle_appearance_tinting": {"color": ["v.particle_random_2", 0.5, "math.nope(1)", 1]},
                    "minecraft:particle_appearance_lighting": {}
                  }}}""";
        Snowstorm.Effect f2 = Snowstorm.read("selftest:fountain", fountain);
        check("snowstorm: a texture outside textures/particle/ is said", f2.texture == null
                && f2.notes.stream().anyMatch(n -> n.contains("textures/particle/")));
        check("snowstorm: unknown Molang is said, a billboard that isn't square isn't any more",
                f2.notes.stream().anyMatch(n -> n.contains("math.nope")) && f2.notes.stream().noneMatch(n -> n.contains("square")));
        check("snowstorm: alpha material, lit", f2.material == Snowstorm.Material.ALPHA && f2.lit && !fx.lit);
        Snowstorm.Emitter steady = new Snowstorm.Emitter(f2, new java.util.Random(2), 3);
        int made = 0;
        for (int i = 0; i < 10; i++) {
            int n = steady.tick();
            for (int k = 0; k < n; k++) {
                Snowstorm.Particle q = steady.spawn();
                made++;
                check("snowstorm: in the disc, going its way", near(q.x[1], 0) && q.x[0] * q.x[0] + q.x[2] * q.x[2] <= 1 + 1e-9
                        && near(q.v[1], 2) && near(q.v[0], 0));
            }
        }
        check("snowstorm: a steady emitter keeps under max_particles", made == 3 && steady.alive == 3);
        Snowstorm.Effect flood = Snowstorm.read("selftest:flood", fountain
                .replace("\"minecraft:emitter_rate_steady\": {\"spawn_rate\": 20, \"max_particles\": 3}",
                        "\"minecraft:emitter_rate_instant\": {\"num_particles\": 2000000000}"));
        Snowstorm.Emitter flooding = new Snowstorm.Emitter(flood, new java.util.Random(3), 3);
        check("snowstorm: two billion particles at once are " + Snowstorm.MOST_ALIVE + ", not a frozen game",
                flooding.tick() == Snowstorm.MOST_ALIVE);
        Snowstorm.Particle q = steady.spawn();
        check("snowstorm: lifetime from Molang, per particle", q.lifetime >= 1 && q.lifetime < 2);
        check("snowstorm: uv in pixels of the texture", near(q.u0, 0.25) && near(q.u1, 0.75) && near(q.v0, 0.25) && near(q.v1, 0.75));
        check("snowstorm: not square: the larger side, turned so the other looks as long",
                near(q.size, 0.3) && !q.wide && near(Math.cos(q.tilt) * 0.3, 0.1));
        q.tick();
        boolean alive = q.moved(new double[]{q.x[0], 0.4, q.x[2]}, new boolean[]{false, true, false});
        check("snowstorm: a bounce off a block", alive && near(q.v[1], -1));
        check("snowstorm: across the kill plane it dies", !q.moved(new double[]{q.x[0], 0.6, q.x[2]}, new boolean[3]) && q.dead);
        for (int i = 0; i < 80 && !steady.done; i++) {
            steady.tick();
        }
        check("snowstorm: a looping emitter at a point lasts what it was given", steady.done && steady.age > 3 - 1e-9 && steady.age < 3.1);
        check("snowstorm: not a particle file", throwsIae(() -> Snowstorm.read("x:y", "{\"animations\": {}}")));
        Snowstorm.Curve chain = Snowstorm.read("x:c", """
                {"particle_effect": {"description": {"basic_render_parameters": {"texture": "textures/particle/a"}},
                  "curves": {"v.c": {"type": "bezier_chain", "input": 0, "nodes": {"0": {"value": 0, "slope": 0}, "1": {"value": 1, "slope": 0}}},
                             "v.b": {"type": "bezier", "input": 0, "nodes": [0, 0, 1, 1]}},
                  "components": {"minecraft:emitter_rate_instant": {}, "minecraft:particle_appearance_billboard": {"size": [1, 1]}}}}""")
                .curves.getFirst();
        check("snowstorm: a bezier chain, flat at its keys", near(Snowstorm.curve(chain, 0), 0) && near(Snowstorm.curve(chain, 1), 1)
                && near(Snowstorm.curve(chain, 0.5), 0.5));
        events();
        billboards();
        Nebula n = Hawking.nebula("selftest:magic").lasting(5);
        check("nebula: settings kept, once per id", n.lasting == 5 && throwsIae(() -> Hawking.nebula("selftest:magic"))
                && throwsIae(() -> Hawking.nebula("selftest:spark")) && throwsIae(() -> Hawking.nebula("selftest:x").lasting(0)));
        check("nebula: not made before the registries", throwsIse(() -> n.get()));
    }

    private static boolean throwsIse(Runnable r) {
        try {
            r.run();
            return false;
        } catch (IllegalStateException expected) {
            return true;
        }
    }

    private static boolean throwsIae(Runnable r) {
        try {
            r.run();
            return false;
        } catch (IllegalArgumentException expected) {
            return true;
        }
    }

    private static void lensing() {
        String sep = Lensing.translate(CLASSIC_VSH, Lensing.Dialect.SEPARATE, Lensing.Stage.VERTEX);
        check("lensing: #moj_import becomes #include", sep.contains("#include <minecraft:projection.glsl>") && !sep.contains("moj_import"));
        check("lensing: the extension right after #version, raised to 330", sep.startsWith("#version 330\n" + Lensing.EXTENSION + "\n"));
        check("lensing: inputs and outputs numbered in order", sep.contains("layout(location = 0) in vec3 Position;")
                && sep.contains("layout(location = 1) in vec4 Color;") && sep.contains("layout(location = 0) out vec4 vertexColor;")
                && sep.contains("layout(location = 1) flat out int glow;"));
        check("lensing: function parameters left alone", sep.contains("void helper(in vec3 a, out vec3 b) {"));
        check("lensing: already separate, nothing changes", Lensing.translate(sep, Lensing.Dialect.SEPARATE, Lensing.Stage.VERTEX).equals(sep));
        String back = Lensing.translate(sep, Lensing.Dialect.CLASSIC, Lensing.Stage.VERTEX);
        check("lensing: and back to classic", back.contains("#moj_import <minecraft:projection.glsl>") && !back.contains("location")
                && !back.contains("#extension") && back.contains("\nin vec3 Position;") && back.contains("\nflat out int glow;"));
        check("lensing: classic stays classic", Lensing.translate(CLASSIC_VSH, Lensing.Dialect.CLASSIC, Lensing.Stage.VERTEX).equals(CLASSIC_VSH));
        String mixed = "#version 330\nlayout(location = 0) out vec4 fragColor;\nout vec4 extra;\nin vec2 texCoord;\n";
        String m2 = Lensing.translate(mixed, Lensing.Dialect.SEPARATE, Lensing.Stage.FRAGMENT);
        check("lensing: explicit locations kept, others take the free ones", m2.contains("layout(location = 0) out vec4 fragColor;")
                && m2.contains("layout(location = 1) out vec4 extra;") && m2.contains("layout(location = 0) in vec2 texCoord;"));
        String commented = "#version 330\n/*\nin vec3 Fake;\n*/\nin vec3 Real;\nlayout(std140) uniform Block {\n    vec4 Thing;\n};\n";
        String c2 = Lensing.translate(commented, Lensing.Dialect.SEPARATE, Lensing.Stage.VERTEX);
        check("lensing: comments and uniform blocks untouched", c2.contains("\nin vec3 Fake;\n") && c2.contains("layout(location = 0) in vec3 Real;")
                && c2.contains("layout(std140) uniform Block {"));
        check("lensing: includes keep their in/out, lose nothing else", Lensing.translate("#moj_import <a:b.glsl>\nout vec4 x;\n",
                Lensing.Dialect.SEPARATE, Lensing.Stage.INCLUDE).equals("#include <a:b.glsl>\nout vec4 x;\n"));
        check("lensing: windows line ends survive", Lensing.translate("#version 330\r\nin vec3 P;\r\n", Lensing.Dialect.SEPARATE,
                Lensing.Stage.VERTEX).equals("#version 330\r\n" + Lensing.EXTENSION + "\r\nlayout(location = 0) in vec3 P;\r\n"));
        check("lensing: telling dialects apart", Lensing.dialectOf(CLASSIC_VSH) == Lensing.Dialect.CLASSIC
                && Lensing.dialectOf(sep) == Lensing.Dialect.SEPARATE);
        check("lensing: stages by file name", Lensing.Stage.of("mymod:shaders/post/warp.fsh") == Lensing.Stage.FRAGMENT
                && Lensing.Stage.of("x.VSH") == Lensing.Stage.VERTEX && Lensing.Stage.of("x.glsl") == Lensing.Stage.INCLUDE
                && Lensing.Stage.of("x.json") == null);
        check("lensing: no game, no dialect", Lensing.dialect() == null);
        String plain = "#version 330\n" + Lensing.EXTENSION + "\nlayout(location = 0) in vec2 uv;\nlayout(location = 0) out vec4 fragColor;\n"
                + "/*\nout vec4 no;\n*/\nvoid main() {\n    fragColor = vec4(uv, 0.0, 1.0);\n}\n";
        String staged = LensingGlsl.staged(plain);
        check("stages: as it was without them", staged.contains("#else\nlayout(location = 0) out vec4 fragColor;\n#endif\n#line 5\n/*\nout vec4 no;\n*/\nvoid main() {"));
        check("stages: the mod's main and colour renamed in them", staged.contains("#ifdef OIT\n#define main lensing_main\n#define fragColor lensing_fragColor\nvec4 fragColor;\n#else")
                && staged.contains("#undef main\n#undef fragColor\n#include <minecraft:oit.glsl>") && !staged.contains("#define no"));
        check("stages: an ending of their own", staged.contains("    vec4 color = lensing_fragColor;") && staged.contains("executeAlphaOnlyPhase(gl_FragCoord.z, color.a);")
                && staged.contains("lensing_out = sampleColorForAccumulation(color);") && staged.endsWith("#endif\n"));
        check("stages: once is enough", LensingGlsl.staged(staged).equals(staged));
        String knows = plain.replace("layout(location = 0) in", "#include <minecraft:oit.glsl>\nlayout(location = 0) in");
        check("stages: a shader that minds them itself left alone", LensingGlsl.staged(knows).equals(knows));
        check("stages: one that writes no colour too", LensingGlsl.staged("#version 330\nvoid main() {\n}\n").equals("#version 330\nvoid main() {\n}\n"));
        String two = "#version 330\nlayout(location = 1) out vec4 bloom;\nlayout(location = 0) out vec3 rgb;\nvoid main() {\n}\n";
        check("stages: the colour is location 0's, a vec3 is solid", LensingGlsl.staged(two).contains("vec4 color = vec4(lensing_rgb, 1.0);")
                && LensingGlsl.staged(two).contains("#undef bloom"));
        check("stages: windows line ends survive", LensingGlsl.staged(plain.replace("\n", "\r\n")).replace("\r\n", "").indexOf('\n') < 0);
        List<Lensing.Field> fields = List.of(new Lensing.Field("A", "float", new float[] {1.5f}),
                new Lensing.Field("B", "vec3", new float[] {1, 2, 3}), new Lensing.Field("C", "vec2", new float[] {4, 5}),
                new Lensing.Field("D", "int", new float[] {7}));
        java.nio.ByteBuffer b = Lensing.std140(fields, n -> n.equals("C") ? new float[] {9, 10} : null);
        check("lensing: std140 offsets and padding", b.capacity() == 48 && b.getFloat(0) == 1.5f && b.getFloat(16) == 1
                && b.getFloat(24) == 3 && b.getFloat(32) == 9 && b.getFloat(36) == 10 && b.getInt(40) == 7);
        check("lensing: std140 vec4 and matrices align to 16", Lensing.std140(List.of(new Lensing.Field("x", "float", new float[] {1}),
                new Lensing.Field("m", "matrix4x4", new float[16])), n -> null).capacity() == 80
                && Lensing.std140(List.of(new Lensing.Field("v", "vec4", new float[] {1, 2, 3, 4})), n -> null).getFloat(12) == 4);
        boolean badType = false;
        try {
            Lensing.std140(List.of(new Lensing.Field("q", "quaternion", new float[0])), n -> null);
        } catch (IllegalArgumentException e) {
            badType = true;
        }
        check("lensing: unknown uniform types refused", badType);
        Lensing.uniform("selftest:warp", "Strength", () -> 0.5);
        Lensing.uniform("selftest:warp", "Center", 1f, 2f);
        check("lensing: uniforms kept by effect and name", Lensing.UNIFORMS.get("selftest:warp").get("Strength").get()[0] == 0.5f
                && Lensing.UNIFORMS.get("selftest:warp").get("Center").get()[1] == 2f && Lensing.screenEffectScale() == 1);
        Lensing.clearUniforms("selftest:warp");
        check("lensing: and forgotten", !Lensing.UNIFORMS.containsKey("selftest:warp"));
    }

    /** Every vanilla shader of a classic version and of a separate one, through the translator. */
    private static void corpus(java.nio.file.Path classicJar, java.nio.file.Path separateJar) {
        int[] n = {0, 0};
        boolean[] ok = {true, true, true, true};
        java.util.List<String> bad = new java.util.ArrayList<>();
        for (int k = 0; k < 2; k++) {
            boolean classic = k == 0;
            try (java.util.zip.ZipFile z = new java.util.zip.ZipFile((classic ? classicJar : separateJar).toFile())) {
                for (var e : java.util.Collections.list(z.entries())) {
                    Lensing.Stage stage = Lensing.Stage.of(e.getName());
                    if (!e.getName().startsWith("assets/minecraft/shaders/") || stage == null) {
                        continue;
                    }
                    String src = new String(z.getInputStream(e).readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                    n[k]++;
                    Lensing.Dialect own = classic ? Lensing.Dialect.CLASSIC : Lensing.Dialect.SEPARATE;
                    Lensing.Dialect other = classic ? Lensing.Dialect.SEPARATE : Lensing.Dialect.CLASSIC;
                    if (!Lensing.translate(src, own, stage).equals(src)) {
                        ok[k] = false;
                        bad.add("changed in its own dialect: " + e.getName());
                    }
                    String there = Lensing.translate(src, other, stage);
                    String back = Lensing.translate(there, own, stage);
                    if (classic && !back.equals(src)) {
                        ok[2] = false;
                        bad.add("classic round trip differs: " + e.getName());
                    }
                    if (stage != Lensing.Stage.INCLUDE) {
                        for (String line : there.split("\n")) {
                            String t = line.strip();
                            boolean decl = (t.startsWith("in ") || t.startsWith("out ") || t.startsWith("flat ")) && t.endsWith(";");
                            boolean located = t.startsWith("layout(location");
                            if (other == Lensing.Dialect.SEPARATE && decl && !located) {
                                ok[3] = false;
                                bad.add("unnumbered: " + e.getName() + ": " + t);
                            }
                            if (other == Lensing.Dialect.CLASSIC && (located || t.startsWith("#include") || t.startsWith("#extension GL_ARB_sep"))) {
                                ok[3] = false;
                                bad.add("still separate: " + e.getName() + ": " + t);
                            }
                        }
                    }
                }
            } catch (java.io.IOException e) {
                check("lensing corpus: readable jars (" + e + ")", false);
                return;
            }
        }
        bad.stream().limit(10).forEach(b -> System.out.println("  " + b));
        check("lensing corpus: " + n[0] + " classic shaders unchanged in their own dialect", ok[0] && n[0] > 50);
        check("lensing corpus: " + n[1] + " separate shaders unchanged in their own dialect", ok[1] && n[1] > 50);
        check("lensing corpus: classic -> separate -> classic gives back every file exactly", ok[2]);
        check("lensing corpus: every in/out numbered for separate, every trace gone for classic", ok[3]);
    }
}
