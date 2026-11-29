package io.github.hronosin.miracle.horizon;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Billboards that aren't square, drawn with the game's square quads. Facing the camera, one
 * square of the long side, turned about it until the short side looks as long as it should
 * (exact, seen from where it faces: the camera). Fixed in the world (along a direction, in the
 * emitter's planes), that would be right from one side only, so it's a row of squares along the
 * long side instead, each with its slice of the picture: exact when one side is a whole number of
 * times the other, else as close as a whole number of squares gets.
 */
final class NebulaQuads {

    /** A row this long at most: a needle of 100:1 is 32 squares a little too thick. */
    static final int MOST = 32;

    private NebulaQuads() {
    }

    /** Whether this facing mode turns the quad to the camera (so the tilt is exact). */
    static boolean facesCamera(Snowstorm.Facing f) {
        return f == Snowstorm.Facing.XYZ || f == Snowstorm.Facing.Y || f == Snowstorm.Facing.LOOKAT_DIRECTION;
    }

    /** How many squares in its row: 1 when it faces the camera or is (nearly) square. */
    static int count(Snowstorm.Particle p) {
        if (facesCamera(p.fx.facing) || p.size <= 0) {
            return 1;
        }
        double shortSide = p.size * Math.cos(p.tilt);
        if (shortSide <= 1e-9) {
            return MOST;
        }
        return (int) Math.max(1, Math.min(MOST, Math.round(p.size / shortSide)));
    }

    /**
     * Square {@code i} of {@code n} in the row, turned by {@code q}: where its middle is from the
     * particle's ({@code out[0..2]}), its half side ({@code out[3]}), and its slice of the picture
     * from {@code u0, u1, v0, v1} ({@code out[4..7]}).
     */
    static float[] tile(Snowstorm.Particle p, Quaternionf q, int i, int n, float u0, float u1, float v0, float v1) {
        float half = (float) (p.size / n);
        float middle = (float) (-p.size + half * (2 * i + 1));
        Vector3f at = q.transform(p.wide ? new Vector3f(middle, 0, 0) : new Vector3f(0, middle, 0));
        float a = (float) i / n;
        float b = (float) (i + 1) / n;
        if (p.wide) {
            // along U: the -X end is u0
            return new float[]{at.x, at.y, at.z, half, u0 + (u1 - u0) * a, u0 + (u1 - u0) * b, v0, v1};
        }
        // along V: the +Y end is v0
        return new float[]{at.x, at.y, at.z, half, u0, u1, v0 + (v1 - v0) * (1 - b), v0 + (v1 - v0) * (1 - a)};
    }
}
