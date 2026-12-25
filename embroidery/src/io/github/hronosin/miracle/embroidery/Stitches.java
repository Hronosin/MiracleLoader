package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.rgct.Here;
import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;
import io.github.hronosin.miracle.toolchain.Vicar;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import io.github.hronosin.miracle.embroidery.applique.Applique;
import io.github.hronosin.miracle.embroidery.bobbin.Quirks;
import io.github.hronosin.miracle.embroidery.bobbin.Spouts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;

/**
 * Each part of Fabric API, stitched into the game where Fabric puts it, when a mod names it
 * ({@link Pattern}). Registered in {@code transform()}: only names here, and lambdas (not method
 * references, which would load their classes now); game classes are touched once the hooks run.
 */
final class Stitches {

    private static final String SERVER = "net.minecraft.server.MinecraftServer";
    private static final String SERVER_LEVEL = "net.minecraft.server.level.ServerLevel";
    private static final String GAME_MODE = "net.minecraft.server.level.ServerPlayerGameMode";
    private static final String MP_GAME_MODE = "net.minecraft.client.multiplayer.MultiPlayerGameMode";
    private static final String GGE = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;";
    private static final String GGE_DT = "(" + GGE + "Lnet/minecraft/client/DeltaTracker;)V";
    private static final String HUD = "net.minecraft.client.gui.Hud";
    private static final String SPECTATOR = "net.minecraft.client.gui.components.spectator.SpectatorGui";
    private static final String BAR = "net.minecraft.client.gui.contextualbar.ContextualBar";

    /** A game HUD element: the call that draws it, in which of the Hud's methods (its first argument the graphics). */
    private record Anchor(String path, String inOwner, String in, String inDesc, String owner, String name, String desc) {

        Anchor(String path, String in, String inDesc, String owner, String name, String desc) {
            this(path, HUD, in, inDesc, owner, name, desc);
        }
    }

    /** The game's HUD elements, where each is drawn: 26.4 draws them without the delta, a fallback. */
    static List<Anchor> anchors() {
        return ANCHORS;
    }

    /** The descriptor of Hud#extractRenderState, where the HUD is drawn. */
    static String hudDraw() {
        return GGE_DT;
    }

    private static final List<Anchor> ANCHORS = List.of(
            new Anchor("misc_overlays", "extractRenderState", GGE_DT, HUD, "extractCameraOverlays", GGE_DT),
            new Anchor("crosshair", "extractRenderState", GGE_DT, HUD, "extractCrosshair", GGE_DT),
            new Anchor("spectator_menu", "extractHotbarAndDecorations", GGE_DT, SPECTATOR, "extractHotbar", "(" + GGE + ")V"),
            new Anchor("hotbar", "extractHotbarAndDecorations", GGE_DT, HUD, "extractItemHotbar", GGE_DT),
            new Anchor("armor_bar", "extractPlayerHealth", "(" + GGE + ")V", HUD, "extractArmor",
                    "(" + GGE + "Lnet/minecraft/world/entity/player/Player;IIII)V"),
            new Anchor("health_bar", "extractPlayerHealth", "(" + GGE + ")V", HUD, "extractHearts",
                    "(" + GGE + "Lnet/minecraft/world/entity/player/Player;IIIIFIIIZ)V"),
            new Anchor("food_bar", "extractPlayerHealth", "(" + GGE + ")V", HUD, "extractFood",
                    "(" + GGE + "Lnet/minecraft/world/entity/player/Player;II)V"),
            new Anchor("air_bar", "extractPlayerHealth", "(" + GGE + ")V", HUD, "extractAirBubbles",
                    "(" + GGE + "Lnet/minecraft/world/entity/player/Player;III)V"),
            new Anchor("mount_health", "extractHotbarAndDecorations", GGE_DT, HUD, "extractVehicleHealth", "(" + GGE + ")V"),
            new Anchor("info_bar", "extractHotbarAndDecorations", GGE_DT, BAR, "extractBackground", GGE_DT),
            new Anchor("experience_level", "extractHotbarAndDecorations", GGE_DT, BAR, "extractExperienceLevel",
                    "(" + GGE + "Lnet/minecraft/client/gui/Font;I)V"),
            new Anchor("info_bar_foreground", "extractHotbarAndDecorations", GGE_DT, BAR, "extractRenderState", GGE_DT),
            new Anchor("held_item_tooltip", "extractHotbarAndDecorations", GGE_DT, HUD, "extractSelectedItemName", "(" + GGE + ")V"),
            new Anchor("spectator_tooltip", "extractHotbarAndDecorations", GGE_DT, SPECTATOR, "extractAction", "(" + GGE + ")V"),
            new Anchor("mob_effects", "extractRenderState", GGE_DT, HUD, "extractEffects", GGE_DT),
            new Anchor("boss_bar", "extractRenderState", GGE_DT, HUD, "extractBossOverlay", GGE_DT),
            new Anchor("sleep", "extractRenderState", GGE_DT, HUD, "extractSleepOverlay", GGE_DT),
            new Anchor("demo_timer", "extractRenderState", GGE_DT, HUD, "extractDemoOverlay", GGE_DT),
            new Anchor("scoreboard", "extractRenderState", GGE_DT, HUD, "extractScoreboardSidebar", GGE_DT),
            new Anchor("overlay_message", "extractRenderState", GGE_DT, HUD, "extractOverlayMessage", GGE_DT),
            new Anchor("title_and_subtitle", "extractRenderState", GGE_DT, HUD, "extractTitle", GGE_DT),
            new Anchor("chat", "extractRenderState", GGE_DT, HUD, "extractChat", GGE_DT),
            new Anchor("player_list", "extractRenderState", GGE_DT, HUD, "extractTabList", GGE_DT),
            new Anchor("subtitles", "extractRenderState", GGE_DT, HUD, "extractSubtitleOverlay", "(" + GGE + "Z)V"));

    private Stitches() {
    }

    /** Stitches what {@code p} asks for; says what, for the log. */
    static List<String> install(Rgct rgct, Pattern p, boolean client) {
        List<String> done = new ArrayList<>();
        lifecycle(rgct, p, done);
        ticks(rgct, p, client, done);
        players(rgct, p, client, done);
        interactions(rgct, p, client, done);
        selvage(rgct, p, client, done);
        networking(rgct, p, client, done);
        commands(rgct, p, client, done);
        contents(rgct, p, done);
        transfer(rgct, p, done);
        if (p.names("resource/v1/ResourceLoader")) {
            if (client) {
                rgct.target("net.minecraft.server.packs.resources.ReloadableResourceManager")
                        .method("createReload", "(Ljava/util/concurrent/Executor;Ljava/util/concurrent/Executor;"
                                + "Ljava/util/concurrent/CompletableFuture;Ljava/util/List;)Lnet/minecraft/server/packs/resources/ReloadInstance;")
                        .atHead(self -> Reloads.beforeReload(self));
            }
            rgct.target("net.minecraft.server.ReloadableServerResources")
                    .method("listeners", "()Ljava/util/List;")
                    .interceptReturn(ctx -> ctx.setReturnValue(Reloads.serverListeners(ctx.returnValue())));
            done.add("reload listeners");
        }
        if (client) {
            clientOnly(rgct, p, done);
        }
        return done;
    }

    /**
     * Fabric API's content registries, on MiracleToolChain's Sacraments: the game patched for what
     * the mods name, once, whoever else asked (a Miracle mod's {@code Sacraments} call too).
     */
    private static void contents(Rgct rgct, Pattern p, List<String> done) {
        List<String> sacraments = new ArrayList<>();
        if (p.names("registry/FlammableBlockRegistry")) {
            sacraments.add("flammable");
        }
        if (p.names("registry/OxidizableBlocksRegistry")) {
            sacraments.add("wax");
            sacraments.add("weather");
        }
        if (p.names("item/v1/BlockTransformerHelper")) {
            sacraments.add("strip"); // the tools: stripping, tilling and flattening share the patch
        }
        if (!sacraments.isEmpty()) {
            Vicar.prepare(rgct, sacraments.toArray(String[]::new));
            done.add("content registries (" + String.join(", ", sacraments).replace("strip", "tools") + ")");
        }
        if (p.names("item/v1/DefaultItemComponentEvents")) {
            Vicar.components(rgct, (built, registries) -> Sampler.components(built, registries));
            done.add("default item components");
        }
        if (p.names("item/v1/BlockTransformerEvents")) {
            Vicar.transformers(rgct, (key, transforms, source, lookup) -> Sampler.transformers(key, transforms, source, lookup));
            done.add("block transformer events");
        }
    }

