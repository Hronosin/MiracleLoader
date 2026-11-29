package io.github.hronosin.miracle.horizon;

import net.minecraft.core.BlockPos;

/**
 * What Quasar's hooks work out, out of the wiring class so it names no game class at
 * transform(). Each answers the value to return instead, or -1 to leave the game's.
 */
final class QuasarHooks {

    private QuasarHooks() {
    }

    /** Packed light coordinates, brighter where a light is. */
    static int coords(Object packed, Object pos) {
        if (!QuasarClient.any()) {
            return -1;
        }
        BlockPos p = (BlockPos) pos;
        int was = (Integer) packed;
        int now = QuasarClient.coords(was, p.getX(), p.getY(), p.getZ());
        return now == was ? -1 : now;
    }

    /** A block light level 0 to 15, brighter where a light is. */
    static int level(Object level, Object pos) {
        if (!QuasarClient.any()) {
            return -1;
        }
        BlockPos p = (BlockPos) pos;
        int g = QuasarClient.glow(p.getX(), p.getY(), p.getZ());
        return g > (Integer) level ? g : -1;
    }
}
