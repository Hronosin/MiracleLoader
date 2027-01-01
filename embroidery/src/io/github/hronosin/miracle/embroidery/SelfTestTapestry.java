package io.github.hronosin.miracle.embroidery;

import com.google.common.collect.ImmutableMap;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.ClientTooltipComponentCallback;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.AbstractLevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderPassRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelTranslucentRenderContext;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Fabric API's client/rendering/v1 as Architectury uses it: the level's extraction and rendering
 * events, model layers, living entities' render layers, tooltip components. The shapes against
 * Fabric API 0.170.0's list; what happens, driven as the hooks drive it; and where the hooks land
 * in the game's own code, RGCT weaving the game's classes with the hooks as baked for this game.
 */
final class SelfTestTapestry {

    private static BiConsumer<String, Boolean> check;

    private SelfTestTapestry() {
    }

    private static void check(String what, boolean ok) {
        check.accept(what, ok);
    }

    static void run(BiConsumer<String, Boolean> checker) throws IOException {
        check = checker;
        shapes();
        frame();
        extraction();
        tooltips();
        modelLayers();
        renderLayers();
        woven();
    }

    /** Fabric API 0.170.0's members of what's here (fabric-rendering-v1), read off test-fixtures/fabric-api-members.txt. */
    private static final String FABRIC = """
            net/fabricmc/fabric/api/client/rendering/v1/ClientTooltipComponentCallback getClientComponent(Lnet/minecraft/world/inventory/tooltip/TooltipComponent;)Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipComponent;
            net/fabricmc/fabric/api/client/rendering/v1/ClientTooltipComponentCallback field EVENT Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/LivingEntityRenderLayerRegistrationCallback registerLayers(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;Lnet/fabricmc/fabric/api/client/rendering/v1/LivingEntityRenderLayerRegistrationCallback$RegistrationHelper;Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;)V
            net/fabricmc/fabric/api/client/rendering/v1/LivingEntityRenderLayerRegistrationCallback field EVENT Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/LivingEntityRenderLayerRegistrationCallback$RegistrationHelper register(Lnet/minecraft/client/renderer/entity/layers/RenderLayer;)V
            net/fabricmc/fabric/api/client/rendering/v1/ModelLayerRegistry static registerArmorModelLayers(Lnet/minecraft/client/renderer/entity/ArmorModelSet;Lnet/fabricmc/fabric/api/client/rendering/v1/ModelLayerRegistry$TexturedArmorModelSetProvider;)V
            net/fabricmc/fabric/api/client/rendering/v1/ModelLayerRegistry static registerModelLayer(Lnet/minecraft/client/model/geom/ModelLayerLocation;Lnet/fabricmc/fabric/api/client/rendering/v1/ModelLayerRegistry$TexturedLayerDefinitionProvider;)V
            net/fabricmc/fabric/api/client/rendering/v1/ModelLayerRegistry$TexturedArmorModelSetProvider createArmorModelSet()Lnet/minecraft/client/renderer/entity/ArmorModelSet;
            net/fabricmc/fabric/api/client/rendering/v1/ModelLayerRegistry$TexturedLayerDefinitionProvider createLayerDefinition()Lnet/minecraft/client/model/geom/builders/LayerDefinition;
            net/fabricmc/fabric/api/client/rendering/v1/level/AbstractLevelRenderContext gameRenderer()Lnet/minecraft/client/renderer/GameRenderer;
            net/fabricmc/fabric/api/client/rendering/v1/level/AbstractLevelRenderContext levelRenderer()Lnet/minecraft/client/renderer/LevelRenderer;
            net/fabricmc/fabric/api/client/rendering/v1/level/AbstractLevelRenderContext levelState()Lnet/minecraft/client/renderer/state/level/LevelRenderState;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelExtractionContext camera()Lnet/minecraft/client/Camera;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelExtractionContext deltaTracker()Lnet/minecraft/client/DeltaTracker;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelExtractionContext level()Lnet/minecraft/client/multiplayer/ClientLevel;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelExtractionEvents <init>()V
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelExtractionEvents field AFTER_BLOCK_OUTLINE_EXTRACTION Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelExtractionEvents field END_EXTRACTION Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelExtractionEvents$AfterBlockOutlineExtraction afterBlockOutlineExtraction(Lnet/fabricmc/fabric/api/client/rendering/v1/level/LevelExtractionContext;Lnet/minecraft/world/phys/HitResult;)V
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelExtractionEvents$EndExtraction endExtraction(Lnet/fabricmc/fabric/api/client/rendering/v1/level/LevelExtractionContext;)V
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents field AFTER_BLOCK_OUTLINE_EXTRACTION Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents field AFTER_OPAQUE_TERRAIN Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents field AFTER_RENDER_PASS Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents field AFTER_SOLID_FEATURES Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents field AFTER_TRANSLUCENT_FEATURES Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents field AFTER_TRANSLUCENT_TERRAIN Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents field BEFORE_BLOCK_OUTLINE Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents field BEFORE_GIZMOS Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents field BEFORE_RENDER_PASS Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents field BEFORE_TRANSLUCENT_TERRAIN Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents field COLLECT_SUBMITS Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents field END_EXTRACTION Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents field END_MAIN Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents field START_MAIN Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents$AfterOpaqueTerrain afterOpaqueTerrain(Lnet/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderPassRenderContext;)V
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents$AfterRenderPass afterRenderPass(Lnet/fabricmc/fabric/api/client/rendering/v1/level/LevelTerrainRenderContext;)V
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents$AfterSolidFeatures afterSolidFeatures(Lnet/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderPassRenderContext;)V
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents$AfterTranslucentFeatures afterTranslucentFeatures(Lnet/fabricmc/fabric/api/client/rendering/v1/level/LevelTranslucentRenderContext;)V
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents$AfterTranslucentTerrain afterTranslucentTerrain(Lnet/fabricmc/fabric/api/client/rendering/v1/level/LevelTranslucentRenderContext;)V
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents$BeforeBlockOutline beforeBlockOutline(Lnet/fabricmc/fabric/api/client/rendering/v1/level/LevelSubmitContext;Lnet/minecraft/client/renderer/state/level/BlockOutlineRenderState;)Z
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents$BeforeGizmos beforeGizmos(Lnet/fabricmc/fabric/api/client/rendering/v1/level/LevelSubmitContext;)V
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents$BeforeRenderPass beforeRenderPass(Lnet/fabricmc/fabric/api/client/rendering/v1/level/LevelTerrainRenderContext;)V
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents$BeforeTranslucentTerrain beforeTranslucentTerrain(Lnet/fabricmc/fabric/api/client/rendering/v1/level/LevelTranslucentRenderContext;)V
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents$CollectSubmits collectSubmits(Lnet/fabricmc/fabric/api/client/rendering/v1/level/LevelSubmitContext;)V
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents$EndMain endMain(Lnet/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderPassRenderContext;)V
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderEvents$StartMain startMain(Lnet/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderPassRenderContext;)V
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelRenderPassRenderContext renderPass()Lcom/mojang/renderpearl/api/commands/RenderPass;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelSubmitContext poseStack()Lcom/mojang/blaze3d/vertex/PoseStack;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelSubmitContext submitNodeCollector()Lnet/minecraft/client/renderer/SubmitNodeCollector;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelTerrainRenderContext sectionsToRender()Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;
            net/fabricmc/fabric/api/client/rendering/v1/level/LevelTranslucentRenderContext oitStage()Lnet/minecraft/client/renderer/oit/OitStage;
            """;

