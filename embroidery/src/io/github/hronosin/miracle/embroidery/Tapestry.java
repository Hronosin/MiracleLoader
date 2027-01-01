package io.github.hronosin.miracle.embroidery;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelTranslucentRenderContext;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.state.level.LevelRenderState;

/**
 * The level as it's drawn, a frame at a time, told to Fabric API's level events
 * ({@code client/rendering/v1/level}): what Fabric's LevelRenderContextImpl and
 * LevelExtractionContextImpl hold, filled in by the hooks ({@link Stitches}) where Fabric's
 * LevelRendererMixin and LevelExtractorMixin fill theirs, and each event fired where theirs fire.
 * One of each: the game has one level renderer and one extractor, used on its render thread.
 */
final class Tapestry implements LevelSubmitContext, LevelTranslucentRenderContext {

    static final Tapestry FRAME = new Tapestry();
    static final Extraction EXTRACTION = new Extraction();

    private GameRenderer gameRenderer;
    private LevelRenderer levelRenderer;
    private LevelRenderState levelState;
    private SubmitNodeCollector collector;
    private ChunkSectionsToRender sections;
    private PoseStack poseStack;
    private RenderPass renderPass;
    private OitStage oitStage;
    private boolean alwaysOnTop;      // a mod's submits drawn always on top (Fabric's fabric$hasAlwaysOnTopSubmits)

    private Tapestry() {
    }

    @Override
    public GameRenderer gameRenderer() {
        return gameRenderer;
    }

    @Override
    public LevelRenderer levelRenderer() {
        return levelRenderer;
    }

    @Override
    public LevelRenderState levelState() {
        return levelState;
    }

    @Override
    public SubmitNodeCollector submitNodeCollector() {
        return collector;
    }

    @Override
    public PoseStack poseStack() {
        return poseStack;
    }

    @Override
    public ChunkSectionsToRender sectionsToRender() {
        return sections;
    }

    @Override
    public RenderPass renderPass() {
        return renderPass;
    }

    @Override
    public OitStage oitStage() {
        return oitStage;
    }

    // --- the level renderer's frame ---

    /**
     * A frame begins (Fabric's prepare, at the head of {@code LevelRenderer.render}; here at the head
     * of {@code submitFeatures}, its first step, which is handed the renderer's own state and
     * submit storage): what's kept of the last frame is forgotten.
     */
    static void prepare(Object levelRenderer, Object levelState, Object collector) {
        Minecraft minecraft = Minecraft.getInstance();
        prepare(minecraft == null ? null : minecraft.gameRenderer, (LevelRenderer) levelRenderer,
                (LevelRenderState) levelState, (SubmitNodeCollector) collector);
    }

    static void prepare(GameRenderer gameRenderer, LevelRenderer levelRenderer, LevelRenderState levelState, SubmitNodeCollector collector) {
        Tapestry t = FRAME;
        t.gameRenderer = gameRenderer;
        t.levelRenderer = levelRenderer;
        t.levelState = levelState;
        t.collector = collector;
        t.sections = null;
        t.poseStack = null;
        t.renderPass = null;
        t.oitStage = null;
    }

    /** The pose stack {@code submitFeatures} makes for the frame's submits. */
    static Object poseStack(Object made) {
        FRAME.poseStack = (PoseStack) made;
        return made;
    }

    /** Before the block outline is submitted: whether it is (every listener asked, any no and it isn't). */
    static boolean outline() {
        Tapestry t = FRAME;
        return LevelRenderEvents.BEFORE_BLOCK_OUTLINE.invoker().beforeBlockOutline(t, t.levelState.blockOutlineRenderState);
    }

    /** Before the frame's gizmos are submitted. */
    static void gizmos() {
        LevelRenderEvents.BEFORE_GIZMOS.invoker().beforeGizmos(FRAME);
    }

    /**
     * The game's features submitted: mods submit theirs. Then, as Fabric does, whether any of it
     * (in any order's collection) is drawn always on top, so the game makes that pass.
     */
    static void collected() {
        Tapestry t = FRAME;
        LevelRenderEvents.COLLECT_SUBMITS.invoker().collectSubmits(t);
        t.alwaysOnTop = false;
        if (t.collector instanceof SubmitNodeStorage storage) {
            for (SubmitNodeCollection c : storage.getSubmitsPerOrder().values()) {
                if (!c.alwaysOnTopGizmos.isEmpty()) {
                    t.alwaysOnTop = true;
                    break;
                }
            }
        }
    }

    /** {@code LevelRenderer.frameHasAlwaysOnTopGizmos}: the game's answer, or a mod's always-on-top submits. */
    static boolean alwaysOnTop(boolean game) {
        return game || FRAME.alwaysOnTop;
    }

    /** The chunk sections drawn this frame, as the game prepared them. */
    static void sections(Object sections) {
        FRAME.sections = (ChunkSectionsToRender) sections;
    }

    /** Before the main render pass is made. */
    static void beforePass() {
        LevelRenderEvents.BEFORE_RENDER_PASS.invoker().beforeRenderPass(FRAME);
    }

    /** Around the opaque terrain, in the main pass: it starts there. */
    static void opaqueTerrain(Object pass, Runnable terrain) {
        Tapestry t = FRAME;
        t.renderPass = (RenderPass) pass;
        LevelRenderEvents.START_MAIN.invoker().startMain(t);
        terrain.run();
        LevelRenderEvents.AFTER_OPAQUE_TERRAIN.invoker().afterOpaqueTerrain(t);
    }

    /** After the solid features. */
    static void solidFeatures() {
        LevelRenderEvents.AFTER_SOLID_FEATURES.invoker().afterSolidFeatures(FRAME);
    }

