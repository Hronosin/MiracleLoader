package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.Commands;

import java.util.List;

/**
 * 26.4: droppers dispense by their behaviours, one of them into a container; commands come from Commands#registerVanillaCommands into a dispatcher it's handed, the
 * client's in a SuggestionBox; screens and the HUD are drawn without the mouse and the delta.
 */
final class Stitches {

    private static final String GGE = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;";
    private static final String G = "(" + GGE + ")V";
    private static final String HUD = "net.minecraft.client.gui.Hud";
    private static final String SPECTATOR = "net.minecraft.client.gui.components.spectator.SpectatorGui";
    private static final String BAR = "net.minecraft.client.gui.contextualbar.ContextualBar";

    private record Anchor(String path, String inOwner, String in, String inDesc, String owner, String name, String desc) {

        Anchor(String path, String in, String inDesc, String owner, String name, String desc) {
            this(path, HUD, in, inDesc, owner, name, desc);
        }
    }

    static List<Anchor> anchors() {
        String player = "Lnet/minecraft/world/entity/player/Player;";
        return List.of(
                new Anchor("misc_overlays", "extractRenderState", G, HUD, "extractCameraOverlays", G),
                new Anchor("crosshair", "extractRenderState", G, HUD, "extractCrosshair", G),
                new Anchor("spectator_menu", SPECTATOR, "extractRenderState", G, SPECTATOR, "extractHotbar", G),
                new Anchor("hotbar", "extractHotbarAndDecorations", G, HUD, "extractItemHotbar", G),
                new Anchor("armor_bar", "extractPlayerHealth", G, HUD, "extractArmor", "(" + GGE + player + "IIII)V"),
                new Anchor("health_bar", "extractPlayerHealth", G, HUD, "extractHearts", "(" + GGE + player + "IIIIFIIIZ)V"),
                new Anchor("food_bar", "extractPlayerHealth", G, HUD, "extractFood", "(" + GGE + player + "II)V"),
                new Anchor("air_bar", "extractPlayerHealth", G, HUD, "extractAirBubbles", "(" + GGE + player + "III)V"),
                new Anchor("mount_health", "extractHotbarAndDecorations", G, HUD, "extractVehicleHealth", G),
                new Anchor("info_bar", "extractHotbarAndDecorations", G, BAR, "extractBackground", G),
                new Anchor("experience_level", "extractHotbarAndDecorations", G, BAR, "extractExperienceLevel",
                        "(" + GGE + "Lnet/minecraft/client/gui/Font;I)V"),
                new Anchor("info_bar_foreground", "extractHotbarAndDecorations", G, BAR, "extractRenderState", G),
                new Anchor("held_item_tooltip", "extractHotbarAndDecorations", G, HUD, "extractSelectedItemName", G),
                new Anchor("spectator_tooltip", SPECTATOR, "extractRenderState", G, SPECTATOR, "extractAction", G),
                new Anchor("mob_effects", "extractRenderState", G, HUD, "extractEffects", G),
                new Anchor("boss_bar", "extractRenderState", G, HUD, "extractBossOverlay", G),
                new Anchor("sleep", "extractRenderState", G, HUD, "extractSleepOverlay", G),
                new Anchor("demo_timer", "extractRenderState", G, HUD, "extractDemoOverlay", G),
                new Anchor("scoreboard", "extractRenderState", G, HUD, "extractScoreboardSidebar", G),
                new Anchor("overlay_message", "extractRenderState", G, HUD, "extractOverlayMessage", G),
                new Anchor("title_and_subtitle", "extractRenderState", G, HUD, "extractTitle", G),
                new Anchor("chat", "extractRenderState", G, HUD, "extractChat", G),
                new Anchor("player_list", "extractRenderState", G, "net.minecraft.client.gui.components.PlayerTabOverlay",
                        "extractRenderState", G),
                new Anchor("subtitles", "extractRenderState", G, HUD, "extractSubtitleOverlay", "(" + GGE + "Z)V"));
    }

    static String hudDraw() {
        return G;
    }

