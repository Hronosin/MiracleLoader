package io.github.hronosin.miracle.horizon;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/** Singularity's client half, apart: a dedicated server has no ClientLevel to name. */
final class SingularityClient {

    private SingularityClient() {
    }

    /** Every entity a client's level has; none for a level that is neither the server's nor the client's. */
    static List<Entity> everyone(Level level) {
        List<Entity> all = new ArrayList<>();
        if (level instanceof ClientLevel client) {
            client.entitiesForRendering().forEach(all::add);
        }
        return all;
    }
}
