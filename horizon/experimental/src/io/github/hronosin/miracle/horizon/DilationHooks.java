package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.rgct.Redirect;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.TickingBlockEntity;

/** What Dilation's hooks do, apart from the hooks so that wiring them loads no game class. */
final class DilationHooks {

    /** True while an entity ticks again within its own tick: the hook lets that one through. */
    static boolean again;
    /** The server level ticking its block entities now, or null (a client's level, or none). */
    private static ServerLevel ticking;

    private DilationHooks() {
    }

    /** An entity's tick is due: true to skip it, else it runs once more than the extra ones run here. */
    static boolean entity(Object level, Object entity) {
        Entity e = (Entity) entity;
        if (e instanceof Player) {
            return false;
        }
        double f = Dilation.factorOf(e);
        if (f == 1) {
            return false;
        }
        int n = Dilation.steps(e, f);
        if (n == 0) {
            return true;
        }
        again = true;
        try {
            for (int i = 1; i < n && !e.isRemoved(); i++) {
                ((ServerLevel) level).tickNonPassenger(e);
            }
        } finally {
            again = false;
        }
        return e.isRemoved();
    }

    static void blockEntitiesOf(Object level) {
        ticking = level instanceof ServerLevel s ? s : null;
    }

    static void blockEntity(Object ticker, Redirect.Do1<Object> original) {
        ServerLevel level = ticking;
        if (!Dilation.any || level == null) {
            original.call(ticker);
            return;
        }
        BlockPos pos = ((TickingBlockEntity) ticker).getPos();
        double f = Dilation.factorAt(level, pos);
        if (f == 1) {
            original.call(ticker);
            return;
        }
        for (int i = Dilation.steps(ticker, f); i > 0; i--) {
            original.call(ticker);
        }
    }

    static void randomTick(Object state, Object level, Object pos, Object random, Redirect.Do4<Object, Object, Object, Object> original) {
        if (!Dilation.any) {
            original.call(state, level, pos, random);
            return;
        }
        double f = Dilation.factorAt((ServerLevel) level, (BlockPos) pos);
        if (f == 1) {
            original.call(state, level, pos, random);
            return;
        }
        for (int i = Dilation.stepsByChance(f); i > 0; i--) {
            original.call(state, level, pos, random);
        }
    }
}