    static void screenDrawing(Rgct rgct, String screen) {
        rgct.target("net.minecraft.client.gui.Gui").method("extractRenderState", "(Lnet/minecraft/client/DeltaTracker;ZZ)V")
                .wrapVoid(Rgct.call(screen, "extractRenderStateWithTooltipAndSubtitles", G),
                        (Object s, Object g, Redirect.Do2<Object, Object> original) -> {
                            Scenes.extract(0, s, g, null, null, null);
                            original.call(s, g);
                            Scenes.extract(3, s, g, null, null, null);
                        });
        rgct.target(screen).method("extractRenderStateWithTooltipAndSubtitles", G)
                .interceptAfterCall(Rgct.call(screen, "extractBackground", G),
                        ctx -> Scenes.extract(1, ctx.self(), ctx.arg(0), null, null, null))
                .interceptAfterCall(Rgct.call(screen, "extractRenderState", G),
                        ctx -> Scenes.extract(4, ctx.self(), ctx.arg(0), null, null, null));
        String container = "net.minecraft.client.gui.screens.inventory.AbstractContainerScreen";
        rgct.target(container).method("extractRenderState", G)
                .interceptAfterCall(Rgct.call(container, "extractContents", G),
                        ctx -> Scenes.extract(2, ctx.self(), ctx.arg(0), null, null, null));
        rgct.target("net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen").method("extractRenderState", G)
                .interceptAfterCall(Rgct.call("net.minecraft.client.gui.screens.recipebook.RecipeBookComponent", "extractRenderState", G),
                        ctx -> Scenes.extract(2, ctx.self(), ctx.arg(0), null, null, null));
    }

    /**
     * 26.4: parse contexts hold permissions (Fabric's ParseContext mixin); ParseContext.of gives one with its
     * owner's context; CommandBox, knowing only the game's requirements, takes Fabric's too (Fabric's CommandBox mixin).
     */
    static void permissionsVersioned(Rgct rgct, boolean client) {
        rgct.target("net.minecraft.commands.ParseContext").implement("net.fabricmc.fabric.api.permission.v1.PermissionContextOwner");
        for (String owner : new String[]{"Lnet/minecraft/commands/CommandSourceStack;", "Lnet/minecraft/server/level/ServerPlayer;"}) {
            rgct.target("net.minecraft.commands.ParseContext").method("of", "(" + owner + ")Lnet/minecraft/commands/ParseContext;")
                    .interceptReturn(ctx -> ctx.setReturnValue(ParsedWith.wrap(ctx.returnValue(), ctx.arg(0))));
        }
        String box = "net.minecraft.commands.CommandBox";
        Rgct.Call refused = Rgct.allocate("java.lang.UnsupportedOperationException", "(Ljava/lang/String;)V");
        rgct.target(box).method("canNodeRun", "(Lcom/mojang/brigadier/tree/CommandNode;Lnet/minecraft/server/permissions/PermissionSetSupplier;)Z")
                .interceptCall(refused, ctx -> {
                    Boolean r = Warrants.canRun(((com.mojang.brigadier.tree.CommandNode<?>) ctx.arg(0)).getRequirement(), ctx.arg(1));
                    if (r != null) {
                        ctx.cancel(r);
                    }
                });
        rgct.target(box).method("convertNodePermissionCheck", "(Ljava/util/function/Predicate;)Ljava/util/function/Predicate;")
                .interceptCall(refused, ctx -> {
                    if (ctx.arg(0) instanceof Warrants.CommandCheck<?> check) {
                        ctx.cancel(check.cast());
                    }
                });
        for (String m : new String[]{"canNodeRun", "convertNodePermissionCheck"}) {
            rgct.target(box).method(m).wrap(Rgct.construct("java.lang.UnsupportedOperationException", "(Ljava/lang/String;)V"),
                    (String message, Redirect.Call1<String, Object> original) -> original.call(message.replace("PermissionProviderCheck",
                            "vanilla's PermissionProviderCheck or fabric's PermissionPredicates")));
        }
    }

    static void commands(Rgct rgct, Pattern p, boolean client, List<String> done) {
        if (p.names("command/v2/CommandRegistrationCallback", "EVENT")) {
            // the server's tree is built by handing a fresh dispatcher to registerVanillaCommands
            rgct.target("net.minecraft.commands.Commands")
                    .method("registerVanillaCommands", "(Lcom/mojang/brigadier/CommandDispatcher;"
                            + "Lnet/minecraft/commands/Commands$CommandSelection;Lnet/minecraft/commands/CommandBuildContext;)V")
                    .interceptReturn(ctx -> CommandRegistrationCallback.EVENT.invoker().register(
                            cast(ctx.arg(0)), (CommandBuildContext) ctx.arg(2), (Commands.CommandSelection) ctx.arg(1)));
            done.add("commands");
        }
        if (client && (p.names("client/command/v2/ClientCommandRegistrationCallback") || p.names("client/command/v2/ClientCommands"))) {
            rgct.target("net.minecraft.client.multiplayer.ClientSuggestionContext")
                    .implement("net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource");
            // the server's commands now arrive at the listener both phases share
            rgct.target("net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl")
                    .method("handleCommands", "(Lnet/minecraft/network/protocol/game/ClientboundCommandsPacket;)V")
                    .atReturn(self -> {
                        if (self instanceof net.minecraft.client.multiplayer.ClientPacketListener c) {
                            Typed.made(c);
                        }
                    });
            rgct.target("net.minecraft.client.multiplayer.ClientPacketListener")
                    .method("sendCommand", "(Ljava/lang/String;)V")
                    .interceptHead(ctx -> {
                        if (Typed.sent((net.minecraft.client.multiplayer.ClientPacketListener) ctx.self(), (String) ctx.arg(0))) {
                            ctx.cancel();
                        }
                    })
                    .and()
                    .method("sendUnattendedCommand", "(Ljava/lang/String;Lnet/minecraft/client/gui/screens/Screen;)V")
                    .interceptHead(ctx -> {
                        if (Typed.sent((net.minecraft.client.multiplayer.ClientPacketListener) ctx.self(), (String) ctx.arg(0))) {
                            ctx.cancel();
                        }
                    });
            done.add("client commands");
        }
    }