    private static void shapes() throws IOException {
        SelfTest.conformance("level events, model and render layers, tooltip components", FABRIC, 51);
        check("LevelRenderEvents' extraction events are LevelExtractionEvents' own (one event each)",
                LevelRenderEvents.AFTER_BLOCK_OUTLINE_EXTRACTION == LevelExtractionEvents.AFTER_BLOCK_OUTLINE_EXTRACTION
                        && LevelRenderEvents.END_EXTRACTION == LevelExtractionEvents.END_EXTRACTION);
    }

    /** What every listener of a frame's events heard: its event, with what the context held then. */
    private static final List<String> HEARD = new ArrayList<>();

    private static String said(String event, AbstractLevelRenderContext c) {
        String s = event;
        if (c instanceof LevelRenderPassRenderContext p && p.renderPass() != null) {
            s += " pass=" + p.renderPass();
        }
        if (c instanceof LevelTranslucentRenderContext t && t.oitStage() != null) {
            s += " stage=" + t.oitStage();
        }
        return s;
    }

    /** A render pass, as far as being one goes: a proxy saying its name. */
    private static com.mojang.renderpearl.api.commands.RenderPass pass(String name) {
        return (com.mojang.renderpearl.api.commands.RenderPass) java.lang.reflect.Proxy.newProxyInstance(SelfTestTapestry.class.getClassLoader(),
                new Class<?>[]{com.mojang.renderpearl.api.commands.RenderPass.class}, (proxy, m, args) -> switch (m.getName()) {
                    case "toString" -> name;
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> null;
                });
    }

