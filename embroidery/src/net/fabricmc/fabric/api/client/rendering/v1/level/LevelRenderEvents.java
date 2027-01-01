package net.fabricmc.fabric.api.client.rendering.v1.level;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;

/**
 * Miracle Embroidery's stand-in for Fabric API's: moments of the game's drawing of the level
 * ({@code LevelRenderer}), each where Fabric API's mixins have it. First the features are submitted
 * ({@code submitFeatures}: the block outline, the gizmos, then all of it collected); then, in the
 * main pass, the opaque terrain, the solid features, the translucent ones and terrain; then the
 * pass ends. With improved transparency the translucent stages come after the main pass, each in
 * a pass of its own.
 */
public final class LevelRenderEvents {

    /** Before the block outline is submitted; any false and it isn't (every listener is asked). */
    public static final Event<BeforeBlockOutline> BEFORE_BLOCK_OUTLINE = EventFactory.create(BeforeBlockOutline.class, EventFactory.Behavior.ALL_TRUE);

    /** Before the gizmos collected this frame are submitted. */
    public static final Event<BeforeGizmos> BEFORE_GIZMOS = EventFactory.create(BeforeGizmos.class);

    /** After the game has submitted its features: mods submit theirs. */
    public static final Event<CollectSubmits> COLLECT_SUBMITS = EventFactory.create(CollectSubmits.class);

    /** Before the main render pass is made. */
    public static final Event<BeforeRenderPass> BEFORE_RENDER_PASS = EventFactory.create(BeforeRenderPass.class);

    /** The main render pass made, before the opaque terrain. */
    public static final Event<StartMain> START_MAIN = EventFactory.create(StartMain.class);

    /** After the opaque terrain. */
    public static final Event<AfterOpaqueTerrain> AFTER_OPAQUE_TERRAIN = EventFactory.create(AfterOpaqueTerrain.class);

    /** After the solid features. */
    public static final Event<AfterSolidFeatures> AFTER_SOLID_FEATURES = EventFactory.create(AfterSolidFeatures.class);

    /** After the translucent features (each stage's, with improved transparency). */
    public static final Event<AfterTranslucentFeatures> AFTER_TRANSLUCENT_FEATURES = EventFactory.create(AfterTranslucentFeatures.class);

    /** Before the translucent terrain (each stage's, with improved transparency). */
    public static final Event<BeforeTranslucentTerrain> BEFORE_TRANSLUCENT_TERRAIN = EventFactory.create(BeforeTranslucentTerrain.class);

    /** After the translucent terrain (each stage's, with improved transparency). */
    public static final Event<AfterTranslucentTerrain> AFTER_TRANSLUCENT_TERRAIN = EventFactory.create(AfterTranslucentTerrain.class);

    /** Before the main render pass is closed. */
    public static final Event<EndMain> END_MAIN = EventFactory.create(EndMain.class);

    /** After the main render pass is closed. */
    public static final Event<AfterRenderPass> AFTER_RENDER_PASS = EventFactory.create(AfterRenderPass.class);

    /** {@link LevelExtractionEvents#AFTER_BLOCK_OUTLINE_EXTRACTION}, the same event. */
    public static final Event<LevelExtractionEvents.AfterBlockOutlineExtraction> AFTER_BLOCK_OUTLINE_EXTRACTION = LevelExtractionEvents.AFTER_BLOCK_OUTLINE_EXTRACTION;

    /** {@link LevelExtractionEvents#END_EXTRACTION}, the same event. */
    public static final Event<LevelExtractionEvents.EndExtraction> END_EXTRACTION = LevelExtractionEvents.END_EXTRACTION;

    private LevelRenderEvents() {
    }

    @FunctionalInterface
    public interface BeforeBlockOutline {

        /** Whether the game submits the outline. */
        boolean beforeBlockOutline(LevelSubmitContext context, BlockOutlineRenderState outlineRenderState);
    }

    @FunctionalInterface
    public interface BeforeGizmos {

        void beforeGizmos(LevelSubmitContext context);
    }

    @FunctionalInterface
    public interface CollectSubmits {

        void collectSubmits(LevelSubmitContext context);
    }

    @FunctionalInterface
    public interface BeforeRenderPass {

        void beforeRenderPass(LevelTerrainRenderContext context);
    }

    @FunctionalInterface
    public interface StartMain {

        void startMain(LevelRenderPassRenderContext context);
    }

    @FunctionalInterface
    public interface AfterOpaqueTerrain {

        void afterOpaqueTerrain(LevelRenderPassRenderContext context);
    }

    @FunctionalInterface
    public interface AfterSolidFeatures {

        void afterSolidFeatures(LevelRenderPassRenderContext context);
    }

    @FunctionalInterface
    public interface AfterTranslucentFeatures {

        void afterTranslucentFeatures(LevelTranslucentRenderContext context);
    }

    @FunctionalInterface
    public interface BeforeTranslucentTerrain {

        void beforeTranslucentTerrain(LevelTranslucentRenderContext context);
    }

    @FunctionalInterface
    public interface AfterTranslucentTerrain {

        void afterTranslucentTerrain(LevelTranslucentRenderContext context);
    }

    @FunctionalInterface
    public interface EndMain {

        void endMain(LevelRenderPassRenderContext context);
    }

    @FunctionalInterface
    public interface AfterRenderPass {

        void afterRenderPass(LevelTerrainRenderContext context);
    }
}