    /** After the translucent features of the main pass (improved transparency off). */
    static void translucentFeatures() {
        Tapestry t = FRAME;
        t.oitStage = null;
        LevelRenderEvents.AFTER_TRANSLUCENT_FEATURES.invoker().afterTranslucentFeatures(t);
    }

    /** Around the translucent terrain in the main pass (improved transparency off): no stage. */
    static void translucentTerrain(Runnable terrain) {
        Tapestry t = FRAME;
        t.oitStage = null;
        translucent(t, terrain);
    }

    /** Around a stage's translucent terrain (improved transparency on), in {@code pass} (null where the game's code has none to tell). */
    static void stageTerrain(Object pass, Object stage, Runnable terrain) {
        Tapestry t = FRAME;
        t.renderPass = (RenderPass) pass;
        t.oitStage = (OitStage) stage;
        translucent(t, terrain);
    }

    private static void translucent(Tapestry t, Runnable terrain) {
        LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.invoker().beforeTranslucentTerrain(t);
        terrain.run();
        LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.invoker().afterTranslucentTerrain(t);
    }

    /** Around a stage's translucent features, in its own pass (improved transparency on). */
    static void stageFeatures(Object stage, Object pass, Runnable features) {
        Tapestry t = FRAME;
        t.renderPass = (RenderPass) pass;
        t.oitStage = (OitStage) stage;
        features.run();
        LevelRenderEvents.AFTER_TRANSLUCENT_FEATURES.invoker().afterTranslucentFeatures(t);
    }

    /** Around the close of the main render pass: it ends before, the pass is over after. */
    static void endMain(Runnable close) {
        Tapestry t = FRAME;
        LevelRenderEvents.END_MAIN.invoker().endMain(t);
        close.run();
        LevelRenderEvents.AFTER_RENDER_PASS.invoker().afterRenderPass(t);
    }

    /**
     * The wraps of the terrain's drawing, whose calls take up to ten values (so as arrays): a class,
     * not a lambda, as RGCT's Shapes relinks lambdas of the fixed shapes only. {@code pass} and
     * {@code stage} are where among the values the pass and the stage are (-1: none to tell).
     */
    static final class Terrain implements io.github.hronosin.miracle.rgct.Redirect.WrapDoMany {
        static final int OPAQUE = 0;
        static final int TRANSLUCENT = 1;
        static final int STAGE = 2;

        private final int kind;
        private final int pass;
        private final int stage;

        Terrain(int kind, int pass, int stage) {
            this.kind = kind;
            this.pass = pass;
            this.stage = stage;
        }

        @Override
        public void call(Object[] values, io.github.hronosin.miracle.rgct.Redirect.DoMany original) {
            Runnable terrain = () -> original.call(values);
            switch (kind) {
                case OPAQUE -> opaqueTerrain(values[pass], terrain);
                case TRANSLUCENT -> translucentTerrain(terrain);
                default -> stageTerrain(pass < 0 ? null : values[pass], values[stage], terrain);
            }
        }
    }

    // --- the extraction ---

    /** What the extraction events are told: Fabric's LevelExtractionContextImpl. */
    static final class Extraction implements LevelExtractionContext {

        private GameRenderer gameRenderer;
        private LevelRenderer levelRenderer;
        private LevelRenderState levelState;
        private ClientLevel level;
        private DeltaTracker deltaTracker;
        private Camera camera;

        private Extraction() {
        }

        @Override
        public GameRenderer gameRenderer() {
            return gameRenderer;
        }

        @Override
        public LevelRenderer levelRenderer() {
            return levelRenderer;
        }

        @Override
        public LevelRenderState levelState() {
            return levelState;
        }

        @Override
        public ClientLevel level() {
            return level;
        }

        @Override
        public Camera camera() {
            return camera;
        }

        @Override
        public DeltaTracker deltaTracker() {
            return deltaTracker;
        }

        void prepare(GameRenderer gameRenderer, LevelRenderer levelRenderer, LevelRenderState levelState, ClientLevel level,
                     DeltaTracker deltaTracker, Camera camera) {
            this.gameRenderer = gameRenderer;
            this.levelRenderer = levelRenderer;
            this.levelState = levelState;
            this.level = level;
            this.deltaTracker = deltaTracker;
            this.camera = camera;
        }
    }

    /**
     * The extraction begins ({@code LevelExtractor.extract}'s head; Fabric's at the head of
     * {@code GameRenderer.extract}, which calls it with nothing of this between): the extractor's
     * level and render state (opened by sesame, as Fabric's mixin reads them), the game's
     * renderers and main camera.
     */
    static void extracting(Object extractor, Object deltaTracker) {
        LevelExtractor x = (LevelExtractor) extractor;
        Minecraft minecraft = Minecraft.getInstance();
        EXTRACTION.prepare(minecraft.gameRenderer, minecraft.levelRenderer, x.levelRenderState, x.level,
                (DeltaTracker) deltaTracker, minecraft.gameRenderer.mainCamera());
    }

    /** The block outline extracted (or not), with what the player aims at. */
    static void outlineExtracted() {
        Minecraft minecraft = Minecraft.getInstance();
        LevelExtractionEvents.AFTER_BLOCK_OUTLINE_EXTRACTION.invoker().afterBlockOutlineExtraction(EXTRACTION,
                minecraft == null ? null : minecraft.hitResult);
    }

    /** The level's render state whole. */
    static void extracted() {
        LevelExtractionEvents.END_EXTRACTION.invoker().endExtraction(EXTRACTION);
    }
}