    /**
     * A frame, the hooks' calls in the game's order: each event hears the one context, holding the
     * frame's state, pose stack, sections, pass and stage as the game had them there.
     */
    private static void frame() {
        LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register((c, outline) -> HEARD.add(said("outline", c) + " " + (outline == null)) && true);
        LevelRenderEvents.BEFORE_GIZMOS.register(c -> HEARD.add(said("gizmos", c)));
        LevelRenderEvents.COLLECT_SUBMITS.register(c -> HEARD.add(said("collect", c) + (c.poseStack() != null ? " posed" : "")));
        LevelRenderEvents.BEFORE_RENDER_PASS.register(c -> HEARD.add(said("before pass", c) + (c.sectionsToRender() == null ? "" : " sections")));
        LevelRenderEvents.START_MAIN.register(c -> HEARD.add(said("start main", c)));
        LevelRenderEvents.AFTER_OPAQUE_TERRAIN.register(c -> HEARD.add(said("opaque terrain", c)));
        LevelRenderEvents.AFTER_SOLID_FEATURES.register(c -> HEARD.add(said("solid features", c)));
        LevelRenderEvents.AFTER_TRANSLUCENT_FEATURES.register(c -> HEARD.add(said("translucent features", c)));
        LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(c -> HEARD.add(said("before translucent terrain", c)));
        LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.register(c -> HEARD.add(said("after translucent terrain", c)));
        LevelRenderEvents.END_MAIN.register(c -> HEARD.add(said("end main", c)));
        LevelRenderEvents.AFTER_RENDER_PASS.register(c -> HEARD.add(said("after pass", c)));
        List<Object> contexts = new ArrayList<>();
        LevelRenderEvents.COLLECT_SUBMITS.register(contexts::add);
        LevelRenderEvents.END_MAIN.register(contexts::add);
        LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.register(contexts::add);

        LevelRenderState state = new LevelRenderState();
        SubmitNodeStorage storage = new SubmitNodeStorage();
        PoseStack poses = new PoseStack();
        var main = pass("main");
        Tapestry.prepare(null, null, state, storage);
        check("a frame's context holds the level's render state and the submit storage it's handed",
                Tapestry.FRAME.levelState() == state && Tapestry.FRAME.submitNodeCollector() == storage && Tapestry.FRAME.renderPass() == null);
        check("the pose stack submitFeatures makes is passed on as it is, and kept", Tapestry.poseStack(poses) == poses);
        boolean outlined = Tapestry.outline();
        Tapestry.gizmos();
        Tapestry.collected();
        check("nothing always on top: the game's answer stands", !Tapestry.alwaysOnTop(false) && Tapestry.alwaysOnTop(true));
        Tapestry.sections(made(net.minecraft.client.renderer.chunk.ChunkSectionsToRender.DrawSeparate.class));
        Tapestry.beforePass();
        List<String> ran = new ArrayList<>();
        Tapestry.opaqueTerrain(main, () -> ran.add("opaque"));
        Tapestry.solidFeatures();
        Tapestry.translucentFeatures();
        Tapestry.translucentTerrain(() -> ran.add("translucent"));
        Tapestry.endMain(() -> ran.add("close"));
        check("a frame without improved transparency: each event in Fabric's order, the pass told from the main pass's start" + ": " + HEARD,
                outlined && HEARD.equals(List.of("outline true", "gizmos", "collect posed", "before pass sections", "start main pass=main",
                        "opaque terrain pass=main", "solid features pass=main", "translucent features pass=main",
                        "before translucent terrain pass=main", "after translucent terrain pass=main", "end main pass=main",
                        "after pass pass=main")));
        check("the game's own drawing runs between the events around it, once each", ran.equals(List.of("opaque", "translucent", "close")));
        check("every event of a frame is told the one context", contexts.size() == 3 && contexts.stream().allMatch(c -> c == Tapestry.FRAME));

        HEARD.clear();
        var stage = pass("transmittance pass");
        Tapestry.stageTerrain(stage, OitStage.TRANSMITTANCE, () -> ran.add("stage terrain"));
        Tapestry.stageFeatures(OitStage.TRANSMITTANCE, stage, () -> ran.add("stage features"));
        Tapestry.stageTerrain(null, OitStage.ACCUMULATE, () -> ran.add("stage terrain"));
        check("improved transparency: each stage's terrain and features told with the stage and its own pass (none where the game has none to tell)"
                        + ": " + HEARD,
                HEARD.equals(List.of("before translucent terrain pass=transmittance pass stage=TRANSMITTANCE",
                        "after translucent terrain pass=transmittance pass stage=TRANSMITTANCE",
                        "translucent features pass=transmittance pass stage=TRANSMITTANCE",
                        "before translucent terrain stage=ACCUMULATE", "after translucent terrain stage=ACCUMULATE")));

        HEARD.clear();
        Tapestry.prepare(null, null, state, storage);
        LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register((c, outline) -> {
            HEARD.add("says no");
            return false;
        });
        LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register((c, outline) -> HEARD.add("asked after") && true);
        boolean drawn = Tapestry.outline();
        check("the block outline: one listener saying no and it isn't drawn; every listener still asked (Fabric's ALL_TRUE): " + HEARD,
                !drawn && HEARD.equals(List.of("outline true", "says no", "asked after")));

        Tapestry.stageTerrain(pass("last"), OitStage.ACCUMULATE, () -> { });
        Tapestry.poseStack(poses);
        Tapestry.sections(made(net.minecraft.client.renderer.chunk.ChunkSectionsToRender.DrawSeparate.class));
        check("(what's to forget was kept)", Tapestry.FRAME.poseStack() == poses && Tapestry.FRAME.sectionsToRender() != null
                && Tapestry.FRAME.renderPass() != null && Tapestry.FRAME.oitStage() == OitStage.ACCUMULATE);
        Tapestry.prepare(null, null, new LevelRenderState(), storage);
        check("the next frame forgets the last one's pose stack, sections, pass and stage",
                Tapestry.FRAME.poseStack() == null && Tapestry.FRAME.sectionsToRender() == null && Tapestry.FRAME.renderPass() == null
                        && Tapestry.FRAME.oitStage() == null);
    }