    /**
     * Fabric API's transfer module (since 0.15): the game's containers held quiet while a storage
     * sets them, hoppers, droppers and crafters moving into (and out of) any storage, and the
     * fluids' sounds asked of their attribute handlers. Each where Fabric's mixin is.
     */
    private static void transfer(Rgct rgct, Pattern p, List<String> done) {
        if (!p.namesUnder("transfer/v1")) {
            return;
        }
        String set = "(ILnet/minecraft/world/item/ItemStack;)V";
        String be = "net.minecraft.world.level.block.entity.";
        // SimpleContainerMixin, BaseContainerBlockEntityMixin, ListBackedContainerMixin: setItem's setChanged, held back
        for (String owner : new String[]{"net.minecraft.world.SimpleContainer", be + "BaseContainerBlockEntity", be + "ListBackedContainer"}) {
            rgct.target(owner).method("setItem", set)
                    .redirectVoid(Rgct.call(owner, "setChanged", "()V"), (Object container) -> Spouts.changed(container));
        }
        // AbstractFurnaceBlockEntityMixin, ChiseledBookShelfBlockEntityMixin, JukeboxBlockEntityMixin: at the head, set plainly
        rgct.target(be + "AbstractFurnaceBlockEntity").method("setItem", set)
                .interceptHead(ctx -> {
                    if (Quirks.furnaceSet(ctx.self(), (Integer) ctx.arg(0), ctx.arg(1))) {
                        ctx.cancel();
                    }
                });
        rgct.target(be + "ChiseledBookShelfBlockEntity").method("setItem", set)
                .interceptHead(ctx -> {
                    if (Quirks.bookshelfSet(ctx.self(), (Integer) ctx.arg(0), ctx.arg(1))) {
                        ctx.cancel();
                    }
                });
        rgct.target(be + "JukeboxBlockEntity").method("setTheItem", "(Lnet/minecraft/world/item/ItemStack;)V")
                .interceptHead(ctx -> {
                    if (Quirks.jukeboxSet(ctx.self(), ctx.arg(0))) {
                        ctx.cancel();
                    }
                });
        // FluidMixin: the pickup sound, if the fluid's handler has one; BucketItemMixin: the emptying sound, at its store
        rgct.target("net.minecraft.world.level.material.Fluid").method("getPickupSound", "()Ljava/util/Optional;")
                .interceptHead(ctx -> {
                    Object sound = Spouts.pickupSound(ctx.self());
                    if (sound != null) {
                        ctx.cancel(sound);
                    }
                });
        rgct.target("net.minecraft.world.item.BucketItem")
                .method("playEmptySound", "(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;)V")
                .interceptAfterCall(Rgct.store("soundEvent", "Lnet/minecraft/sounds/SoundEvent;"),
                        ctx -> ctx.setLocal("soundEvent", Spouts.emptySound(ctx.self(), ctx.local("soundEvent"))));
        // HopperBlockEntityMixin: with no container found, the storage there
        String container = "Lnet/minecraft/world/Container;";
        rgct.target(be + "HopperBlockEntity")
                .method("ejectItems", "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;L" + (be + "HopperBlockEntity").replace('.', '/') + ";)Z")
                .interceptAfterCall(Rgct.store("container", container), ctx -> {
                    if (ctx.local("container") == null) {
                        Boolean moved = Spouts.hopperOut(ctx.arg(0), ctx.arg(1), ctx.arg(2));
                        if (moved != null) {
                            ctx.cancel(moved);
                        }
                    }
                })
                .and()
                .method("suckInItems", "(Lnet/minecraft/world/level/Level;L" + (be + "Hopper").replace('.', '/') + ";)Z")
                .interceptAfterCall(Rgct.store("container", container), ctx -> {
                    if (ctx.local("container") == null) {
                        Boolean moved = Spouts.hopperIn(ctx.arg(0), ctx.arg(1));
                        if (moved != null) {
                            ctx.cancel(moved);
                        }
                    }
                });
        // CrafterBlockMixin: at each isEmpty, what's left goes into the storage there, if no container is
        rgct.target("net.minecraft.world.level.block.CrafterBlock")
                .method("dispenseItem", "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;L" + (be + "CrafterBlockEntity").replace('.', '/')
                        + ";Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/item/crafting/RecipeHolder;)V")
                .interceptCall(Rgct.call("net.minecraft.world.item.ItemStack", "isEmpty", "()Z"),
                        ctx -> Spouts.crafter(ctx.arg(0), ctx.arg(1), ctx.arg(3), ctx.local("direction"), ctx.local("into"), ctx.local("remaining")));
        dispensers(rgct);
        done.add("transfer (containers, hoppers, droppers, crafters, fluid sounds)");
    }

    /** DropperBlockMixin, as Fabric had it while droppers dispensed by themselves (26.3): the storage before it, when no container is. */
    static void dispensers(Rgct rgct) {
        rgct.target("net.minecraft.world.level.block.DropperBlock")
                .method("dispenseFrom", "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)V")
                .interceptAfterCall(Rgct.store("into", "Lnet/minecraft/world/Container;"), ctx -> {
                    if (Spouts.dropper(ctx.arg(0), ctx.arg(2), ctx.local("blockEntity"), (Integer) ctx.local("slot"),
                            ctx.local("direction"), ctx.local("into"))) {
                        ctx.cancel();
                    }
                });
    }

    private static void lifecycle(Rgct rgct, Pattern p, List<String> done) {
        String c = "event/lifecycle/v1/ServerLifecycleEvents";
        boolean any = false;
        if (p.names(c, "SERVER_STARTING")) {
            rgct.target(SERVER).method("runServer", "()V")
                    .interceptCall(Rgct.call(SERVER, "initServer", "()Z"),
                            ctx -> ServerLifecycleEvents.SERVER_STARTING.invoker().onServerStarting((MinecraftServer) ctx.self()));
            any = true;
        }
        // Fabric's entity lookups check, once the server has started, that entities registered to find themselves do
        if (p.names(c, "SERVER_STARTED") || p.names("lookup/v1/entity/EntityApiLookup")) {
            // as Fabric: once initServer is done (a dedicated server's "Done" said), before the status is first built
            rgct.target(SERVER).method("runServer", "()V")
                    .interceptCall(Rgct.call(SERVER, "buildServerStatus", "()Lnet/minecraft/network/protocol/status/ServerStatus;"), 0,
                            ctx -> ServerLifecycleEvents.SERVER_STARTED.invoker().onServerStarted((MinecraftServer) ctx.self()));
            any = true;
        }
        if (p.names(c, "SERVER_STOPPING")) {
            rgct.target(SERVER).method("stopServer", "()V")
                    .atHead(self -> ServerLifecycleEvents.SERVER_STOPPING.invoker().onServerStopping((MinecraftServer) self));
            any = true;
        }
        if (p.names(c, "SERVER_STOPPED")) {
            rgct.target(SERVER).method("stopServer", "()V")
                    .atReturn(self -> ServerLifecycleEvents.SERVER_STOPPED.invoker().onServerStopped((MinecraftServer) self));
            any = true;
        }
        if (any) {
            done.add("server lifecycle");
        }
        String e = "event/lifecycle/v1/ServerEntityEvents";
        if (p.names(e, "ENTITY_LOAD")) {
            rgct.target("net.minecraft.server.level.ServerLevel$EntityCallbacks")
                    .method("onTrackingStart", "(Lnet/minecraft/world/entity/Entity;)V")
                    .interceptReturn(ctx -> {
                        Entity entity = (Entity) ctx.arg(0);
                        ServerEntityEvents.ENTITY_LOAD.invoker().onLoad(entity, (ServerLevel) entity.level());
                    });
        }
        if (p.names(e, "ENTITY_UNLOAD")) {
            rgct.target("net.minecraft.server.level.ServerLevel$EntityCallbacks")
                    .method("onTrackingEnd", "(Lnet/minecraft/world/entity/Entity;)V")
                    .interceptHead(ctx -> {
                        Entity entity = (Entity) ctx.arg(0);
                        ServerEntityEvents.ENTITY_UNLOAD.invoker().onUnload(entity, (ServerLevel) entity.level());
                    });
        }
        if (p.names(e, "ENTITY_LOAD") || p.names(e, "ENTITY_UNLOAD")) {
            done.add("server entities");
        }
    }