    @SuppressWarnings("unchecked")
    private static com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> cast(Object d) {
        return (com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack>) d;
    }

    /**
     * InsertIntoContainerDispenseBehaviorMixin: a dropper's own behaviour, when no container is
     * before it, puts one item into the storage there (and stops, if it won't take it).
     */
    static void dispensers(Rgct rgct) {
        rgct.target("net.minecraft.core.dispenser.InsertIntoContainerDispenseBehavior")
                .method("execute", "(Lnet/minecraft/core/dispenser/BlockSource;Lnet/minecraft/world/item/ItemStack;)"
                        + "Lnet/minecraft/core/dispenser/DispenseBehavior$DispenseResult;")
                .interceptAfterCall(Rgct.store("into", "Lnet/minecraft/world/Container;"), ctx -> {
                    if (ctx.local("into") == null) {
                        Object result = io.github.hronosin.miracle.embroidery.bobbin.Spouts.dispense(ctx.arg(0), ctx.arg(1));
                        if (result != null) {
                            ctx.cancel(result);
                        }
                    }
                });
    }

    /** 26.4 puts the entity renderers in their map inside {@code createEntityRenderers} itself, no lambda. */
    static String entityRenderersPut() {
        return "createEntityRenderers";
    }

    static String entityRenderersPutShape() {
        return "(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;)Ljava/util/Map;";
    }

    /** 26.4's main pass lambda: the prepared frame second. */
    static String mainPass() {
        return "(Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;"
                + "ZLnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;ZZ)V";
    }

    /** 26.4's passes have a layout. */
    static String createRenderPass() {
        return "(Ljava/util/function/Supplier;Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout;Lcom/mojang/renderpearl/api/textures/GpuTextureView;"
                + "Ljava/util/Optional;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/OptionalDouble;)"
                + "Lcom/mojang/renderpearl/api/commands/RenderPass;";
    }

    /** 26.4's executeSolid and executeClassicTransparency: the fog's textures, and a flag. */
    static String executeShape() {
        return "(Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender$ImprovedFogTextures;"
                + "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;Lcom/mojang/renderpearl/api/commands/RenderPass;Z)V";
    }

    /** 26.4's renderGroup: the fog's textures and two flags after; the pass still third of the values. */
    static String renderGroup() {
        return "(Lnet/minecraft/client/renderer/chunk/ChunkSectionLayerGroup;Lcom/mojang/renderpearl/api/commands/RenderPass;"
                + "Lcom/mojang/renderpearl/api/textures/GpuSampler;Lcom/mojang/renderpearl/api/textures/GpuTextureView;"
                + "Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender$ImprovedFogTextures;ZZ)V";
    }

    static String executeOit() {
        return "(Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;Z)V";
    }

    /**
     * 26.4 draws each stage's translucent terrain in the stage's own pass, with renderLayers
     * (Fabric's wrapRenderOitTranslucentTerrain): the object, the layers, the sampler, the pass
     * (values[3]) ... the stage (values[8]).
     */
    static void oitTerrain(Rgct rgct) {
        rgct.target("net.minecraft.client.renderer.LevelRenderer").method("executeOit", executeOit())
                .wrapManyVoid(Rgct.call("net.minecraft.client.renderer.chunk.ChunkSectionsToRender", "renderLayers",
                                "([Lnet/minecraft/client/renderer/chunk/ChunkSectionLayer;Lcom/mojang/renderpearl/api/textures/GpuSampler;"
                                        + "Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/renderpearl/api/textures/GpuTextureView;"
                                        + "Lcom/mojang/renderpearl/api/textures/GpuTextureView;"
                                        + "Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender$ImprovedFogTextures;Z"
                                        + "Lnet/minecraft/client/renderer/oit/OitStage;Z)V"),
                        new Tapestry.Terrain(Tapestry.Terrain.STAGE, 3, 8));
    }
}