    private static void extraction() {
        List<Object> told = new ArrayList<>();
        LevelExtractionEvents.END_EXTRACTION.register(c -> told.add("end " + (c.levelState() != null)));
        LevelRenderEvents.AFTER_BLOCK_OUTLINE_EXTRACTION.register((c, hit) -> told.add("outline " + hit));
        LevelRenderState state = new LevelRenderState();
        Tapestry.EXTRACTION.prepare(null, null, state, null, null, null);
        Tapestry.extracted();
        check("the extraction's end: its context holds the level's render state" + ": " + told,
                told.equals(List.of("end true")) && Tapestry.EXTRACTION.levelState() == state);
    }

    private static void tooltips() {
        var data = new net.minecraft.world.inventory.tooltip.BundleTooltip(null);
        check("no listener: the game draws a tooltip component", Linings.tooltip(data) == null);
        List<String> asked = new ArrayList<>();
        ClientTooltipComponentCallback.EVENT.register(d -> {
            asked.add("first");
            return null;
        });
        var mine = new net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip(null);
        ClientTooltipComponentCallback.EVENT.register(d -> {
            asked.add("second");
            return mine;
        });
        ClientTooltipComponentCallback.EVENT.register(d -> {
            asked.add("third");
            return null;
        });
        check("a tooltip component: the first listener answering non-null draws it, the rest not asked (Fabric's FIRST_NON_NULL)",
                Linings.tooltip(data) == mine && asked.equals(List.of("first", "second")));
    }