    private static void ticks(Rgct rgct, Pattern p, boolean client, List<String> done) {
        String s = "event/lifecycle/v1/ServerTickEvents";
        String tick = "(Ljava/util/function/BooleanSupplier;)V";
        boolean any = false;
        // as Fabric: a tick is one where the server ticks its children (tickCount already counted);
        // a server paused while empty returns before that, and neither event fires
        Rgct.Call children = Rgct.call(SERVER, "tickChildren", tick);
        if (p.names(s, "START_SERVER_TICK")) {
            rgct.target(SERVER).method("tickServer", tick)
                    .interceptCall(children, ctx -> ServerTickEvents.START_SERVER_TICK.invoker().onStartTick((MinecraftServer) ctx.self()));
            any = true;
        }
        if (p.names(s, "END_SERVER_TICK")) {
            rgct.target(SERVER).method("tickServer", tick)
                    .interceptCall(children, ctx -> Selvage.serverTicking = true)
                    .atReturn(self -> {
                        if (Selvage.serverTicking) {
                            Selvage.serverTicking = false;
                            ServerTickEvents.END_SERVER_TICK.invoker().onEndTick((MinecraftServer) self);
                        }
                    });
            any = true;
        }
        if (p.names(s, "START_LEVEL_TICK")) {
            rgct.target(SERVER_LEVEL).method("tick", tick)
                    .atHead(self -> ServerTickEvents.START_LEVEL_TICK.invoker().onStartTick((ServerLevel) self));
            any = true;
        }
        if (p.names(s, "END_LEVEL_TICK")) {
            rgct.target(SERVER_LEVEL).method("tick", tick)
                    .atReturn(self -> ServerTickEvents.END_LEVEL_TICK.invoker().onEndTick((ServerLevel) self));
            any = true;
        }
        String c = "client/event/lifecycle/v1/ClientTickEvents";
        if (client) {
            if (p.names(c, "START_CLIENT_TICK")) {
                rgct.target("net.minecraft.client.Minecraft").method("tick", "()V")
                        .atHead(self -> ClientTickEvents.START_CLIENT_TICK.invoker().onStartTick((Minecraft) self));
                any = true;
            }
            if (p.names(c, "END_CLIENT_TICK")) {
                rgct.target("net.minecraft.client.Minecraft").method("tick", "()V")
                        .atReturn(self -> ClientTickEvents.END_CLIENT_TICK.invoker().onEndTick((Minecraft) self));
                any = true;
            }
            if (p.names(c, "START_LEVEL_TICK")) {
                // as Fabric: before the entities tick, which the game does before the level's own tick
                rgct.target("net.minecraft.client.multiplayer.ClientLevel").method("tickEntities", "()V")
                        .atHead(self -> ClientTickEvents.START_LEVEL_TICK.invoker().onStartTick((ClientLevel) self));
                any = true;
            }
            if (p.names(c, "END_LEVEL_TICK")) {
                rgct.target("net.minecraft.client.multiplayer.ClientLevel").method("tick", tick)
                        .atReturn(self -> ClientTickEvents.END_LEVEL_TICK.invoker().onEndTick((ClientLevel) self));
                any = true;
            }
        }
        if (any) {
            done.add("ticks");
        }
    }

    private static final String PLAYER_LIST = "net.minecraft.server.players.PlayerList";
    private static final String SERVER_PLAYER_D = "Lnet/minecraft/server/level/ServerPlayer;";
    private static final String CHUNK_CACHE = "net.minecraft.client.multiplayer.ClientChunkCache";
    private static final String LEVEL_CHUNK = "net.minecraft.world.level.chunk.LevelChunk";

