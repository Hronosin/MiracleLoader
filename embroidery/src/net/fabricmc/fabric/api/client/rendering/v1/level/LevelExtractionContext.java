package net.fabricmc.fabric.api.client.rendering.v1.level;

import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;

/** Miracle Embroidery's stand-in for Fabric API's: what the extraction events are told, as the level's render state is made. */
public interface LevelExtractionContext extends AbstractLevelRenderContext {

    ClientLevel level();

    Camera camera();

    DeltaTracker deltaTracker();
}