    private static void modelLayers() {
        List<ModelLayerLocation> known = new ArrayList<>();
        Linings.known = known::add;
        var loc = new ModelLayerLocation(Identifier.fromNamespaceAndPath("test", "lining"), "main");
        LayerDefinition def = LayerDefinition.create(new MeshDefinition(), 16, 16);
        int[] made = {0};
        ModelLayerRegistry.registerModelLayer(loc, () -> {
            made[0]++;
            return def;
        });
        check("a model layer registered is known to the game's list at once, its definition not made yet", known.equals(List.of(loc)) && made[0] == 0);
        check("a layer registered twice is refused (Fabric's message)",
                SelfTest.throwsWith(() -> ModelLayerRegistry.registerModelLayer(loc, () -> def), "Cannot replace registration for model layer \"test:lining#main\""));
        check("nulls are refused (Fabric's messages)",
                SelfTest.throwsWith(() -> ModelLayerRegistry.registerModelLayer(null, () -> def), "ModelLayerLocation cannot be null")
                        && SelfTest.throwsWith(() -> ModelLayerRegistry.registerModelLayer(loc, null), "TexturedLayerDefinitionProvider cannot be null")
                        && SelfTest.throwsWith(() -> ModelLayerRegistry.registerArmorModelLayers(null, () -> null), "ArmorModelSet cannot be null"));
        var armor = new ArmorModelSet<>(new ModelLayerLocation(Identifier.fromNamespaceAndPath("test", "armor"), "head"),
                new ModelLayerLocation(Identifier.fromNamespaceAndPath("test", "armor"), "chest"),
                new ModelLayerLocation(Identifier.fromNamespaceAndPath("test", "armor"), "legs"),
                new ModelLayerLocation(Identifier.fromNamespaceAndPath("test", "armor"), "feet"));
        LayerDefinition[] parts = new LayerDefinition[4];
        for (int i = 0; i < 4; i++) {
            parts[i] = LayerDefinition.create(new MeshDefinition(), 16, 16);
        }
        ModelLayerRegistry.registerArmorModelLayers(armor, () -> new ArmorModelSet<>(parts[0], parts[1], parts[2], parts[3]));
        check("an armor set's four layers are known at once", known.size() == 5 && known.containsAll(List.of(armor.head(), armor.chest(), armor.legs(), armor.feet())));
        check("an armor set registered twice is refused (Fabric's message)",
                SelfTest.throwsWith(() -> ModelLayerRegistry.registerArmorModelLayers(armor, () -> null), "Cannot replace registration for armor model layer"));
        ImmutableMap.Builder<ModelLayerLocation, LayerDefinition> builder = ImmutableMap.builder();
        Linings.roots(builder);
        Map<ModelLayerLocation, LayerDefinition> roots = builder.build();
        check("the game's layer definitions get each registered one, made then, and each armor piece's",
                roots.size() == 5 && roots.get(loc) == def && made[0] == 1 && roots.get(armor.head()) == parts[0] && roots.get(armor.feet()) == parts[3]);
        Linings.known = location -> net.minecraft.client.model.geom.ModelLayers.ALL_MODELS.add(location);
    }

