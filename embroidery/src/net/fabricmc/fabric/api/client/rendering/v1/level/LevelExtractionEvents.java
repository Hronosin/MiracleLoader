package net.fabricmc.fabric.api.client.rendering.v1.level;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.world.phys.HitResult;

/**
 * Miracle Embroidery's stand-in for Fabric API's: moments of the game's extraction of the level's
 * render state ({@code LevelExtractor.extract}), each frame the level is drawn.
 */
public class LevelExtractionEvents {

    /** When the block outline has been extracted (or not: no block aimed at), with what the player aims at. */
    public static final Event<AfterBlockOutlineExtraction> AFTER_BLOCK_OUTLINE_EXTRACTION = EventFactory.create(AfterBlockOutlineExtraction.class);

    /** When the level's render state is whole. */
    public static final Event<EndExtraction> END_EXTRACTION = EventFactory.create(EndExtraction.class);

    public LevelExtractionEvents() {
    }

    @FunctionalInterface
    public interface AfterBlockOutlineExtraction {

        void afterBlockOutlineExtraction(LevelExtractionContext context, HitResult hitResult);
    }

    @FunctionalInterface
    public interface EndExtraction {

        void endExtraction(LevelExtractionContext context);
    }
}
