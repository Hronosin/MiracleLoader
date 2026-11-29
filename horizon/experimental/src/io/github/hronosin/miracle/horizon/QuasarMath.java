package io.github.hronosin.miracle.horizon;

/** Quasar's arithmetic, with no game in it (the self-test runs it without one). */
final class QuasarMath {

    /** A light glowing somewhere, as it's drawn this tick: where, its level now, its falloff per block. */
    record Glow(double x, double y, double z, double level, double falloff) {
    }

    private QuasarMath() {
    }

    /** The block light at this block from {@code glows}: the brightest, as near as a whole level gets; 0 if none. */
    static int glow(Glow[] glows, int x, int y, int z) {
        if (glows.length == 0) {
            return 0;
        }
        double best = 0;
        double cx = x + 0.5;
        double cy = y + 0.5;
        double cz = z + 0.5;
        for (Glow l : glows) {
            double dx = cx - l.x();
            double dy = cy - l.y();
            double dz = cz - l.z();
            double reach = l.level() / l.falloff();
            double d2 = dx * dx + dy * dy + dz * dz;
            if (d2 >= reach * reach) {
                continue;
            }
            double v = l.level() - Math.sqrt(d2) * l.falloff();
            if (v > best) {
                best = v;
            }
        }
        return (int) Math.max(0, Math.min(15, Math.round(best)));
    }

    /**
     * Packed light coordinates (block light in bits 4 to 7, as every version packs it) with
     * {@code glow} as the block light where it's brighter; the finer bits below go with it.
     */
    static int coords(int packed, int glow) {
        if (glow == 0 || glow <= ((packed >> 4) & 15)) {
            return packed;
        }
        return (packed & ~0xFF) | (glow << 4);
    }
}