    /**
     * The rest of Fabric API's lifecycle events (since 0.11): datapack reloads and syncs, saves,
     * tags, players joining, leaving, respawning and dying, entities let in, equipment, and the
     * client's entities and chunks; each where Fabric's mixins fire it.
     */
    private static void selvage(Rgct rgct, Pattern p, boolean client, List<String> done) {
        String c = "event/lifecycle/v1/ServerLifecycleEvents";
        List<String> did = new ArrayList<>();
        if (p.names(c, "START_DATA_PACK_RELOAD")) {
            rgct.target(SERVER).method("reloadResources", "(Ljava/util/Collection;)Ljava/util/concurrent/CompletableFuture;")
                    .atHead(server -> Selvage.startReload(server));
            did.add("reloads");
        }
        if (p.names(c, "END_DATA_PACK_RELOAD")) {
            rgct.target(SERVER).method("reloadResources", "(Ljava/util/Collection;)Ljava/util/concurrent/CompletableFuture;")
                    .interceptReturn(ctx -> ctx.setReturnValue(Selvage.endReload(ctx.self(), ctx.returnValue())));
            if (!did.contains("reloads")) {
                did.add("reloads");
            }
        }
        if (p.names(c, "BEFORE_SAVE")) {
            rgct.target(SERVER).method("saveAllChunks", "(ZZZ)Z")
                    .interceptHead(ctx -> Selvage.beforeSave(ctx.self(), ctx.arg(1), ctx.arg(2)));
        }
        if (p.names(c, "AFTER_SAVE")) {
            rgct.target(SERVER).method("saveAllChunks", "(ZZZ)Z")
                    .interceptReturn(ctx -> Selvage.afterSave(ctx.self(), ctx.arg(1), ctx.arg(2)));
        }
        if (p.names(c, "BEFORE_SAVE") || p.names(c, "AFTER_SAVE")) {
            did.add("saves");
        }
        if (p.names(c, "SYNC_DATA_PACK_CONTENTS")) {
            rgct.target(PLAYER_LIST).method("placeNewPlayer", "(Lnet/minecraft/network/Connection;" + SERVER_PLAYER_D
                            + "Lnet/minecraft/server/network/CommonListenerCookie;)V")
                    .interceptCall(Rgct.construct("net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket",
                                    "(Ljava/util/Map;Lnet/minecraft/world/item/crafting/SelectableRecipe$SingleInputSet;)V"),
                            ctx -> Selvage.synced(ctx.arg(1), true));
            rgct.target(PLAYER_LIST).method("reloadResources", "()V")
                    .interceptCall(Rgct.construct("net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket", "(Ljava/util/Map;)V"),
                            ctx -> Selvage.syncedAll(ctx.self()));
            did.add("datapack syncs");
        }
        if (p.names("event/lifecycle/v1/CommonLifecycleEvents", "TAGS_LOADED")) {
            String rsr = "net.minecraft.server.ReloadableServerResources";
            rgct.target(rsr).method("<init>")
                    .interceptReturn(ctx -> Selvage.resources(ctx.self(), ctx.arg(0)));
            rgct.target(rsr).method("updateComponentsAndStaticRegistryTags", "()V")
                    .atReturn(resources -> Selvage.serverTags(resources));
            if (client) {
                rgct.target("net.minecraft.client.multiplayer.ClientPacketListener")
                        .method("handleUpdateTags", "(Lnet/minecraft/network/protocol/common/ClientboundUpdateTagsPacket;)V")
                        .interceptCall(Rgct.call("net.minecraft.world.item.CreativeModeTabs", "searchTab", "()Lnet/minecraft/world/item/CreativeModeTab;"),
                                ctx -> Selvage.clientTags(((net.minecraft.client.multiplayer.ClientPacketListener) ctx.self()).registryAccess()));
                rgct.target("net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl")
                        .method("handleConfigurationFinished", "(Lnet/minecraft/network/protocol/configuration/ClientboundFinishConfigurationPacket;)V")
                        .interceptCall(Rgct.call("net.minecraft.network.Connection", "setupInboundProtocol",
                                        "(Lnet/minecraft/network/ProtocolInfo;Lnet/minecraft/network/PacketListener;)V"),
                                ctx -> Selvage.clientTags(ctx.local("registries")));
            }
            did.add("tags loaded");
        }
        String pe = "entity/event/v1/ServerPlayerEvents";
        if (p.names(pe, "JOIN")) {
            rgct.target(PLAYER_LIST).method("placeNewPlayer", "(Lnet/minecraft/network/Connection;" + SERVER_PLAYER_D
                            + "Lnet/minecraft/server/network/CommonListenerCookie;)V")
                    .interceptReturn(ctx -> Selvage.joined(ctx.arg(1)));
        }
        if (p.names(pe, "LEAVE")) {
            rgct.target(PLAYER_LIST).method("remove", "(" + SERVER_PLAYER_D + ")V")
                    .interceptHead(ctx -> Selvage.leaving(ctx.arg(0)));
        }
        if (p.names(pe, "AFTER_RESPAWN")) {
            rgct.target(PLAYER_LIST).method("respawn", "(" + SERVER_PLAYER_D + "ZLnet/minecraft/world/entity/Entity$RemovalReason;)" + SERVER_PLAYER_D)
                    .interceptReturn(ctx -> Selvage.respawned(ctx.arg(0), ctx.returnValue(), ctx.arg(1)));
        }
        if (p.names(pe, "ALLOW_DEATH")) {
            // Fabric's redirect of the second isDeadOrDying(): the one after the damage is taken,
            // where the method's tookFullDamage is already in scope (the first, at the head, isn't asked)
            rgct.target("net.minecraft.world.entity.LivingEntity")
                    .method("hurtServer", "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z")
                    .modifyResult(Rgct.call("net.minecraft.world.entity.LivingEntity", "isDeadOrDying", "()Z"),
                            (Boolean dying, io.github.hronosin.miracle.rgct.Here here) -> afterDamage(here)
                                    ? Selvage.dying(here.self(), dying, here.local("source"), here.local("damage"))
                                    : dying);
        }
        if (p.names(pe, "JOIN") || p.names(pe, "LEAVE") || p.names(pe, "AFTER_RESPAWN") || p.names(pe, "ALLOW_DEATH")) {
            did.add("players' lives");
        }
        String e = "event/lifecycle/v1/ServerEntityEvents";
        String data = "event/lifecycle/v1/EntityLoadData";
        if (p.names(e, "ALLOW_LOAD") || p.names(data) || p.calls("spawnReason") || p.calls("isLoadedFromDisk")) {
            rgct.target("net.minecraft.world.entity.EntityType")
                    .method("create", "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/EntitySpawnRequest;)Lnet/minecraft/world/entity/Entity;")
                    .interceptReturn(ctx -> Selvage.made(ctx.returnValue(),
                            ((net.minecraft.world.entity.EntitySpawnRequest) ctx.arg(1)).reason()));
            rgct.target("net.minecraft.world.level.entity.PersistentEntitySectionManager")
                    .method("addEntity", "(Lnet/minecraft/world/level/entity/EntityAccess;Z)Z")
                    .interceptHead(ctx -> {
                        Selvage.adding(ctx.arg(0), (Boolean) ctx.arg(1));
                        if (p.names(e, "ALLOW_LOAD") && !Selvage.allowLoad(ctx.arg(0), (Boolean) ctx.arg(1))) {
                            ctx.cancel(false);
                        }
                    });
            did.add("entities let in");
        }
        if (p.names(e, "EQUIPMENT_CHANGE")) {
            // the slot isn't a named local there: it's what's put
            rgct.target("net.minecraft.world.entity.LivingEntity").method("collectEquipmentChanges", "(Ljava/util/Map;)Ljava/util/Map;")
                    .modifyArg(Rgct.call("java.util.Map", "put", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"), 0,
                            (Object slot, io.github.hronosin.miracle.rgct.Here here) -> {
                                Selvage.equipment(here.self(), slot, here.local("previous"), here.local("current"));
                                return slot;
                            });
            did.add("equipment changes");
        }
        levels(rgct, p, client, did);
        if (client) {
            clientSelvage(rgct, p, did);
        }
        if (!did.isEmpty()) {
            done.add(String.join(", ", did));
        }
    }

    private static boolean afterDamage(io.github.hronosin.miracle.rgct.Here here) {
        for (String l : here.localNames()) {
            if (l.startsWith("tookFullDamage:")) {
                return true;
            }
        }
        return false;
    }

    /**
     * A server's levels, chunks and block entities (since 0.12), and the client's level and block
     * entities. Fabric's own listeners ride on some of these (which chunks are loaded; block
     * entities and entities going with their chunk or level), so a mod naming one gets the hooks
     * those need too.
     */
    private static void levels(Rgct rgct, Pattern p, boolean client, List<String> did) {
        String le = "event/lifecycle/v1/ServerLevelEvents";
        String ce = "event/lifecycle/v1/ServerChunkEvents";
        // a BlockApiCache forgets what it found when a block entity comes or goes, as Fabric's does
        boolean caches = p.names("lookup/v1/block/BlockApiCache");
        boolean blockEntities = p.names("event/lifecycle/v1/ServerBlockEntityEvents") || caches
                || client && p.names("client/event/lifecycle/v1/ClientBlockEntityEvents");
        boolean chunks = p.names(ce) || p.names("event/lifecycle/v1/ServerBlockEntityEvents") || caches;
        boolean statuses = p.names(ce, "FULL_CHUNK_STATUS_CHANGE");
        if (p.names(le) || chunks || p.names("event/lifecycle/v1/ServerEntityEvents", "ENTITY_UNLOAD")) {
            rgct.target(SERVER).method("createLevels", "()V")
                    .wrap(Rgct.call("java.util.Map", "put", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"),
                            (Object map, Object key, Object level, Redirect.Call3<Object, Object, Object, Object> put) -> {
                                Object was = put.call(map, key, level);
                                Selvage.levelMade(level);
                                return was;
                            });
            rgct.target(SERVER).method("stopServer", "()V")
                    .interceptCall(Rgct.call("net.minecraft.server.level.ServerLevel", "close", "()V"),
                            ctx -> Selvage.levelClosing(ctx.self(), ctx.local("level")));
            did.add("levels");
        }
        if (chunks) {
            rgct.target("net.minecraft.world.level.chunk.status.ChunkStatusTasks")
                    .method("lambda$full$0", "(Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/world/level/chunk/status/WorldGenContext;"
                            + "Lnet/minecraft/server/level/GenerationChunkHolder;)Lnet/minecraft/world/level/chunk/ChunkAccess;")
                    .interceptReturn(ctx -> Selvage.chunkWhole(ctx.arg(0), ctx.arg(1), ctx.arg(2), ctx.returnValue(), statuses));
            rgct.target("net.minecraft.server.level.ChunkMap")
                    .method("lambda$scheduleUnload$0", "(Lnet/minecraft/server/level/ChunkHolder;Ljava/util/concurrent/CompletableFuture;J)V")
                    .interceptCall(Rgct.call("net.minecraft.server.level.ChunkMap", "save", "(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z"),
                            ctx -> Selvage.chunkLetGo(ctx.local("chunk")));
            did.add("chunks");
        }
        if (statuses) {
            String holder = "net.minecraft.server.level.ChunkHolder";
            Rgct.Call depends = Rgct.call(holder, "addSaveDependency", "(Ljava/util/concurrent/CompletableFuture;)V");
            for (int n = 0; n < 3; n++) {
                int to = n + 1;   // full, block ticking, entity ticking, as updateFutures schedules them
                rgct.target(holder).method("updateFutures", "(Lnet/minecraft/server/level/ChunkMap;Ljava/util/concurrent/Executor;)V")
                        .interceptAfterCall(depends, n, ctx -> Selvage.promoted(ctx.self(), to));
            }
            rgct.target(holder).method("updateFutures", "(Lnet/minecraft/server/level/ChunkMap;Ljava/util/concurrent/Executor;)V")
                    .interceptCall(Rgct.call(holder, "demoteFullChunk", "(Lnet/minecraft/server/level/ChunkMap;Lnet/minecraft/server/level/FullChunkStatus;)V"),
                            ctx -> Selvage.demoted(ctx.self(), ctx.local("oldFullStatus"), ctx.local("newFullStatus")));
            did.add("chunk statuses");
        }
        if (blockEntities) {
            String be = "net.minecraft.world.level.block.entity.BlockEntity";
            Rgct.Call removed = Rgct.call(be, "setRemoved", "()V");
            rgct.target(LEVEL_CHUNK).method("setBlockEntity", "(Lnet/minecraft/world/level/block/entity/BlockEntity;)V")
                    .modifyResult(Rgct.call("java.util.Map", "put", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"),
                            (Object was, io.github.hronosin.miracle.rgct.Here here) -> {
                                Selvage.blockEntitySet(here.self(), here.arg(0), was);
                                return was;
                            })
                    .interceptAfterCall(removed, ctx -> Selvage.blockEntityGone(
                            ((net.minecraft.world.level.chunk.LevelChunk) ctx.self()).getLevel(), ctx.local("previousEntry")));
            // the second remove: a block entity found removed (the first takes a pending tag, not a block entity)
            rgct.target(LEVEL_CHUNK).method("getBlockEntity", "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/chunk/LevelChunk$EntityCreationType;)"
                            + "Lnet/minecraft/world/level/block/entity/BlockEntity;")
                    .modifyResult(Rgct.call("java.util.Map", "remove", "(Ljava/lang/Object;)Ljava/lang/Object;"),
                            (Object gone, io.github.hronosin.miracle.rgct.Here here) -> {
                                Selvage.blockEntityGone(((net.minecraft.world.level.chunk.LevelChunk) here.self()).getLevel(), gone);
                                return gone;
                            });
            rgct.target(LEVEL_CHUNK).method("removeBlockEntity", "(Lnet/minecraft/core/BlockPos;)V")
                    .interceptCall(removed, ctx -> Selvage.blockEntityGone(
                            ((net.minecraft.world.level.chunk.LevelChunk) ctx.self()).getLevel(), ctx.local("removeThis")));
            did.add("block entities");
        }
        if (client && p.names("client/event/lifecycle/v1/ClientLevelEvents", "AFTER_CLIENT_LEVEL_CHANGE")) {
            rgct.target("net.minecraft.client.Minecraft").method("updateLevelInEngines", "(Lnet/minecraft/client/multiplayer/ClientLevel;Z)V")
                    .interceptReturn(ctx -> Selvage.levelChanged(ctx.arg(0)));
            did.add("client levels");
        }
    }

    private static void clientSelvage(Rgct rgct, Pattern p, List<String> did) {
        String ce = "client/event/lifecycle/v1/ClientEntityEvents";
        String callbacks = "net.minecraft.client.multiplayer.ClientLevel$EntityCallbacks";
        if (p.names(ce, "ENTITY_LOAD")) {
            rgct.target(callbacks).method("onTrackingStart", "(Lnet/minecraft/world/entity/Entity;)V")
                    .interceptReturn(ctx -> Selvage.clientLoad(ctx.arg(0)));
        }
        boolean blockEntities = p.names("client/event/lifecycle/v1/ClientBlockEntityEvents");
        if (p.names(ce, "ENTITY_UNLOAD")) {
            rgct.target(callbacks).method("onTrackingEnd", "(Lnet/minecraft/world/entity/Entity;)V")
                    .interceptHead(ctx -> Selvage.clientUnload(ctx.arg(0)));
        }
        if (p.names(ce, "ENTITY_UNLOAD") || blockEntities) {
            // a new level (joining, another dimension) or none: the old one's entities all go
            rgct.target("net.minecraft.client.multiplayer.ClientLevel").method("<init>")
                    .interceptHead(ctx -> Selvage.levelGoing(ctx.arg(0)));
            rgct.target("net.minecraft.client.multiplayer.ClientPacketListener").method("clearLevel", "()V")
                    .atHead(listener -> Selvage.levelGoing(listener));
        }
        if (p.names(ce, "ENTITY_LOAD") || p.names(ce, "ENTITY_UNLOAD")) {
            did.add("client entities");
        }
        String ch = "client/event/lifecycle/v1/ClientChunkEvents";
        String fill = "(IILnet/minecraft/network/protocol/game/ClientboundLevelChunkPacketData;)Lnet/minecraft/world/level/chunk/LevelChunk;";
        if (p.names(ch, "CHUNK_LOAD") || blockEntities) {
            rgct.target(CHUNK_CACHE).method("replaceWithPacketData", fill)
                    .interceptReturn(ctx -> {
                        if (ctx.returnValue() != null) {
                            Selvage.chunkLoaded(ctx.returnValue());
                        }
                    });
        }
        if (p.names(ch, "CHUNK_UNLOAD") || blockEntities) {
            rgct.target(CHUNK_CACHE).method("replaceWithPacketData", fill)
                    .interceptCall(Rgct.construct(LEVEL_CHUNK, "(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/ChunkPos;)V"),
                            ctx -> Selvage.chunkUnloaded(ctx.local("chunk")));
            rgct.target(CHUNK_CACHE).method("drop", "(Lnet/minecraft/world/level/ChunkPos;)V")
                    .interceptCall(Rgct.call(CHUNK_CACHE + "$Storage", "drop", "(ILnet/minecraft/world/level/chunk/LevelChunk;)V"),
                            ctx -> Selvage.chunkUnloaded(ctx.local("currentChunk")));
            rgct.target(CHUNK_CACHE).method("updateViewRadius", "(I)V")
                    .modifyResult(Rgct.call(CHUNK_CACHE + "$Storage", "inRange", "(II)Z"),
                            (Boolean in, io.github.hronosin.miracle.rgct.Here here) -> {
                                if (!in) {
                                    Selvage.chunkUnloaded(here.local("chunk"));
                                }
                                return in;
                            });
        }
        if (p.names(ch, "CHUNK_LOAD") || p.names(ch, "CHUNK_UNLOAD") || blockEntities) {
            did.add("client chunks");
        }
    }

    private static void players(Rgct rgct, Pattern p, boolean client, List<String> done) {
        if (p.names("entity/event/v1/ServerPlayerEvents", "COPY_FROM")) {
            rgct.target("net.minecraft.server.level.ServerPlayer")
                    .method("restoreFrom", "(Lnet/minecraft/server/level/ServerPlayer;Z)V")
                    .interceptReturn(ctx -> ServerPlayerEvents.COPY_FROM.invoker().copyFromPlayer(
                            (ServerPlayer) ctx.arg(0), (ServerPlayer) ctx.self(), (Boolean) ctx.arg(1)));
            done.add("players copied");
        }
        if (p.names("event/player/AttackBlockCallback") || p.names("block/BlockAttackInteractionAware")) {
            rgct.target(GAME_MODE)
                    .method("handleBlockBreakAction", "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/network/protocol/game/"
                            + "ServerboundPlayerActionPacket$Action;Lnet/minecraft/core/Direction;II)V")
                    .interceptHead(ctx -> {
                        if (Hands.attackOnServer(ctx.self(), ctx.arg(1), ctx.arg(0), ctx.arg(2))) {
                            ctx.cancel();
                        }
                    });
            if (client) {
                // as Fabric: where the game first asks for the abilities, its own refusals said (and in creative, each tick held)
                Rgct.Call abilities = Rgct.call("net.minecraft.client.player.LocalPlayer", "getAbilities", "()Lnet/minecraft/world/entity/player/Abilities;");
                for (String m : new String[]{"startDestroyBlock", "continueDestroyBlock"}) {
                    boolean continuing = m.startsWith("continue");
                    rgct.target(MP_GAME_MODE).method(m, "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z")
                            .interceptCall(abilities, 0, ctx -> {
                                Boolean r = Grips.Client.attackBlock(ctx.self(), ctx.arg(0), ctx.arg(1), continuing);
                                if (r != null) {
                                    ctx.cancel(r);
                                }
                            });
                }
            }
            done.add("block attacks");
        }
        String b = "event/player/PlayerBlockBreakEvents";
        if (p.names(b, "BEFORE") || p.names(b, "AFTER") || p.names(b, "CANCELED")) {
            String block = "net.minecraft.world.level.block.Block";
            String bs = "Lnet/minecraft/world/level/block/state/BlockState;";
            // as Fabric: before playerWillDestroy (the game's refusals said), after it at destroy (the block removed)
            rgct.target(GAME_MODE).method("destroyBlock", "(Lnet/minecraft/core/BlockPos;)Z")
                    .interceptCall(Rgct.call(block, "playerWillDestroy", "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;"
                            + bs + "Lnet/minecraft/world/entity/player/Player;)" + bs), ctx -> {
                        if (!Hands.beforeBreak(ctx.self(), ctx.arg(0))) {
                            ctx.cancel(false);
                        }
                    })
                    .interceptCall(Rgct.call(block, "destroy", "(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;" + bs + ")V"),
                            ctx -> Hands.afterBreak(ctx.self(), ctx.arg(0), true))
                    .interceptReturn(ctx -> Hands.afterBreak(ctx.self(), ctx.arg(0), false));
            done.add("block breaking");
        }
    }

    private static final String PLAYER_D = "Lnet/minecraft/world/entity/player/Player;";
    private static final String LEVEL_D = "Lnet/minecraft/world/level/Level;";
    private static final String HAND_D = "Lnet/minecraft/world/InteractionHand;";
    private static final String RESULT_D = "Lnet/minecraft/world/InteractionResult;";
    private static final String STACK_D = "Lnet/minecraft/world/item/ItemStack;";
    private static final String BHR_D = "Lnet/minecraft/world/phys/BlockHitResult;";
    private static final String GAME_LISTENER = "net.minecraft.server.network.ServerGamePacketListenerImpl";

    /**
     * Fabric's interaction events (the module whole but for block attacks and breaks, in
     * {@link #players}): where Fabric's mixins fire them, each only when a mod names it.
     */
    private static void interactions(Rgct rgct, Pattern p, boolean client, List<String> done) {
        String ev = "event/player/";
        if (p.names(ev + "UseBlockCallback")) {
            rgct.target(GAME_MODE).method("useItemOn", "(" + SERVER_PLAYER_D + LEVEL_D + STACK_D + HAND_D + BHR_D + ")" + RESULT_D)
                    .interceptHead(ctx -> {
                        Object r = Grips.useBlock(ctx.arg(0), ctx.arg(1), ctx.arg(3), ctx.arg(4));
                        if (r != null) {
                            ctx.cancel(r);
                        }
                    });
            if (client) {
                rgct.target(MP_GAME_MODE).method("useItemOn", "(Lnet/minecraft/client/player/LocalPlayer;" + HAND_D + BHR_D + ")" + RESULT_D)
                        .interceptCall(Rgct.call(MP_GAME_MODE, "startPrediction", "(Lnet/minecraft/client/multiplayer/ClientLevel;"
                                + "Lnet/minecraft/client/multiplayer/prediction/PredictiveAction;)V"), ctx -> {
                            Object r = Grips.Client.useBlock(ctx.self(), ctx.arg(0), ctx.arg(1), ctx.arg(2));
                            if (r != null) {
                                ctx.cancel(r);
                            }
                        });
            }
            done.add("blocks used");
        }
        if (p.names(ev + "UseItemCallback")) {
            rgct.target(GAME_MODE).method("useItem", "(" + SERVER_PLAYER_D + LEVEL_D + STACK_D + HAND_D + ")" + RESULT_D)
                    .interceptHead(ctx -> {
                        Object r = Grips.useItem(ctx.arg(0), ctx.arg(1), ctx.arg(3));
                        if (r != null) {
                            ctx.cancel(r);
                        }
                    });
            if (client) {
                rgct.target(MP_GAME_MODE).method("useItem", "(" + PLAYER_D + HAND_D + ")" + RESULT_D)
                        .interceptCall(Rgct.call(MP_GAME_MODE, "ensureHasSentCarriedItem", "()V"), 0, ctx -> {
                            Object r = Grips.Client.useItem(ctx.self(), ctx.arg(0), ctx.arg(1));
                            if (r != null) {
                                ctx.cancel(r);
                            }
                        });
            }
            done.add("items used");
        }
        if (p.names(ev + "UseEntityCallback")) {
            rgct.target(GAME_LISTENER).method("handleInteract", "(Lnet/minecraft/network/protocol/game/ServerboundInteractPacket;)V")
                    .interceptCall(Rgct.call("net.minecraft.server.level.ServerPlayer", "getItemInHand", "(" + HAND_D + ")" + STACK_D), 0, ctx -> {
                        if (Grips.useEntityOnServer(ctx.self(), ctx.arg(0), ctx.local("target"))) {
                            ctx.cancel();
                        }
                    });
            if (client) {
                rgct.target("net.minecraft.client.Minecraft").method("startUseItem", "()V")
                        .interceptCall(Rgct.call(MP_GAME_MODE, "interact", "(" + PLAYER_D + "Lnet/minecraft/world/entity/Entity;"
                                + "Lnet/minecraft/world/phys/EntityHitResult;" + HAND_D + ")" + RESULT_D), ctx -> {
                            if (Grips.Client.useEntity(ctx.local("hand"), ctx.local("swingAnimation"), ctx.local("entityHit"), ctx.local("entity"))) {
                                ctx.cancel();
                            }
                        });
            }
            done.add("entities used");
        }
        if (p.names(ev + "AttackEntityCallback")) {
            rgct.target("net.minecraft.world.entity.player.Player").method("attack", "(Lnet/minecraft/world/entity/Entity;)V")
                    .interceptHead(ctx -> {
                        if (Grips.attackOnServer(ctx.self(), ctx.arg(0))) {
                            ctx.cancel();
                        }
                    });
            if (client) {
                rgct.target(MP_GAME_MODE).method("attack", "(" + PLAYER_D + "Lnet/minecraft/world/entity/Entity;)V")
                        .interceptCall(Rgct.call("net.minecraft.client.multiplayer.ClientPacketListener", "send",
                                "(Lnet/minecraft/network/protocol/Packet;)V"), 0, ctx -> {
                            if (Grips.Client.attackEntity(ctx.arg(0), ctx.arg(1))) {
                                ctx.cancel();
                            }
                        });
            }
            done.add("entities attacked");
        }
        String blockEvents = ev + "BlockEvents";
        String state = "net.minecraft.world.level.block.state.BlockBehaviour$BlockStateBase";
        if (p.names(blockEvents, "USE_ITEM_ON")) {
            rgct.target(state).method("useItemOn", "(" + STACK_D + LEVEL_D + PLAYER_D + HAND_D + BHR_D + ")" + RESULT_D)
                    .interceptHead(ctx -> {
                        Object r = Grips.blockUsedWith(ctx.self(), ctx.arg(0), ctx.arg(1), ctx.arg(2), ctx.arg(3), ctx.arg(4));
                        if (r != null) {
                            ctx.cancel(r);
                        }
                    });
            done.add("blocks used with items");
        }
        if (p.names(blockEvents, "USE_WITHOUT_ITEM")) {
            rgct.target(state).method("useWithoutItem", "(" + LEVEL_D + PLAYER_D + BHR_D + ")" + RESULT_D)
                    .interceptHead(ctx -> {
                        Object r = Grips.blockUsed(ctx.self(), ctx.arg(0), ctx.arg(1), ctx.arg(2));
                        if (r != null) {
                            ctx.cancel(r);
                        }
                    });
            done.add("blocks used without");
        }
        String itemEvents = ev + "ItemEvents";
        String stack = "net.minecraft.world.item.ItemStack";
        String item = "net.minecraft.world.item.Item";
        if (p.names(itemEvents, "USE")) {
            rgct.target(stack).method("use", "(" + LEVEL_D + PLAYER_D + HAND_D + ")" + RESULT_D)
                    .wrap(Rgct.call(item, "use", "(" + LEVEL_D + PLAYER_D + HAND_D + ")" + RESULT_D),
                            (Object i, Object level, Object player, Object hand, Redirect.Call4<Object, Object, Object, Object, Object> original) -> {
                                Object r = Grips.itemUsed(level, player, hand);
                                if (r != null) {          // not ?: : the 26.4 bake types that join as InteractionResult, and Java would load it to check
                                    return r;
                                }
                                return original.call(i, level, player, hand);
                            });
            done.add("items used (theirs)");
        }
        if (p.names(itemEvents, "USE_ON")) {
            rgct.target(stack).method("useOn", "(Lnet/minecraft/world/item/context/UseOnContext;)" + RESULT_D)
                    .wrap(Rgct.call(item, "useOn", "(Lnet/minecraft/world/item/context/UseOnContext;)" + RESULT_D),
                            (Object i, Object context, Redirect.Call2<Object, Object, Object> original) -> {
                                Object r = Grips.itemUsedOn(context);
                                if (r != null) {          // not ?: : the 26.4 bake types that join as InteractionResult, and Java would load it to check
                                    return r;
                                }
                                return original.call(i, context);
                            });
            done.add("items used on (theirs)");
        }
        String pick = ev + "PlayerPickItemEvents";
        if (p.names(pick, "BLOCK")) {
            rgct.target(GAME_LISTENER).method("handlePickItemFromBlock", "(Lnet/minecraft/network/protocol/game/ServerboundPickItemFromBlockPacket;)V")
                    .wrap(Rgct.call("net.minecraft.world.level.block.state.BlockState", "getCloneItemStack",
                                    "(Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Z)" + STACK_D),
                            (Object st, Object level, Object pos, Object data, Redirect.Call4<Object, Object, Object, Object, Object> original) -> {
                                Here here = original.here();
                                return Grips.pickBlock(here.self(), here.arg(0), st, () -> original.call(st, level, pos, data));
                            });
            done.add("blocks picked");
        }
        if (p.names(pick, "ENTITY")) {
            rgct.target(GAME_LISTENER).method("handlePickItemFromEntity", "(Lnet/minecraft/network/protocol/game/ServerboundPickItemFromEntityPacket;)V")
                    .wrap(Rgct.call("net.minecraft.world.entity.Entity", "getPickResult", "()" + STACK_D),
                            (Object entity, Redirect.Call1<Object, Object> original) -> {
                                Here here = original.here();
                                return Grips.pickEntity(here.self(), here.arg(0), entity, () -> original.call(entity));
                            });
            done.add("entities picked");
        }
        if (p.names("entity/FakePlayer")) {
            String adv = "net.minecraft.server.PlayerAdvancements";
            rgct.target(adv).method("setPlayer", "(" + SERVER_PLAYER_D + ")V")
                    .interceptHead(ctx -> {
                        if (Grips.keepsOwner(ctx.arg(0))) {
                            ctx.cancel();
                        }
                    });
            rgct.target(adv).method("award", "(Lnet/minecraft/advancements/AdvancementHolder;Ljava/lang/String;)Z")
                    .interceptHead(ctx -> {
                        if (Grips.fakeAward(ctx.self())) {
                            ctx.cancel(false);
                        }
                    });
            rgct.target("net.minecraft.server.level.ServerPlayer")
                    .method("calculateGameModeForNewPlayer", "(Lnet/minecraft/world/level/GameType;)Lnet/minecraft/world/level/GameType;")
                    .interceptHead(ctx -> {
                        Object survival = Grips.fakeGameMode(ctx.self());
                        if (survival != null) {
                            ctx.cancel(survival);
                        }
                    });
            done.add("fake players");
        }
        if (!client) {
            return;
        }
        String cp = "event/client/player/";
        if (p.names(cp + "ClientPreAttackCallback")) {
            String mc = "net.minecraft.client.Minecraft";
            rgct.target(mc).method("handleKeybinds", "()V")
                    .interceptCall(Rgct.call("net.minecraft.client.player.LocalPlayer", "isUsingItem", "()Z"), 0,
                            ctx -> Grips.Client.preAttack(ctx.self()));
            rgct.target(mc).method("startAttack", "()Z")
                    .interceptHead(ctx -> {
                        if (Grips.Client.attackStopped()) {
                            ctx.cancel(false);
                        }
                    });
            rgct.target(mc).method("continueAttack", "(Z)V")
                    .interceptHead(ctx -> {
                        if (Grips.Client.breakingStopped(ctx.self())) {
                            ctx.cancel();
                        }
                    });
            done.add("attacks asked first");
        }
        if (p.names(cp + "ClientPlayerBlockBreakEvents")) {
            rgct.target(MP_GAME_MODE).method("destroyBlock", "(Lnet/minecraft/core/BlockPos;)Z")
                    .interceptCall(Rgct.call("net.minecraft.world.level.block.Block", "destroy", "(Lnet/minecraft/world/level/LevelAccessor;"
                                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V"),
                            ctx -> Grips.Client.blockBroken(ctx.arg(0), ctx.local("oldState")));
            done.add("blocks broken (client)");
        }
        if (p.names(cp + "ClientHotbarScrollEvents")) {
            rgct.target("net.minecraft.client.MouseHandler").method("onScroll", "(JDD)V")
                    .wrapVoid(Rgct.call("net.minecraft.world.entity.player.Inventory", "setSelectedSlot", "(I)V"),
                            (Object inventory, Integer slot, Redirect.Do2<Object, Integer> original) -> {
                                Here here = original.here();
                                Grips.Client.scroll(inventory, slot, here.local("scaledXOffset"), here.local("scaledYOffset"),
                                        s -> original.call(inventory, s));
                            });
            done.add("hotbar scrolls");
        }
    }

    private static void networking(Rgct rgct, Pattern p, boolean client, List<String> done) {
        boolean payloads = p.names("networking/v1/PayloadTypeRegistry") || p.names("networking/v1/ServerPlayNetworking")
                || p.names("client/networking/v1/ClientPlayNetworking") || p.impl("networking/PayloadTypeRegistryImpl");
        boolean serverJoin = payloads || p.names("networking/v1/ServerPlayConnectionEvents", "JOIN")
                || p.names("networking/v1/ServerPlayConnectionEvents", "INIT");
        boolean clientJoin = payloads || p.names("client/networking/v1/ClientPlayConnectionEvents", "JOIN")
                || p.names("client/networking/v1/ClientPlayConnectionEvents", "INIT");
        if (payloads) {
            rgct.target("net.minecraft.network.protocol.common.custom.CustomPacketPayload$1")
                    .method("findCodec", "(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/network/codec/StreamCodec;")
                    .interceptHead(ctx -> {
                        Object codec = Wire.codec(ctx.arg(0));
                        if (codec != null) {
                            ctx.cancel(codec);
                        }
                    });
            rgct.target("net.minecraft.server.network.ServerGamePacketListenerImpl")
                    .method("handleCustomPayload", "(Lnet/minecraft/network/protocol/common/ServerboundCustomPayloadPacket;)V")
                    .interceptHead(ctx -> {
                        if (Wire.receivedOnServer(ctx.self(), ctx.arg(0))) {
                            ctx.cancel();
                        }
                    });
            if (client) {
                rgct.target("net.minecraft.client.multiplayer.ClientPacketListener")
                        .method("handleCustomPayload", "(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V")
                        .interceptHead(ctx -> {
                            if (Wire.Client.received(ctx.self(), ctx.arg(0))) {
                                ctx.cancel();
                            }
                        });
            }
            done.add("payloads");
        }
        if (serverJoin) {
            rgct.target("net.minecraft.server.players.PlayerList")
                    .method("placeNewPlayer", "(Lnet/minecraft/network/Connection;Lnet/minecraft/server/level/ServerPlayer;"
                            + "Lnet/minecraft/server/network/CommonListenerCookie;)V")
                    .interceptCall(Rgct.construct("net.minecraft.network.protocol.game.ClientboundPlayerAbilitiesPacket",
                            "(Lnet/minecraft/world/entity/player/Abilities;)V"), ctx -> Wire.joined(ctx.arg(1)));
            rgct.target("net.minecraft.server.network.ServerGamePacketListenerImpl").method("<init>")
                    .interceptReturn(ctx -> Wire.init(ctx.self(), ctx.arg(0)));
        }
        if (p.names("networking/v1/ServerPlayConnectionEvents", "DISCONNECT")) {
            rgct.target("net.minecraft.server.network.ServerGamePacketListenerImpl")
                    .method("onDisconnect", "(Lnet/minecraft/network/DisconnectionDetails;)V")
                    .atHead(self -> Wire.left(self));
        }
        if (client && clientJoin) {
            rgct.target("net.minecraft.client.multiplayer.ClientPacketListener")
                    .method("handleLogin", "(Lnet/minecraft/network/protocol/game/ClientboundLoginPacket;)V")
                    .atReturn(self -> Wire.Client.joined(self));
            rgct.target("net.minecraft.client.multiplayer.ClientPacketListener").method("<init>")
                    .atReturn(self -> Wire.Client.init(self));
        }
        if (client && p.names("client/networking/v1/ClientPlayConnectionEvents", "DISCONNECT")) {
            // declared by ClientCommonPacketListenerImpl, which the configuration phase's listener shares
            rgct.target("net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl")
                    .method("onDisconnect", "(Lnet/minecraft/network/DisconnectionDetails;)V")
                    .atHead(self -> {
                        if (self instanceof net.minecraft.client.multiplayer.ClientPacketListener) {
                            Wire.Client.left(self);
                        }
                    });
        }
        if (p.names("networking/v1/ServerPlayConnectionEvents") || p.names("client/networking/v1/ClientPlayConnectionEvents")) {
            done.add("connections");
        }
    }

    private static void clientOnly(Rgct rgct, Pattern p, List<String> done) {
        if (p.names("client/screen/v1/ScreenEvents") || p.names("client/screen/v1/Screens")) {
            String screen = "net.minecraft.client.gui.screens.Screen";
            String gui = "net.minecraft.client.gui.Gui";
            for (String m : List.of("init", "resize")) {
                rgct.target(screen).method(m, "(II)V")
                        .interceptHead(ctx -> Scenes.beforeInit(ctx.self(), ctx.arg(0), ctx.arg(1)))
                        .interceptReturn(ctx -> Scenes.afterInit(ctx.self(), ctx.arg(0), ctx.arg(1)));
            }
            Rgct.Call tick = Rgct.call(screen, "tick", "()V");
            rgct.target(gui).method("tick", "()V")
                    .interceptCall(tick, ctx -> Scenes.tick(ctx.self(), true))
                    .interceptAfterCall(tick, ctx -> Scenes.tick(ctx.self(), false));
            rgct.target(gui).method("setScreen", "(L" + screen.replace('.', '/') + ";)V")
                    .interceptCall(Rgct.call(screen, "removed", "()V"), ctx -> Scenes.removed(ctx.self()));
            screenDrawing(rgct, screen);
            done.add("screens");
        }
        if (p.namesUnder("client/renderer/v1/")) {
            // a mod's model that emits its own quads: sewn onto the game's, as its quads (Applique)
            rgct.target("net.minecraft.client.renderer.block.ModelBlockRenderer")
                    .method("tesselateBlock", "(Lnet/minecraft/client/renderer/block/BlockQuadOutput;FFF"
                            + "Lnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;"
                            + "Lnet/minecraft/world/level/block/state/BlockState;"
                            + "Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;J)V")
                    .interceptHead(ctx -> {
                        if (Applique.ours()) {
                            ctx.setArg(7, Applique.sewn((BlockStateModel) ctx.arg(7), (BlockAndTintGetter) ctx.arg(4),
                                    (BlockPos) ctx.arg(5), (BlockState) ctx.arg(6)));
                        }
                    });
            // what Embroidery's MeshQuadCollection needs of the game, as Fabric API opens it (widen.txt)
            rgct.target("net.minecraft.client.resources.model.geometry.QuadCollection").sesame(Rgct.Sesame.ACCESSIBLE, "<init>",
                    "(Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/util/List;Ljava/util/List;"
                            + "Ljava/util/List;Ljava/util/List;)V");
            done.add("the renderer");
        }
        if (p.namesUnder("client/model/loading/v1/")) {
            String bakery = "net.minecraft.client.resources.model.ModelBakery";
            rgct.target("net.minecraft.client.resources.model.ModelManager").method("reload",
                    "(Lnet/minecraft/server/packs/resources/PreparableReloadListener$SharedState;Ljava/util/concurrent/Executor;"
                            + "Lnet/minecraft/server/packs/resources/PreparableReloadListener$PreparationBarrier;"
                            + "Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;")
                    .interceptHead(ctx -> Looms.reloading(ctx.arg(0), ctx.arg(1)));
            rgct.target(bakery).method("<init>", "(Lnet/minecraft/client/model/geom/EntityModelSet;"
                            + "Lnet/minecraft/client/resources/model/sprite/SpriteGetter;Lnet/minecraft/client/renderer/PlayerSkinRenderCache;"
                            + "Ljava/util/Map;Ljava/util/Map;Ljava/util/Map;Lnet/minecraft/client/resources/model/ResolvedModel;)V")
                    .interceptReturn(ctx -> Looms.bakery());
            String root = "net.minecraft.client.renderer.block.dispatch.BlockStateModel$UnbakedRoot";
            rgct.target(bakery).method("lambda$bakeModels$0", "(Lnet/minecraft/client/resources/model/ModelBakery$ModelBakerImpl;"
                            + "Lnet/minecraft/world/level/block/state/BlockState;L" + root.replace('.', '/') + ";)"
                            + "Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;")
                    .wrap(Rgct.call(root, "bake", "(Lnet/minecraft/world/level/block/state/BlockState;"
                                    + "Lnet/minecraft/client/resources/model/ModelBaker;)Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;"),
                            (Object r, Object state, Object baker, Redirect.Call3<Object, Object, Object, Object> original) ->
                                    Looms.bakeBlock(r, state, baker, (r2, b2) -> original.call(r2, state, b2)));
            String item = "net.minecraft.client.renderer.item.ItemModel$Unbaked";
            rgct.target(bakery).method("lambda$bakeModels$1", "(Lnet/minecraft/client/resources/model/ModelBakery$ModelBakerImpl;"
                            + "Lnet/minecraft/client/resources/model/ModelBakery$MissingModels;Lnet/minecraft/resources/Identifier;"
                            + "Lnet/minecraft/client/renderer/item/ClientItem;)Lnet/minecraft/client/renderer/item/ItemModel;")
                    .interceptHead(ctx -> Looms.item(ctx.arg(2)))
                    .wrap(Rgct.call(item, "bake", "(Lnet/minecraft/client/renderer/item/ItemModel$BakingContext;Lorg/joml/Matrix4fc;)"
                                    + "Lnet/minecraft/client/renderer/item/ItemModel;"),
                            (Object u, Object c, Object t, Redirect.Call3<Object, Object, Object, Object> original) ->
                                    Looms.bakeItem(u, c, t, original::call));
            done.add("model loading");
        }
        if (p.names("client/rendering/v1/InvalidateRenderStateCallback")) {
            rgct.target("net.minecraft.client.renderer.LevelRenderer").method("resetLevelRenderData", "()V")
                    .interceptHead(ctx -> net.fabricmc.fabric.api.client.rendering.v1.InvalidateRenderStateCallback.EVENT.invoker().onInvalidate());
            done.add("render state invalidated");
        }
        String life = "client/event/lifecycle/v1/ClientLifecycleEvents";
        if (p.names(life, "CLIENT_STARTED")) {
            rgct.target("net.minecraft.client.Minecraft").method("run", "()V")
                    .interceptAfterCall(Rgct.sow("net.minecraft.client.Minecraft", "gameThread", "Ljava/lang/Thread;").encore(0),
                            ctx -> ClientLifecycleEvents.CLIENT_STARTED.invoker().onClientStarted((Minecraft) ctx.self()));
        }
        if (p.names(life, "CLIENT_STOPPING")) {
            rgct.target("net.minecraft.client.Minecraft").method("exitWorldAndClose", "()V")
                    .interceptAfterCall(Rgct.call("org.slf4j.Logger", "info", "(Ljava/lang/String;)V").encore(0),
                            ctx -> ClientLifecycleEvents.CLIENT_STOPPING.invoker().onClientStopping((Minecraft) ctx.self()));
        }
        if (p.names(life, "CLIENT_STARTED") || p.names(life, "CLIENT_STOPPING")) {
            done.add("client lifecycle");
        }
        if (p.names("client/keymapping/v1/KeyMappingHelper")) {
            rgct.target("net.minecraft.client.Options").method("load", "()V").atHead(self -> Keys.load(self));
            done.add("keys");
        }
        if (p.names("client/rendering/v1/hud/HudElementRegistry")) {
            rgct.target(HUD).method("extractRenderState", hudDraw())
                    .interceptHead(ctx -> Hoop.first(ctx.arg(0)))
                    .interceptReturn(ctx -> Hoop.last(ctx.arg(0)));
            int anchors = 0;
            for (Anchor a : anchors()) {
                if (!p.names("client/rendering/v1/hud/VanillaHudElements", a.path().toUpperCase(java.util.Locale.ROOT))) {
                    continue;               // no mod goes before or after it
                }
                String path = a.path();
                Rgct.Call call = Rgct.call(a.owner(), a.name(), a.desc());
                rgct.target(a.inOwner()).method(a.in(), a.inDesc())
                        .interceptCall(call, ctx -> Hoop.before(path, ctx.arg(0)))
                        .interceptAfterCall(call, ctx -> Hoop.after(path, ctx.arg(0)));
                anchors++;
            }
            done.add("HUD (" + anchors + " of the game's elements anchored)");
        }
        if (p.names("client/rendering/v1/PictureInPictureRendererRegistry")) {
            String obj = "Ljava/lang/Object;";
            rgct.target("net.minecraft.client.renderer.GameRenderer")
                    .method("<init>", "(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;"
                            + "Lnet/minecraft/client/resources/model/ModelManager;Lnet/minecraft/client/renderer/item/ItemModelResolver;)V")
                    .modifyResult(Rgct.call("java.util.List", "of", "(" + obj.repeat(5) + ")Ljava/util/List;"),
                            (Redirect.ModifyHere<List<?>>) (list, here) -> Pip.extend(list, here));
            done.add("picture-in-picture renderers");
        }
    }

    /**
     * Commands, the server's and the client's. Their machinery changed with 26.4 (no dispatcher
     * kept by Commands, the client's commands in a SuggestionBox): 26.4 has a fallback.
     */
    static void commands(Rgct rgct, Pattern p, boolean client, List<String> done) {
        if (p.names("command/v2/CommandRegistrationCallback", "EVENT")) {
            rgct.target("net.minecraft.commands.Commands")
                    .method("<init>", "(Lnet/minecraft/commands/Commands$CommandSelection;Lnet/minecraft/commands/CommandBuildContext;)V")
                    .interceptReturn(ctx -> CommandRegistrationCallback.EVENT.invoker().register(
                            ((Commands) ctx.self()).getDispatcher(), (CommandBuildContext) ctx.arg(1),
                            (Commands.CommandSelection) ctx.arg(0)));
            done.add("commands");
        }
        if (client && (p.names("client/command/v2/ClientCommandRegistrationCallback") || p.names("client/command/v2/ClientCommands"))) {
            rgct.target("net.minecraft.client.multiplayer.ClientSuggestionProvider")
                    .implement("net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource");
            rgct.target("net.minecraft.client.multiplayer.ClientPacketListener")
                    .method("handleCommands", "(Lnet/minecraft/network/protocol/game/ClientboundCommandsPacket;)V")
                    .atReturn(self -> Typed.made((net.minecraft.client.multiplayer.ClientPacketListener) self))
                    .and()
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

    /** A screen's drawing, the four moments ScreenEvents has. 26.4 draws without the mouse and the delta: a fallback. */
    static void screenDrawing(Rgct rgct, String screen) {
        String draw = "(" + GGE + "IIF)V";
        rgct.target(screen).method("extractRenderStateWithTooltipAndSubtitles", draw)
                .interceptHead(ctx -> Scenes.extract(0, ctx.self(), ctx.arg(0), ctx.arg(1), ctx.arg(2), ctx.arg(3)))
                .interceptAfterCall(Rgct.call(screen, "extractBackground", draw),
                        ctx -> Scenes.extract(1, ctx.self(), ctx.arg(0), ctx.arg(1), ctx.arg(2), ctx.arg(3)))
                .interceptAfterCall(Rgct.call(screen, "extractRenderState", draw),
                        ctx -> Scenes.extract(2, ctx.self(), ctx.arg(0), ctx.arg(1), ctx.arg(2), ctx.arg(3)))
                .interceptReturn(ctx -> Scenes.extract(3, ctx.self(), ctx.arg(0), ctx.arg(1), ctx.arg(2), ctx.arg(3)));
    }
}
