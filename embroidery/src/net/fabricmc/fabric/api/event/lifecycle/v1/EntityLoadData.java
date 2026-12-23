package net.fabricmc.fabric.api.event.lifecycle.v1;

import io.github.hronosin.miracle.embroidery.Selvage;
import net.minecraft.world.entity.EntitySpawnReason;

/** Miracle Embroidery's stand-in for Fabric API's: what every entity says of how it came to be. */
public interface EntityLoadData {

    /** Why the entity was made ({@code EntityType.create}); null when made otherwise (as a player is). */
    default EntitySpawnReason spawnReason() {
        return Selvage.spawnReason(this);
    }

    /** Whether the entity came into its level with a chunk read from disk, rather than spawned. */
    default boolean isLoadedFromDisk() {
        return Selvage.isLoadedFromDisk(this);
    }
}
