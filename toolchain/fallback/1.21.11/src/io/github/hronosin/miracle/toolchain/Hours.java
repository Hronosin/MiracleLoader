package io.github.hronosin.miracle.toolchain;

import net.minecraft.server.MinecraftServer;

/** 1.21.11: the day is the overworld's day time, before clocks. */
final class Hours {

    static final long DAY = 24000;

    private Hours() {
    }

    static long now(MinecraftServer server) {
        return server.overworld().getDayTime();
    }

    static boolean passed(long before, long now, long mark) {
        if (before == Long.MIN_VALUE || now <= before) {
            return false;
        }
        return Math.floorDiv(now - mark, DAY) > Math.floorDiv(before - mark, DAY);
    }
}
