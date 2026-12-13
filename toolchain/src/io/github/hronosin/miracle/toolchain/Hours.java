package io.github.hronosin.miracle.toolchain;

import net.minecraft.server.MinecraftServer;

/**
 * The canonical hours: what time of day it is in the overworld, for the omens of the day. Since
 * 26.1 the day is the overworld's clock; 1.21.11 has a fallback reading its day time.
 */
final class Hours {

    static final long DAY = 24000;

    private Hours() {
    }

    /** Ticks of the overworld's day since the world began (not wrapped at a day). */
    static long now(MinecraftServer server) {
        return server.overworld().getOverworldClockTime();
    }

    /** True if time went forward from {@code before} to {@code now} and passed {@code mark} (0 to 23999) on the way. */
    static boolean passed(long before, long now, long mark) {
        if (before == Long.MIN_VALUE || now <= before) {
            return false;
        }
        return Math.floorDiv(now - mark, DAY) > Math.floorDiv(before - mark, DAY);
    }
}