    private static void renderLayers() {
        List<Object> added = new ArrayList<>();
        var layer = (RenderLayer<?, ?>) made(net.minecraft.client.renderer.entity.layers.CapeLayer.class);
        List<Object> told = new ArrayList<>();
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            told.add(type);
            helper.register(cast(layer));
        });
        Linings.rendered(net.minecraft.world.entity.EntityTypes.PLAYER, null, null, l -> added.add(l));
        check("a living entity's renderer made: told with its type; a layer registered is added to it", told.equals(List.of(
                net.minecraft.world.entity.EntityTypes.PLAYER)) && added.equals(List.of(layer)));
        Linings.rendered(net.minecraft.world.entity.EntityTypes.PIG, new Object(), null);
        check("a renderer that isn't a living entity's is told to nobody", told.size() == 1);
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> helper.register(null));
        check("a null layer is refused (Fabric's message)", SelfTest.throwsWith(
                () -> Linings.rendered(net.minecraft.world.entity.EntityTypes.PLAYER, null, null, l -> added.add(l)), "Render layer cannot be null"));
    }

    @SuppressWarnings("unchecked")
    private static <T extends net.minecraft.client.renderer.entity.state.EntityRenderState> RenderLayer<T, net.minecraft.client.model.EntityModel<T>> cast(Object o) {
        return (RenderLayer<T, net.minecraft.client.model.EntityModel<T>>) o;
    }

    /**
     * {@link SelfTest#calls}, of the method named {@code method} or, given as name and descriptor
     * together, that one: the game's calls (net.minecraft's) as "Owner.name(desc)", RGCT's hooks
     * "HOOK", a call RGCT wraps "WRAPPED".
     */
    private static List<String> calls(byte[] bytes, String method) {
        int paren = method.indexOf('(');
        String name = paren < 0 ? method : method.substring(0, paren);
        String desc = paren < 0 ? null : method.substring(paren);
        java.lang.classfile.ClassModel cm = ClassFile.of().parse(bytes);
        for (java.lang.classfile.MethodModel m : cm.methods()) {
            if (m.methodName().equalsString(name) && (desc == null || m.methodType().equalsString(desc))) {
                String dispatch = "io/github/hronosin/miracle/rgct/HookDispatch";
                List<String> out = new ArrayList<>();
                for (var e : m.code().orElseThrow()) {
                    if (e instanceof java.lang.classfile.instruction.InvokeInstruction i) {
                        String owner = i.owner().asInternalName();
                        if (owner.equals(dispatch)) {
                            out.add("HOOK");
                        } else if (owner.startsWith("net/minecraft/")) {
                            out.add(owner.substring(owner.lastIndexOf('/') + 1) + "." + i.name().stringValue() + i.type().stringValue());
                        }
                    } else if (e instanceof java.lang.classfile.instruction.InvokeDynamicInstruction i
                            && i.bootstrapMethod().owner().descriptorString().equals("L" + dispatch + ";")) {
                        out.add(i.bootstrapMethod().methodName().equals("bootstrapWrap") ? "WRAPPED" : "HOOK");
                    }
                }
                return out;
            }
        }
        return List.of();
    }

    private static Object made(Class<?> type) {
        return SelfTest.made(type);
    }

    /** A jar whose one class names what's given (classes, and fields as Owner.NAME), for Embroidery's pattern. */
    private static Path naming(List<String> names) throws IOException {
        byte[] cls = ClassFile.of().build(ClassDesc.of("selftest.Names"), cb -> cb.withMethodBody("names", MethodTypeDesc.of(ConstantDescs.CD_void),
                ClassFile.ACC_STATIC, code -> {
                    for (String n : names) {
                        int dot = n.indexOf('.');
                        if (dot < 0) {
                            code.ldc(ClassDesc.ofInternalName(n)).pop();
                        } else {
                            code.getstatic(ClassDesc.ofInternalName(n.substring(0, dot)), n.substring(dot + 1), ConstantDescs.CD_Object).pop();
                        }
                    }
                    code.return_();
                }));
        Path jar = Files.createTempFile("embroidery-pattern", ".jar");
        jar.toFile().deleteOnExit();
        try (OutputStream out = Files.newOutputStream(jar); ZipOutputStream z = new ZipOutputStream(out)) {
            z.putNextEntry(new ZipEntry("selftest/Names.class"));
            z.write(cls);
            z.closeEntry();
        }
        return jar;
    }

    /**
     * Where the hooks land in the game's code: RGCT weaves the game's classes as in a game, with
     * Embroidery's hooks as baked for this game (26.4's shapes from its fallback), for a mod naming
     * every event here.
     */
    private static void woven() throws IOException {
        String api = "net/fabricmc/fabric/api/client/rendering/v1/";
        List<String> names = new ArrayList<>(List.of(api + "ModelLayerRegistry", api + "LivingEntityRenderLayerRegistrationCallback",
                api + "ClientTooltipComponentCallback", api + "level/LevelExtractionEvents.END_EXTRACTION"));
        for (String e : List.of("BEFORE_BLOCK_OUTLINE", "BEFORE_GIZMOS", "COLLECT_SUBMITS", "BEFORE_RENDER_PASS", "START_MAIN",
                "AFTER_OPAQUE_TERRAIN", "AFTER_SOLID_FEATURES", "AFTER_TRANSLUCENT_FEATURES", "BEFORE_TRANSLUCENT_TERRAIN",
                "AFTER_TRANSLUCENT_TERRAIN", "END_MAIN", "AFTER_RENDER_PASS")) {
            names.add(api + "level/LevelRenderEvents." + e);
        }
        ClassLoader game = net.minecraft.client.renderer.LevelRenderer.class.getClassLoader();
        String version = SelfTest.gameVersion();
        ClassLoader baked = new SelfTest.Baked(SelfTest.class.getClassLoader(), "META-INF/miracle/baked/" + version + "/");
        io.github.hronosin.miracle.rgct.TransformRegistry registry = new io.github.hronosin.miracle.rgct.TransformRegistry();
        List<String> done = new ArrayList<>();
        try {
            Class<?> pattern = Class.forName(Pattern.class.getName(), true, baked);
            java.lang.reflect.Method of = pattern.getDeclaredMethod("of", List.class);
            of.setAccessible(true);
            Object p = of.invoke(null, List.of(naming(names)));
            Class<?> stitches = Class.forName(Stitches.class.getName(), true, baked);
            for (String m : List.of("linings", "levelRendering")) {
                java.lang.reflect.Method hooks = stitches.getDeclaredMethod(m, io.github.hronosin.miracle.rgct.Rgct.class, pattern, List.class);
                hooks.setAccessible(true);
                hooks.invoke(null, registry.viewFor("miracle-embroidery"), p, done);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        check("Minecraft " + version + ", a mod naming them all: " + done, done.equals(List.of("model layers", "render layers", "tooltip components",
                "level extraction", "level rendering")));
        java.util.function.BiFunction<String, String, List<String>> woven = (c, m) -> {
            try {
                byte[] b = registry.transform(c.replace('/', '.'), SelfTest.gameBytes(game, c), game);
                return calls(b == null ? SelfTest.gameBytes(game, c) : b, m);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        };
        boolean v26_4 = !version.startsWith("26.3");
        String lr = "net/minecraft/client/renderer/LevelRenderer";
        String x = "net/minecraft/client/renderer/extract/LevelExtractor";
        java.util.function.BiFunction<String, String, List<String>> shape = (cm, anchors) -> {
            int at = cm.indexOf(' ');
            List<String> out = new ArrayList<>();
            for (String call : woven.apply(cm.substring(0, at), cm.substring(at + 1))) {
                if (call.equals("HOOK") || call.equals("WRAPPED")) {
                    out.add(call);
                } else {
                    for (String a : anchors.isEmpty() ? new String[0] : anchors.split(",")) {
                        if (call.startsWith(a + "(")) {
                            out.add(a);
                        }
                    }
                }
            }
            return out;
        };
        String at = "Minecraft " + version + ", ";
        List<String> extract = shape.apply(x + " extract", "LevelExtractor.allChanged");
        check(at + "the extraction: prepared first thing in LevelExtractor.extract, ended at its return (Fabric's END_EXTRACTION): " + extract,
                extract.equals(List.of("HOOK", "LevelExtractor.allChanged", "HOOK")));
        List<String> outline = shape.apply(x + " extractBlockOutline", "BlockHitResult.getType");
        check(at + "the block outline extracted: at each of extractBlockOutline's returns, nothing else (Fabric's AFTER_BLOCK_OUTLINE_EXTRACTION): " + outline,
                outline.equals(List.of("HOOK", "BlockHitResult.getType", "HOOK", "HOOK")));
        List<String> submit = shape.apply(lr + " submitFeatures", "LevelRenderer.submitEntities,LevelRenderer.submitBlockOutline,"
                + "LevelRenderer.finalizeGizmoCollection,LevelRenderer.checkPoseStack");
        check(at + "submitFeatures: the frame prepared at its head, its pose stack kept as it's made, the gizmos after the block outline, "
                        + "the submits collected at its return (Fabric's BEFORE_GIZMOS, COLLECT_SUBMITS): " + submit,
                submit.equals(List.of("HOOK", "WRAPPED", "LevelRenderer.submitEntities", "LevelRenderer.submitBlockOutline", "HOOK",
                        "LevelRenderer.finalizeGizmoCollection", "LevelRenderer.checkPoseStack", "HOOK")));
        List<String> blockOutline = shape.apply(lr + " submitBlockOutline", "BlockOutlineRenderState.pos");
        check(at + "the block outline asked before it's submitted, once there is one (Fabric's BEFORE_BLOCK_OUTLINE): " + blockOutline,
                blockOutline.equals(List.of("HOOK", "BlockOutlineRenderState.pos")));
        check(at + "whether the frame has always-on-top gizmos: the mods' too, at its return",
                shape.apply(lr + " frameHasAlwaysOnTopGizmos", "DrawableGizmoPrimitives.isEmpty").equals(List.of("DrawableGizmoPrimitives.isEmpty", "HOOK")));
        check(at + "the sections to draw kept as either way of preparing them returns them",
                shape.apply(lr + " prepareChunkRenders", "ChunkSectionsToRender$DrawSeparate.<init>").equals(List.of("ChunkSectionsToRender$DrawSeparate.<init>", "HOOK"))
                        && shape.apply(lr + " prepareChunkRendersIndirect", "ChunkSectionsToRender$DrawIndirect.<init>")
                        .equals(List.of("ChunkSectionsToRender$DrawIndirect.<init>", "HOOK")));
        List<String> main = shape.apply(lr + " lambda$addMainPass$0", "LevelRenderer.executeSolid,LevelRenderer.executeClassicTransparency,LevelRenderer.executeOit");
        check(at + "the main pass: before it's made, and its close wrapped after the classic transparency, before improved transparency's own passes "
                        + "(Fabric's BEFORE_RENDER_PASS, END_MAIN, AFTER_RENDER_PASS): " + main,
                main.equals(List.of("HOOK", "LevelRenderer.executeSolid", "LevelRenderer.executeClassicTransparency", "WRAPPED", "LevelRenderer.executeOit")));
        List<String> solid = shape.apply(lr + " executeSolid", "FeatureRenderDispatcher$PreparedFrame.executeSolid");
        check(at + "executeSolid: the opaque terrain's drawing wrapped, the solid features followed (Fabric's START_MAIN, AFTER_OPAQUE_TERRAIN, "
                        + "AFTER_SOLID_FEATURES): " + solid,
                solid.equals(List.of("WRAPPED", "FeatureRenderDispatcher$PreparedFrame.executeSolid", "HOOK")));
        List<String> classic = shape.apply(lr + " executeClassicTransparency",
                "FeatureRenderDispatcher$PreparedFrame.executeTranslucent,FeatureRenderDispatcher$PreparedFrame.executeTranslucentAfterTerrain");
        check(at + "executeClassicTransparency: the translucent features followed, the translucent terrain's drawing wrapped "
                        + "(Fabric's AFTER_TRANSLUCENT_FEATURES, BEFORE and AFTER_TRANSLUCENT_TERRAIN): " + classic,
                classic.equals(List.of("FeatureRenderDispatcher$PreparedFrame.executeTranslucent", "HOOK", "WRAPPED",
                        "FeatureRenderDispatcher$PreparedFrame.executeTranslucentAfterTerrain")));
        List<String> oit = shape.apply(lr + " executeOit", "OitRenderPassProvider.createRenderPass,ChunkSectionLayerGroup.layers");
        check(at + "executeOit: each stage's translucent terrain wrapped, then its features (" + (v26_4 ? "renderLayers, in the stage's pass" : "renderOit")
                        + "): " + oit,
                oit.equals(v26_4 ? List.of("ChunkSectionLayerGroup.layers", "WRAPPED", "WRAPPED")
                        : List.of("WRAPPED", "OitRenderPassProvider.createRenderPass", "WRAPPED")));
        check(at + "the game's layer definitions: their map's build wrapped, the mods' put in first (Fabric's LayerDefinitionsMixin)",
                shape.apply("net/minecraft/client/model/geom/LayerDefinitions createRoots", "ModelLayers.getKnownLocations")
                        .equals(List.of("WRAPPED", "ModelLayers.getKnownLocations")));
        String renderers = "net/minecraft/client/renderer/entity/EntityRenderers";
        List<String> put = shape.apply(renderers + " " + (v26_4 ? "createEntityRenderers" : "lambda$createEntityRenderers$0"),
                "EntityRendererProvider.create");
        check(at + "each entity renderer as it's put in the map (" + (v26_4 ? "createEntityRenderers" : "its lambda") + "), "
                        + "and the two players' as they're made (Fabric's EntityRenderersMixin): " + put,
                put.equals(List.of("EntityRendererProvider.create", "WRAPPED"))
                        && shape.apply(renderers + " createAvatarRenderers", "").equals(List.of("WRAPPED", "WRAPPED")));
        List<String> tooltip = shape.apply("net/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipComponent create(Lnet/minecraft/world/inventory/tooltip/"
                + "TooltipComponent;)Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipComponent;", "BundleTooltip.contents");
        check(at + "a tooltip component: asked first thing in ClientTooltipComponent.create (Fabric's ClientTooltipComponentMixin): " + tooltip,
                tooltip.equals(List.of("HOOK", "BundleTooltip.contents")));
    }
}
