package io.github.hronosin.miracle.horizon;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * Where a nebula's particle can't hit anything, worked out once a tick for every particle there:
 * the game's own collision (blocks one by one, shapes, the world border) costs most of what
 * thousands of colliding particles cost. A small box moving a short way through blocks of air,
 * none of whose neighbours sticks out into them (fences, walls do), meets nothing; the game's way
 * would say the same, only slower. Anything else goes the game's way.
 */
final class NebulaAir {

    /** Per block, this tick: 1 clear, 2 not; 0 not looked at yet. */
    private static final Long2ByteOpenHashMap CLEAR = new Long2ByteOpenHashMap();
    private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();
    private static Level forLevel;
    private static long forTime = Long.MIN_VALUE;

    private NebulaAir() {
    }

    /** Whether {@code box}, moved by (dx, dy, dz), surely meets nothing. False: ask the game. */
    static boolean clear(Level level, AABB box, double dx, double dy, double dz) {
        double minX = Math.min(box.minX, box.minX + dx);
        double minY = Math.min(box.minY, box.minY + dy);
        double minZ = Math.min(box.minZ, box.minZ + dz);
        double maxX = Math.max(box.maxX, box.maxX + dx);
        double maxY = Math.max(box.maxY, box.maxY + dy);
        double maxZ = Math.max(box.maxZ, box.maxZ + dz);
        int x0 = Mth.floor(minX - 1e-7);
        int y0 = Mth.floor(minY - 1e-7);
        int z0 = Mth.floor(minZ - 1e-7);
        int x1 = Mth.floor(maxX + 1e-7);
        int y1 = Mth.floor(maxY + 1e-7);
        int z1 = Mth.floor(maxZ + 1e-7);
        if ((long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > 8) {
            return false;                    // a long step: the game's way
        }
        if (!level.getWorldBorder().isWithinBounds(new AABB(minX - 1, minY, minZ - 1, maxX + 1, maxY, maxZ + 1))) {
            return false;                    // near the border, which collides too
        }
        long time = level.getGameTime();
        if (level != forLevel || time != forTime) {
            CLEAR.clear();
            if (forLevel != level) {
                CLEAR.trim(1024);            // another world: neither its blocks nor its size are this one's
            }
            forLevel = level;
            forTime = time;
        }
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    if (!cell(level, x, y, z)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** A block of air, with no neighbour whose shape reaches into it. */
    private static boolean cell(Level level, int x, int y, int z) {
        long key = BlockPos.asLong(x, y, z);
        byte known = CLEAR.get(key);
        if (known != 0) {
            return known == 1;
        }
        boolean ok = level.getBlockState(POS.set(x, y, z)).isAir();
        for (int i = -1; i <= 1 && ok; i++) {
            for (int j = -1; j <= 1 && ok; j++) {
                for (int k = -1; k <= 1 && ok; k++) {
                    if ((i | j | k) != 0 && level.getBlockState(POS.set(x + i, y + j, z + k)).hasLargeCollisionShape()) {
                        ok = false;
                    }
                }
            }
        }
        CLEAR.put(key, ok ? (byte) 1 : (byte) 2);
        return ok;
    }
}
