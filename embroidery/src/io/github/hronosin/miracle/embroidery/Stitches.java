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

    /** Run before a side says which channels it hears (Fabric's handshake): what wires its channels lazily (the recipe sync) does it then. */
    static final List<Runnable> ANNOUNCING = new java.util.concurrent.CopyOnWriteArrayList<>();

    private static final String SERVER = "net.minecraft.server.MinecraftServer";
    private static final String SERVER_LEVEL = "net.minecraft.server.level.ServerLevel";
    private static final String GAME_MODE = "net.minecraft.server.level.ServerPlayerGameMode";
    private static final String MP_GAME_MODE = "net.minecraft.client.multiplayer.MultiPlayerGameMode";
    static final String GGE = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;";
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
        messages(rgct, p, client, done);
        recipes(rgct, p, client, done);
        contents(rgct, p, done);
        transfer(rgct, p, done);
        items(rgct, p, client, done);
        permissions(rgct, p, client, done);
        attachments(rgct, p, client, done);
        quilting(rgct, p, done);
        sachets(rgct, p, done);
        conditions(rgct, done);
        Gussets.install(rgct, p, client, done);
        Pleats.install(rgct, p, client, done);
        if (Pleats.reloadListeners(p)) {
            if (client) {
                rgct.target("net.minecraft.server.packs.resources.ReloadableResourceManager")
                        .method("createReload", "(Ljava/util/concurrent/Executor;Ljava/util/concurrent/Executor;"
                                + "Ljava/util/concurrent/CompletableFuture;Ljava/util/List;)Lnet/minecraft/server/packs/resources/ReloadInstance;")
                        .atHead(self -> Reloads.beforeReload(self));
            }
            rgct.target("net.minecraft.server.ReloadableServerResources")
                    .method("listeners", "()Ljava/util/List;")
                    .interceptReturn(ctx -> ctx.setReturnValue(Reloads.serverListeners(ctx.returnValue())));
            Pleats.serverReloadState(rgct);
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
     * Resource conditions ({@link Provisos}): data asks for them, no class of a mod has to, and a
     * world's own packs may too; so they're stitched whenever there's a Fabric mod.
     */
    private static void conditions(Rgct rgct, List<String> done) {
        String parse = "(Lcom/mojang/serialization/DynamicOps;Ljava/lang/Object;)Lcom/mojang/serialization/DataResult;";
        rgct.target("net.minecraft.server.ReloadableServerResources").method("loadResources")
                .interceptHead(ctx -> Provisos.features(ctx.arg(3)));
        rgct.target("net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener")
                .method("prepare", "(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)Ljava/util/Map;")
                .wrap(Rgct.call("com.mojang.serialization.Codec", "parse", parse),
                        (Object codec, Object ops, Object json, Redirect.Call3<Object, Object, Object, Object> original) ->
                                Provisos.parse(codec, ops, json, original.here().local("entry"), original))
                .and()
                .method("lambda$prepare$0", "(Ljava/util/Map;Lnet/minecraft/resources/Identifier;Ljava/lang/Object;)V")
                .interceptHead(ctx -> {
                    if (Provisos.leftOut(ctx.arg(2))) {
                        ctx.cancel();
                    }
                });
        rgct.target("net.minecraft.resources.ResourceManagerRegistryLoadTask").method("lambda$load$2",
                        "(Lnet/minecraft/resources/FileToIdConverter;Lnet/minecraft/resources/RegistryOps;Lnet/minecraft/resources/Identifier;"
                                + "Lnet/minecraft/server/packs/resources/Resource;)Lnet/minecraft/resources/RegistryLoadTask$PendingRegistration;")
                .interceptHead(ctx -> Provisos.reading(ctx.self()))
                .interceptReturn(ctx -> {
                    if (Provisos.read()) {
                        ctx.setReturnValue(null);       // ParallelMapTransform keeps no null
                    }
                });
        rgct.target("net.minecraft.resources.RegistryLoadTask$PendingRegistration").method("loadFromResource")
                .wrap(Rgct.call("com.mojang.serialization.Decoder", "parse", parse),
                        (Object decoder, Object ops, Object json, Redirect.Call3<Object, Object, Object, Object> original) ->
                                Provisos.parseEntry(decoder, ops, json, original.here().arg(2), original));
        rgct.target("net.minecraft.server.packs.repository.Pack").method("readPackMetadata")
                .interceptAfterCall(Rgct.store("overlaySet", "Ljava/util/List;"),
                        ctx -> ctx.setLocal("overlaySet", Provisos.overlays(ctx.local("overlaySet"), ctx.local("pack"))));
        done.add("resource conditions");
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
        if (p.names(c, "SYNC_DATA_PACK_CONTENTS") || recipeSync(p)) {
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
        if (p.names(pe, "ALLOW_DEATH") || p.names(LIVING_EVENTS, "ALLOW_DEATH")) {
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

    private static final String LIVING_EVENTS = "entity/event/v1/ServerLivingEntityEvents";
    private static final String SLEEP_EVENTS = "entity/event/v1/EntitySleepEvents";
    private static final String EFFECT_EVENTS = "entity/event/v1/effect/ServerMobEffectEvents";
    private static final String LIVING = "net.minecraft.world.entity.LivingEntity";
    private static final String HURT_D = "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;F)Z";
    private static final String BED_D = "(Lnet/minecraft/world/level/block/AbstractBedBlock;Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/world/attribute/BedRule;Lnet/minecraft/core/BlockPos;)Lcom/mojang/datafixers/util/Either;";
    private static final Rgct.Call GET_BLOCK_STATE = Rgct.call("net.minecraft.world.level.Level", "getBlockState",
            "(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;");
    private static final Rgct.Call SET_BLOCK = Rgct.call("net.minecraft.world.level.Level", "setBlockAndUpdate",
            "(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)Z");

    /**
     * Fabric API's entity events Embroidery's other hooks don't fire (since Embroidery 0.24):
     * living entities hurt, killed and converted (ServerLivingEntityEvents), beds and sleep
     * (EntitySleepEvents), mob effects (ServerMobEffectEvents, FabricMobEffect), and players
     * tracking entities (EntityTrackingEvents), each where Fabric's mixins fire them.
     */
    private static void quilting(Rgct rgct, Pattern p, List<String> done) {
        boolean allowDamage = p.names(LIVING_EVENTS, "ALLOW_DAMAGE");
        boolean afterDamage = p.names(LIVING_EVENTS, "AFTER_DAMAGE");
        if (allowDamage || afterDamage) {
            Rgct.MethodTarget hurt = rgct.target(LIVING).method("hurtServer", HURT_D);
            if (allowDamage) {
                // Fabric's inject at isSleeping(): after the early outs, before anything is done
                hurt.interceptCall(Rgct.call(LIVING, "isSleeping", "()Z"), ctx -> {
                    if (!Quilting.allowDamage(ctx.self(), ctx.arg(1), ctx.arg(2))) {
                        ctx.cancel(false);
                    }
                });
            }
            if (afterDamage) {
                // Fabric's TAIL: the last return only, where the outcome is in scope
                hurt.interceptReturn(ctx -> {
                    if (ctx.localNames().stream().anyMatch(l -> l.startsWith("success:"))) {
                        Quilting.afterDamage(ctx.self(), ctx.arg(1), ctx.local("originalDamage"), ctx.arg(2), ctx.local("blocked"));
                    }
                });
            }
        }
        if (p.names(LIVING_EVENTS, "AFTER_DEATH")) {
            rgct.target(LIVING).method("die", "(Lnet/minecraft/world/damagesource/DamageSource;)V")
                    .interceptCall(Rgct.call("net.minecraft.world.level.Level", "broadcastEntityEvent", "(Lnet/minecraft/world/entity/Entity;B)V"),
                            ctx -> Quilting.died(ctx.self(), ctx.arg(0)));
            rgct.target("net.minecraft.server.level.ServerPlayer").method("die", "(Lnet/minecraft/world/damagesource/DamageSource;)V")
                    .interceptReturn(ctx -> Quilting.died(ctx.self(), ctx.arg(0)));
        }
        if (p.names(LIVING_EVENTS, "MOB_CONVERSION")) {
            rgct.target("net.minecraft.world.entity.Mob").method("convertTo", "(Lnet/minecraft/world/entity/EntityType;"
                            + "Lnet/minecraft/world/entity/ConversionParams;Lnet/minecraft/world/entity/EntitySpawnReason;"
                            + "Lnet/minecraft/world/entity/ConversionParams$AfterConversion;)Lnet/minecraft/world/entity/Mob;")
                    .modifyArg(Rgct.call(SERVER_LEVEL, "addFreshEntity", "(Lnet/minecraft/world/entity/Entity;)Z"), 0,
                            (Object converted, Here here) -> Quilting.converted(here.self(), converted, here.arg(1)));
        }
        if (allowDamage || afterDamage || p.names(LIVING_EVENTS, "ALLOW_DEATH") || p.names(LIVING_EVENTS, "AFTER_DEATH")
                || p.names(LIVING_EVENTS, "MOB_CONVERSION")) {
            done.add("living entities hurt, dying, converted");
        }
        if (sleeping(rgct, p)) {
            done.add("sleep");
        }
        if (p.namesUnder("entity/event/v1/effect/") || p.declares("onEffectAdded", MOB_EFFECT_D)
                || p.declares("onEffectStarted", MOB_EFFECT_D) || p.declares("onEffectRemoved", MOB_EFFECT_D)) {
            effects(rgct);
            done.add("mob effects");
        }
        String tracking = "networking/v1/EntityTrackingEvents";
        if (p.names(tracking, "START_TRACKING") || p.names(tracking, "STOP_TRACKING")) {
            Rgct.ClassTarget se = rgct.target("net.minecraft.server.level.ServerEntity");
            if (p.names(tracking, "START_TRACKING")) {
                se.method("addPairing", "(" + SERVER_PLAYER_D + ")V").interceptReturn(ctx -> Quilting.startTracking(ctx.self(), ctx.arg(0)));
            }
            if (p.names(tracking, "STOP_TRACKING")) {
                se.method("removePairing", "(" + SERVER_PLAYER_D + ")V").interceptHead(ctx -> Quilting.stopTracking(ctx.self(), ctx.arg(0)));
            }
            done.add("entity tracking");
        }
    }

    private static final String MOB_EFFECT_D = "(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/LivingEntity;)V";

    /** EntitySleepEvents, each where Fabric's LivingEntity, Player and ServerPlayer mixins fire it; whether any was asked. */
    private static boolean sleeping(Rgct rgct, Pattern p) {
        boolean any = false;
        if (p.names(SLEEP_EVENTS, "START_SLEEPING")) {
            rgct.target(LIVING).method("startSleeping", "(Lnet/minecraft/core/BlockPos;)Z")
                    .interceptReturn(ctx -> Quilting.startedSleeping(ctx.self(), ctx.arg(0), (Boolean) ctx.returnValue()));
            any = true;
        }
        if (p.names(SLEEP_EVENTS, "STOP_SLEEPING")) {
            rgct.target(LIVING).method("stopSleeping", "()V").interceptHead(ctx -> Quilting.stoppingSleeping(ctx.self()));
            any = true;
        }
        String wakeUp = "lambda$stopSleeping$0";
        if (p.names(SLEEP_EVENTS, "ALLOW_BED")) {
            rgct.target(LIVING).method("checkBedExists", "()Z").interceptReturn(ctx -> {
                Boolean r = Quilting.bedExists(ctx.self(), (Boolean) ctx.returnValue());
                if (r != null) {
                    ctx.setReturnValue(r);
                }
            });
            for (String m : List.of("startSleeping", wakeUp)) {
                rgct.target(LIVING).method(m, m.equals(wakeUp) ? "(Lnet/minecraft/core/BlockPos;)V" : "(Lnet/minecraft/core/BlockPos;)Z")
                        .modifyResult(GET_BLOCK_STATE, (Object state, Here here) -> Quilting.bedState(here.self(), here.arg(0), state));
            }
            any = true;
        }
        if (p.names(SLEEP_EVENTS, "SET_BED_OCCUPATION_STATE")) {
            for (String m : List.of("startSleeping", wakeUp)) {
                rgct.target(LIVING).method(m, m.equals(wakeUp) ? "(Lnet/minecraft/core/BlockPos;)V" : "(Lnet/minecraft/core/BlockPos;)Z")
                        .wrap(SET_BLOCK, (Object level, Object pos, Object state, Redirect.Call3<Object, Object, Object, Object> original) ->
                                Quilting.occupy(original.here().self(), level, pos, state, (l, at, st) -> (Boolean) original.call(l, at, st)));
            }
            any = true;
        }
        if (p.names(SLEEP_EVENTS, "MODIFY_WAKE_UP_POSITION")) {
            rgct.target(LIVING).method(wakeUp, "(Lnet/minecraft/core/BlockPos;)V")
                    .wrap(Rgct.call("net.minecraft.world.level.block.AbstractBedBlock", "findStandUpPosition",
                                    "(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/CollisionGetter;"
                                            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;F)Ljava/util/Optional;"),
                            (Object type, Object level, Object pos, Object direction, Object yRot,
                             Redirect.Call5<Object, Object, Object, Object, Object, Object> original) ->
                                    Quilting.wakeUpPosition(original.here().self(), pos, () -> original.call(type, level, pos, direction, yRot)));
            any = true;
        }
        if (p.names(SLEEP_EVENTS, "MODIFY_SLEEPING_DIRECTION")) {
            rgct.target(LIVING).method("getBedOrientation", "()Lnet/minecraft/core/Direction;")
                    .wrap(Rgct.call("net.minecraft.world.level.block.BedBlock", "getBedOrientation",
                                    "(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Direction;"),
                            (Object level, Object pos, Redirect.Call2<Object, Object, Object> original) ->
                                    Quilting.sleepDirection(original.here().self(), pos, original.call(level, pos)));
            // the server's: the bed's facing, then the listeners'; none stops the player right there
            rgct.target("net.minecraft.server.level.ServerPlayer").method("startSleepInBed", BED_D)
                    .wrap(Rgct.call("net.minecraft.world.level.block.state.BlockState", "getValue",
                                    "(Lnet/minecraft/world/level/block/state/properties/Property;)Ljava/lang/Comparable;"),
                            (Object state, Object property, Redirect.Call2<Object, Object, Object> original) -> {
                                Here here = original.here();
                                return Quilting.bedFacing(here.self(), here.arg(3), state, property, () -> original.call(state, property));
                            })
                    .interceptCall(Rgct.call("net.minecraft.server.level.ServerPlayer", "isSleeping", "()Z"), 0, ctx -> {
                        if (ctx.local("direction") == null) {
                            ctx.cancel(Quilting.noDirection());
                        }
                    });
            any = true;
        }
        if (p.names(SLEEP_EVENTS, "ALLOW_SLEEPING")) {
            rgct.target("net.minecraft.world.entity.player.Player").method("startSleepInBed", BED_D).interceptHead(ctx -> {
                Object problem = Quilting.allowSleeping(ctx.self(), ctx.arg(3));
                if (problem != null) {
                    ctx.cancel(problem);
                }
            });
            any = true;
        }
        if (p.names(SLEEP_EVENTS, "ALLOW_RESETTING_TIME")) {
            rgct.target("net.minecraft.world.entity.player.Player").method("isSleepingLongEnough", "()Z")
                    .interceptReturn(ctx -> ctx.setReturnValue(Quilting.resettingTime(ctx.self(), (Boolean) ctx.returnValue())));
            any = true;
        }
        if (p.names(SLEEP_EVENTS, "ALLOW_SETTING_SPAWN")) {
            rgct.target("net.minecraft.server.level.ServerPlayer").method("startSleepInBed", BED_D)
                    .wrapVoid(Rgct.call("net.minecraft.server.level.ServerPlayer", "setRespawnPosition",
                                    "(Lnet/minecraft/server/level/ServerPlayer$RespawnConfig;Z)V"),
                            (Object player, Object config, Object message, Redirect.Do3<Object, Object, Object> original) -> {
                                if (Quilting.allowSettingSpawn(player, config)) {
                                    original.call(player, config, message);
                                }
                            });
            any = true;
        }
        if (p.names(SLEEP_EVENTS, "ALLOW_NEARBY_MONSTERS")) {
            rgct.target("net.minecraft.server.level.ServerPlayer").method("startSleepInBed", BED_D)
                    .modifyResult(Rgct.call("java.util.List", "isEmpty", "()Z"),
                            (Boolean empty, Here here) -> Quilting.noMonsters(here.self(), here.arg(3), empty));
            any = true;
        }
        return any;
    }

    /** ServerMobEffectEvents (and what FabricMobEffect hears), where Fabric's effect mixins fire them, with the command that did it. */
    private static final String INST = "Lnet/minecraft/world/effect/MobEffectInstance;";

    private static void effects(Rgct rgct) {
        Rgct.ClassTarget living = rgct.target(LIVING);
        living.method("canBeAffected", "(" + INST + ")Z")
                .wrapMethod((Object self, Object effect, Redirect.Call2<Object, Object, Boolean> original) ->
                        Quilting.canBeAffected(self, effect, () -> original.call(self, effect)));
        living.method("addEffect", "(" + INST + "Lnet/minecraft/world/entity/Entity;)Z")
                .interceptCall(Rgct.call("java.util.Map", "get", "(Ljava/lang/Object;)Ljava/lang/Object;"),
                        ctx -> Quilting.beforeAdd(ctx.self(), ctx.arg(0)));
        living.method("forceAddEffect", "(" + INST + "Lnet/minecraft/world/entity/Entity;)V")
                .interceptAfterCall(Rgct.call(LIVING, "canBeAffected", "(" + INST + ")Z"),
                        ctx -> Quilting.beforeAdd(ctx.self(), ctx.arg(0)));
        living.method("onEffectAdded", "(" + INST + "Lnet/minecraft/world/entity/Entity;)V")
                .interceptReturn(ctx -> Quilting.afterAdd(ctx.self(), ctx.arg(0)));
        living.method("removeEffect", "(Lnet/minecraft/core/Holder;)Z")
                .wrapMethod((Object self, Object holder, Redirect.Call2<Object, Object, Boolean> original) ->
                        Quilting.removeEffect(self, holder, () -> original.call(self, holder)));
        living.method("tickEffects", "()V")
                .interceptCall(Rgct.call("java.util.Iterator", "remove", "()V"),
                        ctx -> Quilting.beforeRemove(ctx.self(), ctx.local("effect")));
        living.method("removeAllEffects", "()Z")
                .wrapVoid(Rgct.call("java.util.Map", "clear", "()V"),
                        (Object map, Redirect.Do1<Object> original) -> Quilting.removeAll(original.here().self(), map, () -> original.call(map)));
        living.method("onEffectsRemoved", "(Ljava/util/Collection;)V")
                .interceptReturn(ctx -> Quilting.afterRemove(ctx.self(), ctx.arg(0)));
        // the command that did it: a queued top-level command, and a brigadier context run
        rgct.target("net.minecraft.commands.execution.CommandQueueEntry").method("execute", "(Lnet/minecraft/commands/execution/ExecutionContext;)V")
                .wrapMethodVoid((Object self, Object context, Redirect.Do2<Object, Object> original) -> {
                    Object node = Quilting.queuedNode(((net.minecraft.commands.execution.CommandQueueEntry<?>) self).action());
                    Quilting.inCommand(node, () -> {
                        original.call(self, context);
                        return null;
                    });
                });
        rgct.target("com.mojang.brigadier.context.ContextChain").method("runExecutable",
                        "(Lcom/mojang/brigadier/context/CommandContext;Ljava/lang/Object;Lcom/mojang/brigadier/ResultConsumer;Z)I")
                .wrapMethod((Object context, Object source, Object results, Object forked, Redirect.Call4<Object, Object, Object, Object, Integer> original) ->
                        Quilting.inCommand(Quilting.firstNode(context), () -> original.call(context, source, results, forked)));
    }

    /**
     * Fabric API's loot tables (loot-api-v3, since Embroidery 0.24): replaced and changed as a
     * reload reads them, all of them told once loaded, and their drops changed as they roll, where
     * Fabric's loot mixins do it. Its builders' own methods are the injected interfaces'.
     */
    private static void sachets(Rgct rgct, Pattern p, List<String> done) {
        String loot = "loot/v3/LootTableEvents";
        boolean loading = p.names(loot, "REPLACE") || p.names(loot, "MODIFY");
        boolean drops = p.names(loot, "MODIFY_DROPS");
        if (loading || drops || p.names(loot, "ALL_LOADED")) {
            rgct.target("net.minecraft.server.ReloadableServerRegistries").method("reload", "(Lnet/minecraft/core/LayeredRegistryAccess;"
                            + "Ljava/util/List;Lnet/minecraft/server/packs/resources/ResourceManager;Ljava/util/concurrent/Executor;)"
                            + "Ljava/util/concurrent/CompletableFuture;")
                    .wrap(Rgct.call("net.minecraft.resources.RegistryDataLoader", "load", "(Lnet/minecraft/server/packs/resources/ResourceManager;"
                                    + "Ljava/util/List;Ljava/util/List;Ljava/util/concurrent/Executor;)Ljava/util/concurrent/CompletableFuture;"),
                            (Object manager, Object lookups, Object registries, Object executor,
                             Redirect.Call4<Object, Object, Object, Object, Object> original) ->
                                    Sachets.reloading(manager, original.here().local("loadingContextWithTags"),
                                            () -> original.call(manager, lookups, registries, executor)));
            done.add("loot tables loaded");
        }
        if (loading) {
            rgct.target("net.minecraft.resources.ResourceManagerRegistryLoadTask")
                    .method("lambda$load$2", "(Lnet/minecraft/resources/FileToIdConverter;Lnet/minecraft/resources/RegistryOps;"
                            + "Lnet/minecraft/resources/Identifier;Lnet/minecraft/server/packs/resources/Resource;)"
                            + "Lnet/minecraft/resources/RegistryLoadTask$PendingRegistration;")
                    .wrap(Rgct.call("net.minecraft.resources.RegistryLoadTask$PendingRegistration", "loadFromResource",
                                    "(Lcom/mojang/serialization/Decoder;Lnet/minecraft/resources/RegistryOps;Lnet/minecraft/resources/ResourceKey;"
                                            + "Lnet/minecraft/server/packs/resources/Resource;)Lcom/mojang/datafixers/util/Either;"),
                            (Object decoder, Object ops, Object key, Object resource, Redirect.Call4<Object, Object, Object, Object, Object> original) ->
                                    Sachets.loaded(original.here().self(), ops, key, resource, original.call(decoder, ops, key, resource)));
            done.add("loot tables replaced, changed");
        }
        if (drops) {
            rgct.target("net.minecraft.world.level.storage.loot.LootTable").method("getRandomItemsRaw",
                            "(Lnet/minecraft/world/level/storage/loot/LootContext;Ljava/util/function/Consumer;)V")
                    .wrapMethodVoid((Object self, Object context, Object consumer, Redirect.Do3<Object, Object, Object> original) ->
                            Sachets.rolled(self, context, consumer, c -> original.call(self, context, c)));
            done.add("loot drops");
        }
        if (p.calls("modifyPools") || p.names("loot/v3/FabricLootTableBuilder")) {
            // Fabric's @Mutable: modifyPools replaces the builder's pools
            rgct.target("net.minecraft.world.level.storage.loot.LootTable$Builder").sesame(Rgct.Sesame.MUTABLE, "pools");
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

    /**
     * fabric-data-attachment-api-v1 (Pockets): saved where Fabric's mixins save them, in Fabric's codecs and key;
     * the rest (holding, copying, showing) is MiracleToolChain's attachments'.
     */
    private static void attachments(Rgct rgct, Pattern p, boolean client, List<String> done) {
        if (!p.namesUnder("attachment/v1/")) {
            return;
        }
        String entity = "net.minecraft.world.entity.Entity";
        String in = "(Lnet/minecraft/world/level/storage/ValueInput;)V";
        String out = "(Lnet/minecraft/world/level/storage/ValueOutput;)V";
        rgct.target(entity).method("saveWithoutId", out)
                .interceptCall(Rgct.call(entity, "addAdditionalSaveData", out), ctx -> Pockets.write(ctx.self(), ctx.arg(0)));
        rgct.target(entity).method("load", in)
                .interceptCall(Rgct.call(entity, "readAdditionalSaveData", in), ctx -> Pockets.read(ctx.self(), ctx.arg(0)));
        String be = "net.minecraft.world.level.block.entity.BlockEntity";
        rgct.target(be).method("loadWithComponents", in).interceptReturn(ctx -> Pockets.read(ctx.self(), ctx.arg(0)));
        rgct.target(be).method("saveWithoutMetadata", out).interceptReturn(ctx -> Pockets.write(ctx.self(), ctx.arg(0)));
        rgct.target("net.minecraft.world.level.block.entity.BannerBlockEntity").method("getUpdateTag")
                .interceptReturn(ctx -> Pockets.bannerTag(ctx.returnValue()));
        String scd = "net.minecraft.world.level.chunk.storage.SerializableChunkData";
        rgct.target(scd).method("parse", "(Lnet/minecraft/world/level/LevelHeightAccessor;Lnet/minecraft/world/level/chunk/PalettedContainerFactory;"
                        + "Lnet/minecraft/nbt/CompoundTag;)Lnet/minecraft/world/level/chunk/storage/SerializableChunkData;")
                .interceptReturn(ctx -> Pockets.chunkParsed(ctx.returnValue(), ctx.arg(2)));
        rgct.target(scd).method("read", "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/ai/village/poi/PoiManager;"
                        + "Lnet/minecraft/world/level/chunk/storage/RegionStorageInfo;Lnet/minecraft/world/level/ChunkPos;)"
                        + "Lnet/minecraft/world/level/chunk/ProtoChunk;")
                .interceptReturn(ctx -> Pockets.chunkRead(ctx.self(), ctx.arg(0), ctx.returnValue()));
        rgct.target(scd).method("copyOf", "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;)"
                        + "Lnet/minecraft/world/level/chunk/storage/SerializableChunkData;")
                .interceptReturn(ctx -> Pockets.chunkCopied(ctx.arg(0), ctx.arg(1), ctx.returnValue()));
        rgct.target(scd).method("write", "()Lnet/minecraft/nbt/CompoundTag;")
                .interceptReturn(ctx -> Pockets.chunkWritten(ctx.self(), ctx.returnValue()));
        rgct.target("net.minecraft.server.level.ServerLevel").method("<init>").interceptReturn(ctx -> Pockets.levelMade(ctx.self()));
        rgct.target("net.minecraft.server.MinecraftServer").method("<init>").interceptReturn(ctx -> Pockets.serverMade(ctx.self()));
        // a /data command's change: told and shown as sets, as Fabric's data accessor mixins
        rgct.target("net.minecraft.server.commands.data.EntityDataAccessor").method("setData", "(Lnet/minecraft/nbt/CompoundTag;)V")
                .wrapVoid(Rgct.call(entity, "load", in), (Object self, Object input, Redirect.Do2<Object, Object> load) ->
                        Pockets.applyDataChange(self, input, () -> load.call(self, input)));
        rgct.target("net.minecraft.server.commands.data.BlockDataAccessor").method("setData", "(Lnet/minecraft/nbt/CompoundTag;)V")
                .wrapVoid(Rgct.call(be, "loadWithComponents", in), (Object self, Object input, Redirect.Do2<Object, Object> load) ->
                        Pockets.applyDataChange(self, input, () -> load.call(self, input)));
        // an old world's level attachments move where 26.x keeps saved data (Fabric's DimensionStorageFileFix mixin)
        String ops = "net.minecraft.util.filefix.operations.FileFixOperations";
        rgct.target("net.minecraft.util.filefix.fixes.DimensionStorageFileFix").method("makeFixer", "()V")
                .wrap(Rgct.call(ops, "applyInFolders", "(Lnet/minecraft/util/filefix/access/FileRelation;Ljava/util/List;)"
                                + "Lnet/minecraft/util/filefix/operations/ApplyInFolders;").encore(1),
                        (Object relation, Object list, Redirect.Call2<Object, Object, Object> apply) -> apply.call(relation, Pockets.withMove(list)));
        // saved data with no data fixes (Fabric's own, a null DataFixTypes) read as it is (fabric-object-builder-api-v1's SavedDataStorageMixin)
        rgct.target("net.minecraft.world.level.storage.SavedDataStorage")
                .method("readTagFromDisk", "(Ljava/nio/file/Path;Lnet/minecraft/util/datafix/DataFixTypes;I)Lnet/minecraft/nbt/CompoundTag;")
                .wrap(Rgct.call("net.minecraft.util.datafix.DataFixTypes", "update",
                                "(Lcom/mojang/datafixers/DataFixer;Lnet/minecraft/nbt/CompoundTag;II)Lnet/minecraft/nbt/CompoundTag;"),
                        (Object types, Object fixer, Object tag, Object from, Object to, Redirect.Call5<Object, Object, Object, Object, Object, Object> update) ->
                                types == null ? tag : update.call(types, fixer, tag, from, to));
        if (client) {
            // the client's new player gets the old one's (Fabric's ClientPacketListener mixin)
            rgct.target("net.minecraft.client.multiplayer.ClientPacketListener")
                    .method("handleRespawn", "(Lnet/minecraft/network/protocol/game/ClientboundRespawnPacket;)V")
                    .atHead(self -> Pockets.Client.respawning())
                    .interceptReturn(ctx -> Pockets.Client.respawned(ctx.arg(0)));
        }
        done.add("attachments");
    }

    /** fabric-permission-api-v1: a command source's type and uuid kept from its first, as Fabric's CommandSourceStack mixin. */
    private static void permissions(Rgct rgct, Pattern p, boolean client, List<String> done) {
        if (!p.namesUnder("permission/v1/")) {
            return;
        }
        String css = "net.minecraft.commands.CommandSourceStack";
        String vec3 = "Lnet/minecraft/world/phys/Vec3;";
        rgct.target(css).method("<init>", "(Lnet/minecraft/commands/CommandSource;" + vec3 + "Lnet/minecraft/world/phys/Vec2;"
                        + "Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/server/permissions/PermissionSet;"
                        + "Lnet/minecraft/commands/CommandSourceStack$NamesProvider;Lnet/minecraft/server/MinecraftServer;"
                        + "Lnet/minecraft/world/entity/Entity;ZLnet/minecraft/commands/CommandResultCallback;"
                        + "Lnet/minecraft/commands/arguments/EntityAnchorArgument$Anchor;Lnet/minecraft/commands/CommandSigningContext;"
                        + "Lnet/minecraft/util/TaskChainer;)V")
                .interceptReturn(ctx -> Warrants.made(ctx.self(), ctx.arg(7)));
        String r = ")Lnet/minecraft/commands/CommandSourceStack;";
        for (String[] with : new String[][]{
                {"withSource", "(Lnet/minecraft/commands/CommandSource;"},
                {"withEntity", "(Lnet/minecraft/world/entity/Entity;"},
                {"withPosition", "(" + vec3},
                {"withRotation", "(Lnet/minecraft/world/phys/Vec2;"},
                {"withCallback", "(Lnet/minecraft/commands/CommandResultCallback;"},
                {"withCallback", "(Lnet/minecraft/commands/CommandResultCallback;Ljava/util/function/BinaryOperator;"},
                {"withSuppressedOutput", "("},
                {"withPermission", "(Lnet/minecraft/server/permissions/PermissionSet;"},
                {"withMaximumPermission", "(Lnet/minecraft/server/permissions/PermissionSet;"},
                {"withAnchor", "(Lnet/minecraft/commands/arguments/EntityAnchorArgument$Anchor;"},
                {"withLevel", "(Lnet/minecraft/server/level/ServerLevel;"},
                {"withSigningContext", "(Lnet/minecraft/commands/CommandSigningContext;Lnet/minecraft/util/TaskChainer;"}}) {
            rgct.target(css).method(with[0], with[1] + r).interceptReturn(ctx -> Warrants.copied(ctx.self(), ctx.returnValue()));
        }
        permissionsVersioned(rgct, client);
        done.add("permissions");
    }

    /** What only some versions have (26.4's parse contexts and CommandBox): its fallback. */
    static void permissionsVersioned(Rgct rgct, boolean client) {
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
                || p.names("client/networking/v1/ClientPlayNetworking") || p.impl("networking/PayloadTypeRegistryImpl")
                || recipeSync(p) || Gussets.payloads(p);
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
            handshake(rgct, client);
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
        logins(rgct, p, client, done);
        packetContexts(rgct, p, client, done);
    }

    /** Fabric's networking while a player logs in ({@link Doorbell}), where Fabric's mixins do each part. */
    private static void logins(Rgct rgct, Pattern p, boolean client, List<String> done) {
        if (!p.namesUnder("networking/v1/ServerLogin") && !p.namesUnder("networking/v1/LoginPacketSender")
                && !p.namesUnder("client/networking/v1/ClientLogin")) {
            return;
        }
        String login = "net.minecraft.network.protocol.login.";
        rgct.target(login + "ClientboundCustomQueryPacket").method("readPayload", "(Lnet/minecraft/resources/Identifier;"
                        + "Lnet/minecraft/network/FriendlyByteBuf;)Lnet/minecraft/network/protocol/login/custom/CustomQueryPayload;")
                .interceptHead(ctx -> ctx.cancel(Doorbell.question(ctx.arg(0), ctx.arg(1))));
        rgct.target(login + "ServerboundCustomQueryAnswerPacket").method("readPayload", "(ILnet/minecraft/network/FriendlyByteBuf;)"
                        + "Lnet/minecraft/network/protocol/login/custom/CustomQueryAnswerPayload;")
                .interceptHead(ctx -> ctx.cancel(Doorbell.answer(ctx.arg(1))));
        String host = "net.minecraft.server.network.ServerLoginPacketListenerImpl";
        rgct.target(host).method("<init>").interceptReturn(ctx -> Doorbell.login(ctx.self(), ctx.arg(0), ctx.arg(1)));
        rgct.target(host).method("tick", "()V")
                .wrapVoid(Rgct.call(host, "verifyLoginAndFinishConnectionSetup", "(Lcom/mojang/authlib/GameProfile;)V"),
                        (Object self, Object profile, Redirect.Do2<Object, Object> letIn) -> {
                            if (Doorbell.ready(self)) {
                                letIn.call(self, profile);
                            }
                        });
        rgct.target(host).method("handleCustomQueryPacket", "(L" + login.replace('.', '/') + "ServerboundCustomQueryAnswerPacket;)V")
                .interceptHead(ctx -> {
                    if (Doorbell.answered(ctx.self(), ctx.arg(0))) {
                        ctx.cancel();
                    }
                });
        String connection = "net.minecraft.network.Connection";
        rgct.target(connection).method("sendPacket", "(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;Z)V")
                .interceptHead(ctx -> Doorbell.sent(ctx.self(), ctx.arg(0)));
        rgct.target(connection).method("validateListener", "(Lnet/minecraft/network/ProtocolInfo;Lnet/minecraft/network/PacketListener;)V")
                .atHead(self -> Doorbell.over(self));
        rgct.target(connection).method("channelInactive", "(Lio/netty/channel/ChannelHandlerContext;)V").atHead(self -> Doorbell.left(self));
        rgct.target(connection).method("handleDisconnection", "(Z)V")
                .atCall(Rgct.call("net.minecraft.network.PacketListener", "onDisconnect", "(Lnet/minecraft/network/DisconnectionDetails;)V"),
                        self -> Doorbell.left(self));
        if (client) {
            String guest = "net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl";
            rgct.target(guest).method("<init>").interceptReturn(ctx -> Doorbell.Client.login(ctx.self(), ctx.arg(0)));
            rgct.target(guest).method("handleCustomQuery", "(L" + login.replace('.', '/') + "ClientboundCustomQueryPacket;)V")
                    .interceptAfterCall(Rgct.call("java.util.function.Consumer", "accept", "(Ljava/lang/Object;)V"), ctx -> {
                        if (Doorbell.Client.asked(ctx.self(), ctx.arg(0))) {
                            ctx.cancel();
                        }
                    });
        }
        done.add("logins");
    }

    /**
     * Fabric's handshake while a player configures ({@link Basting}): the server holds its
     * configuration back until the client answers the channels it hears (or pongs), then puts the
     * handshake's tasks first; each side answers the other's payloads, on the thread they arrive on,
     * as Fabric's configuration handlers do.
     */
    private static void handshake(Rgct rgct, boolean client) {
        rgct.target("net.minecraft.server.network.ServerConfigurationPacketListenerImpl").method("startConfiguration", "()V")
                .interceptHead(ctx -> {
                    if (Wire.configurationStarting(ctx.self())) {
                        ctx.cancel();
                    }
                });
        rgct.target("net.minecraft.server.network.ServerCommonPacketListenerImpl")
                .method("handlePong", "(Lnet/minecraft/network/protocol/common/ServerboundPongPacket;)V")
                .atHead(self -> Wire.ponged(self));
        rgct.target("net.minecraft.server.network.ServerCommonPacketListenerImpl")
                .method("handleCustomPayload", "(Lnet/minecraft/network/protocol/common/ServerboundCustomPayloadPacket;)V")
                .interceptHead(ctx -> {
                    if (Wire.configuring(ctx.self(), ctx.arg(0))) {
                        ctx.cancel();
                    }
                });
        if (client) {
            rgct.target("net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl")
                    .method("handleCustomPayload", "(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V")
                    .interceptHead(ctx -> {
                        if (Wire.Client.configuring(ctx.self(), ctx.arg(0))) {
                            ctx.cancel();
                        }
                    });
        }
    }

    /**
     * Fabric API's packet contexts (since 0.16): what the game knows of a connection set in its
     * context where Fabric's mixins set it, and the context in scope while a packet is encoded or
     * decoded (for codecs that ask {@code PacketContext.get()}).
     */
    private static void packetContexts(Rgct rgct, Pattern p, boolean client, List<String> done) {
        String pc = "networking/v1/context/PacketContext";
        boolean contexts = p.namesUnder("networking/v1/context/") || p.calls("getPacketContext") || p.calls("packetContext");
        if (!contexts) {
            return;
        }
        rgct.target("net.minecraft.server.network.ServerLoginPacketListenerImpl")
                .method("<init>", "(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/network/Connection;Z)V")
                .interceptReturn(ctx -> Contexts.login(ctx.arg(0), ctx.arg(1)));
        rgct.target("net.minecraft.server.network.ServerLoginPacketListenerImpl")
                .method("finishLoginAndWaitForClient", "(Lcom/mojang/authlib/GameProfile;)V")
                .interceptHead(ctx -> Contexts.profile(ctx.self(), ctx.arg(0)));
        if (client) {
            rgct.target("net.minecraft.client.multiplayer.ClientHandshakePacketListenerImpl")
                    .method("handleLoginFinished", "(Lnet/minecraft/network/protocol/login/ClientboundLoginFinishedPacket;)V")
                    .interceptHead(ctx -> Contexts.loginFinished(ctx.self(), ctx.arg(0)));
            rgct.target("net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl")
                    .method("handleConfigurationFinished", "(Lnet/minecraft/network/protocol/configuration/ClientboundFinishConfigurationPacket;)V")
                    .interceptCall(Rgct.construct("net.minecraft.client.multiplayer.ClientPacketListener",
                                    "(Lnet/minecraft/client/Minecraft;Lnet/minecraft/network/Connection;Lnet/minecraft/client/multiplayer/CommonListenerCookie;)V"),
                            ctx -> Contexts.registries(ctx.self(), ctx.local("registries")));
        }
        if (p.names(pc, "get") || p.names(pc, "orElseThrow") || p.names(pc, "runWithoutContext") || p.names(pc, "supplyWithoutContext")) {
            // as Fabric's PacketEncoderMixin and PacketDecoderMixin: the connection's context in scope as a packet is made or read
            rgct.target("net.minecraft.network.PacketEncoder")
                    .method("encode", "(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;Lio/netty/buffer/ByteBuf;)V")
                    .wrapMethodVoid((Object self, Object handler, Object packet, Object buf, Redirect.Do4<Object, Object, Object, Object> original) ->
                            Contexts.scoped(handler, () -> original.call(self, handler, packet, buf)));
            rgct.target("net.minecraft.network.PacketDecoder")
                    .method("decode", "(Lio/netty/channel/ChannelHandlerContext;Lio/netty/buffer/ByteBuf;Ljava/util/List;)V")
                    .wrapMethodVoid((Object self, Object handler, Object buf, Object out, Redirect.Do4<Object, Object, Object, Object> original) ->
                            Contexts.scoped(handler, () -> original.call(self, handler, buf, out)));
        }
        done.add("packet contexts");
    }

    private static final String ITEM = "net.minecraft.world.item.Item";
    private static final String STACK = "net.minecraft.world.item.ItemStack";
    private static final String FABRIC_ITEM = "item/v1/FabricItem";
    private static final String FABRIC_STACK = "item/v1/FabricItemStack";

    /** Whether a mod asks an item, or answers for one, this question of Fabric API's {@code FabricItem} / {@code FabricItemStack}. */
    private static boolean asks(Pattern p, String name, String itemDesc, String stackDesc) {
        return p.names(FABRIC_ITEM, name) || p.names(FABRIC_STACK, name) || p.calls(name)
                || itemDesc != null && p.declares(name, itemDesc) || stackDesc != null && p.declares(name, stackDesc);
    }

    /**
     * Fabric API's item module (since 0.16): the game asks the items what Fabric's mixins make it
     * ask them (their remainder, whether they take an enchantment, whether breaking goes on), the
     * properties' extras come with the items made from them, enchantments are changed as they
     * load, and tooltips get the mods' lines. Each only when a mod names or overrides it.
     */
    private static void items(Rgct rgct, Pattern p, boolean client, List<String> done) {
        boolean remainder = asks(p, "getCraftingRemainder", "(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemStackTemplate;", null);
        boolean allowEnchanting = p.names("item/v1/EnchantmentEvents", "ALLOW_ENCHANTING");
        boolean enchanting = allowEnchanting || asks(p, "canBeEnchantedWith",
                "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Holder;Lnet/fabricmc/fabric/api/item/v1/EnchantingContext;)Z", null);
        boolean breaking = client && asks(p, "allowContinuingBlockBreaking",
                "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z", null);
        boolean animation = client && asks(p, "allowComponentsUpdateAnimation",
                "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z", null);
        if (remainder || enchanting || breaking || animation) {
            // the game's questions go to the faces: the item and the stack must wear them, whoever named them
            rgct.target(ITEM).implement("net.fabricmc.fabric.api.item.v1.FabricItem");
            rgct.target(STACK).implement("net.fabricmc.fabric.api.item.v1.FabricItemStack");
        }
        String getRemainder = "()Lnet/minecraft/world/item/ItemStackTemplate;";
        if (remainder) {
            rgct.target("net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity")
                    .method("consumeFuel", "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;"
                            + "Lnet/minecraft/core/NonNullList;Lnet/minecraft/world/item/ItemStack;)V")
                    .wrap(Rgct.call(ITEM, "getCraftingRemainder", getRemainder),
                            (Object item, Redirect.Call1<Object, Object> original) -> Trims.Asked.remainder(original.here().arg(3)));
            rgct.target("net.minecraft.world.level.block.entity.BrewingStandBlockEntity")
                    .method("doBrew", "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;"
                            + "Lnet/minecraft/world/level/block/entity/BrewingStandBlockEntity;)V")
                    .wrap(Rgct.call(ITEM, "getCraftingRemainder", getRemainder),
                            (Object item, Redirect.Call1<Object, Object> original) -> Trims.Asked.remainder(original.here().local("ingredient")));
            rgct.target("net.minecraft.world.item.crafting.CraftingRecipe")
                    .method("defaultCraftingReminder", "(Lnet/minecraft/world/item/crafting/CraftingInput;)Lnet/minecraft/core/NonNullList;")
                    .wrap(Rgct.call(ITEM, "getCraftingRemainder", getRemainder),
                            (Object item, Redirect.Call1<Object, Object> original) ->
                                    Trims.Asked.remainder(original.here().arg(0), original.here().local("slot")));
            done.add("item remainders");
        }
        if (enchanting) {
            String canEnchant = "(Lnet/minecraft/world/item/ItemStack;)Z";
            String enchantment = "net.minecraft.world.item.enchantment.Enchantment";
            rgct.target("net.minecraft.world.inventory.AnvilMenu").method("createResult", "()V")
                    .wrap(Rgct.call(enchantment, "canEnchant", canEnchant), (Object e, Object stack, Redirect.Call2<Object, Object, Object> original) ->
                            Trims.Asked.enchantable(stack, original.here().local("enchantmentHolder"), false));
            rgct.target("net.minecraft.server.commands.EnchantCommand")
                    .method("enchant", "(Lnet/minecraft/commands/CommandSourceStack;Ljava/util/Collection;Lnet/minecraft/core/Holder;I)I")
                    .wrap(Rgct.call(enchantment, "canEnchant", canEnchant), (Object e, Object stack, Redirect.Call2<Object, Object, Object> original) ->
                            Trims.Asked.enchantable(stack, original.here().arg(2), false));
            rgct.target("net.minecraft.world.level.storage.loot.functions.EnchantRandomlyFunction")
                    .method("lambda$run$1", "(ZLnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Holder;)Z")
                    .wrap(Rgct.call(enchantment, "canEnchant", canEnchant), (Object e, Object stack, Redirect.Call2<Object, Object, Object> original) ->
                            Trims.Asked.enchantable(stack, original.here().arg(2), false));
            rgct.target("net.minecraft.world.item.enchantment.EnchantmentHelper")
                    .method("lambda$getAvailableEnchantmentResults$0", "(Lnet/minecraft/world/item/ItemStack;ZLnet/minecraft/core/Holder;)Z")
                    .wrap(Rgct.call(enchantment, "isPrimaryItem", canEnchant), (Object e, Object stack, Redirect.Call2<Object, Object, Object> original) ->
                            Trims.Asked.enchantable(stack, original.here().arg(2), true));
            done.add("item enchanting");
        }
        if (p.game("net/minecraft/world/item/FishingRodItem", null)) {
            // a mod's fishing rod keeps its hook out, as the game's does (Fabric's FishingHookMixin)
            rgct.target("net.minecraft.world.entity.projectile.FishingHook")
                    .method("shouldStopFishing", "(Lnet/minecraft/world/entity/player/Player;)Z")
                    .wrap(Rgct.call(STACK, "is", "(Ljava/lang/Object;)Z"), (Object stack, Object what, Redirect.Call2<Object, Object, Object> original) ->
                            Trims.Asked.rod(stack) || (Boolean) original.call(stack, what));
        }
        boolean slots = p.names("item/v1/FabricItem$Properties", "equipmentSlot") || p.calls("equipmentSlot");
        boolean damage = p.names("item/v1/FabricItem$Properties", "customDamage") || p.calls("customDamage");
        if (slots || damage) {
            rgct.target(ITEM).method("<init>", "(Lnet/minecraft/world/item/Item$Properties;)V")
                    .interceptReturn(ctx -> Trims.Made.made(ctx.arg(0), ctx.self()));
        }
        if (slots) {
            rgct.target("net.minecraft.world.entity.LivingEntity")
                    .method("getEquipmentSlotForItem", "(Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/entity/EquipmentSlot;")
                    .interceptHead(ctx -> {
                        Object slot = Trims.Made.slot(ctx.self(), ctx.arg(0));
                        if (slot != null) {
                            ctx.cancel(slot);
                        }
                    });
            done.add("item equipment slots");
        }
        if (damage) {
            rgct.target(STACK).method("hurtAndBreak", "(ILnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;)V")
                    .wrapVoid(Rgct.call(STACK, "hurtAndBreak", "(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/server/level/ServerPlayer;Ljava/util/function/Consumer;)V"),
                            (Object stack, Object amount, Object level, Object player, Object onBreak,
                             Redirect.Do5<Object, Object, Object, Object, Object> original) ->
                                    Trims.Made.hurt(stack, amount, level, player, onBreak, original.here().arg(1), original.here().arg(2),
                                            (s, a, l, pl, b) -> original.call(s, a, l, pl, b)));
            done.add("item custom damage");
        }
        if (p.names("item/v1/ItemClickBehaviorCallback")) {
            rgct.target("net.minecraft.world.inventory.AbstractContainerMenu")
                    .method("tryItemClickBehaviourOverride", "(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/inventory/ClickAction;"
                            + "Lnet/minecraft/world/inventory/Slot;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z")
                    .interceptHead(ctx -> {
                        Object r = Trims.Asked.clicked(ctx.self(), ctx.arg(0), ctx.arg(1), ctx.arg(2), ctx.arg(3), ctx.arg(4));
                        if (r != null) {
                            ctx.cancel(r);
                        }
                    });
            done.add("item click behaviour");
        }
        if (p.names("item/v1/EnchantmentEvents", "MODIFY") || p.names("item/v1/EnchantmentEvents", "MODIFY_WITH_LOOKUP")) {
            rgct.target("net.minecraft.resources.ResourceManagerRegistryLoadTask")
                    .method("lambda$load$2", "(Lnet/minecraft/resources/FileToIdConverter;Lnet/minecraft/resources/RegistryOps;"
                            + "Lnet/minecraft/resources/Identifier;Lnet/minecraft/server/packs/resources/Resource;)"
                            + "Lnet/minecraft/resources/RegistryLoadTask$PendingRegistration;")
                    .interceptReturn(ctx -> {
                        Object r = Trims.Enchanting.loaded(ctx.arg(1), ctx.arg(3), ctx.returnValue());
                        if (r != null) {
                            ctx.setReturnValue(r);
                        }
                    });
            // whether a listener changed the builder: any of its methods called (Fabric's EnchantmentBuilderMixin)
            for (String m : ENCHANTMENT_BUILDER) {
                rgct.target("net.minecraft.world.item.enchantment.Enchantment$Builder").method(m)
                        .atReturn(self -> Trims.Enchanting.touched(self));
            }
            done.add("enchantment loading");
        }
        if (client && p.names("client/item/v1/ItemTooltipCallback")) {
            rgct.target(STACK).method("getTooltipLines", "(Lnet/minecraft/world/item/Item$TooltipContext;Lnet/minecraft/world/entity/player/Player;"
                            + "Lnet/minecraft/world/item/TooltipFlag;)Ljava/util/List;")
                    .interceptReturn(ctx -> {
                        if (ctx.returnValue() != List.of()) {
                            Trims.tooltip(ctx.self(), ctx.arg(0), ctx.arg(2), ctx.returnValue());
                        }
                    });
            done.add("item tooltips");
        }
        if (p.names("item/v1/ItemComponentTooltipProviderRegistry")) {
            tooltipOrder(rgct);
            done.add("item component tooltips");
        }
        if (breaking) {
            rgct.target(MP_GAME_MODE).method("sameDestroyTarget", "(Lnet/minecraft/core/BlockPos;)Z")
                    .wrap(Rgct.call(STACK, "isSameItemSameComponents", "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)Z"),
                            (Object now, Object was, Redirect.Call2<Object, Object, Object> original) ->
                                    Trims.Client.sameTarget(now, was, (Boolean) original.call(now, was)));
        }
        if (animation) {
            rgct.target("net.minecraft.client.player.FirstPersonHandsAndItems").method("tick", "(Lnet/minecraft/client/player/LocalPlayer;)V")
                    .interceptHead(ctx -> Trims.Client.hands(ctx.self(), ctx.arg(0)));
        }
    }

    /** {@code Enchantment.Builder}'s methods: a listener calling any of them changed the builder, as Fabric counts. */
    private static final List<String> ENCHANTMENT_BUILDER = List.of("exclusiveWith", "withEffect", "withSpecialEffect", "getEffectsList", "build");

    /**
     * Where the game's tooltip passes each of its components (Fabric's ItemStackMixin): the mods'
     * components are drawn around them, in the order the registry says.
     */
    private static void tooltipOrder(Rgct rgct) {
        String details = "(Lnet/minecraft/world/item/Item$TooltipContext;Lnet/minecraft/world/item/component/TooltipDisplay;"
                + "Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/TooltipFlag;Ljava/util/function/Consumer;)V";
        rgct.target(STACK).method("addDetailsToTooltip", details)
                .atHead(self -> Trims.Tooltips.begin())
                .atReturn(self -> Trims.Tooltips.end())
                .wrapVoid(Rgct.call(STACK, "addToTooltip", "(Lnet/minecraft/core/component/DataComponentType;Lnet/minecraft/world/item/Item$TooltipContext;"
                                + "Lnet/minecraft/world/item/component/TooltipDisplay;Ljava/util/function/Consumer;Lnet/minecraft/world/item/TooltipFlag;)V"),
                        (Object stack, Object type, Object context, Object display, Object consumer, Object flag,
                         Redirect.Do6<Object, Object, Object, Object, Object, Object> original) -> {
                            Trims.Tooltips.reach(stack, type, context, display, consumer, flag);
                            original.call(stack, type, context, display, consumer, flag);
                        })
                .wrap(Rgct.call("net.minecraft.world.item.component.TooltipDisplay", "shows", "(Lnet/minecraft/core/component/DataComponentType;)Z"),
                        (Object display, Object type, Redirect.Call2<Object, Object, Object> original) -> {
                            Here h = original.here();
                            Trims.Tooltips.reach(h.self(), type, h.arg(0), h.arg(1), h.arg(4), h.arg(3));
                            return original.call(display, type);
                        })
                .interceptCall(Rgct.call(STACK, "addAttributeTooltips", "(Ljava/util/function/Consumer;"
                                + "Lnet/minecraft/world/item/component/TooltipDisplay;Lnet/minecraft/world/entity/player/Player;)V"),
                        ctx -> Trims.Tooltips.reach(ctx.self(), Trims.Tooltips.ATTRIBUTES, ctx.arg(0), ctx.arg(1), ctx.arg(4), ctx.arg(3)))
                .interceptCall(Rgct.call("net.minecraft.core.DefaultedRegistry", "getKey", "(Ljava/lang/Object;)Lnet/minecraft/resources/Identifier;"),
                        ctx -> Trims.Tooltips.reach(ctx.self(), null, ctx.arg(0), ctx.arg(1), ctx.arg(4), ctx.arg(3)))
                .wrap(Rgct.call("net.minecraft.world.item.TooltipFlag", "isAdvanced", "()Z"),
                        (Object flag, Redirect.Call1<Object, Object> original) -> {
                            Object advanced = original.call(flag);
                            if (!(Boolean) advanced) {
                                Here h = original.here();
                                Trims.Tooltips.reach(h.self(), null, h.arg(0), h.arg(1), h.arg(4), h.arg(3));
                            }
                            return advanced;
                        });
    }

    /** Keys that work only in their context ({@link Keys}): each hook where Fabric's mixin is. */
    private static void keyContexts(Rgct rgct) {
        String key = "Lcom/mojang/blaze3d/platform/InputConstants$Key;";
        String mapping = "net.minecraft.client.KeyMapping";
        Rgct.Call each = Rgct.call(mapping, "forAllKeyMappings", "(" + key + "Ljava/util/function/Consumer;)V");
        Rgct.Call set = Rgct.call(mapping, "set", "(" + key + "Z)V");
        Rgct.Call click = Rgct.call(mapping, "click", "(" + key + ")V");
        Rgct.Call heard = Rgct.call("com.mojang.blaze3d.platform.FramerateLimitTracker", "onInputReceived", "()V");
        rgct.target(mapping)
                .method("click", "(" + key + ")V")
                .wrapVoid(each, (Object k, Object what, Redirect.Do2<Object, Object> original) -> original.call(k, Keys.active(what)))
                .and()
                .method("set", "(" + key + "Z)V")
                .wrapVoid(each, (Object k, Object what, Redirect.Do2<Object, Object> original) ->
                        original.call(k, (Boolean) original.here().arg(1) ? Keys.active(what) : what))
                .and()
                .method("isDown", "()Z")
                .interceptReturn(ctx -> {
                    if ((Boolean) ctx.returnValue() && Keys.asleep(ctx.self())) {
                        ctx.setReturnValue(false);
                    }
                })
                .and()
                .method("consumeClick", "()Z")
                .interceptHead(ctx -> {
                    if (Keys.asleep(ctx.self())) {
                        ctx.cancel(false);
                    }
                })
                .and()
                .method("same", "(Lnet/minecraft/client/KeyMapping;)Z")
                .interceptReturn(ctx -> {
                    if ((Boolean) ctx.returnValue() && !Keys.conflict(ctx.self(), ctx.arg(0))) {
                        ctx.setReturnValue(false);
                    }
                });
        rgct.target("net.minecraft.client.ToggleKeyMapping").method("release", "()V")
                .wrap(Rgct.call("net.minecraft.client.ToggleKeyMapping", "isDown", "()Z"),
                        (Object k, Redirect.Call1<Object, Object> original) -> Keys.asleep(k) ? Keys.held(k) : original.call(k));
        rgct.target("net.minecraft.client.KeyboardHandler").method("keyPress", "(JILnet/minecraft/client/input/KeyEvent;)V")
                .interceptAfterCall(heard, ctx -> Keys.keyHeard((Integer) ctx.arg(1), ctx.arg(2)))
                .wrapVoid(set, (Object k, Object down, Redirect.Do2<Object, Object> original) ->
                        Keys.pressed(original.here().local("screen") != null, () -> original.call(k, down)))
                .wrapVoid(click, (Object k, Redirect.Do1<Object> original) ->
                        Keys.pressed(original.here().local("screen") != null, () -> original.call(k)));
        rgct.target("net.minecraft.client.MouseHandler").method("onButton", "(JLnet/minecraft/client/input/MouseButtonInfo;I)V")
                .interceptAfterCall(heard, ctx -> Keys.buttonHeard(ctx.arg(1), (Integer) ctx.arg(2)))
                .wrapVoid(set, (Object k, Object down, Redirect.Do2<Object, Object> original) ->
                        Keys.pressed(Keys.mouseInScreen(), () -> original.call(k, down)))
                .wrapVoid(click, (Object k, Redirect.Do1<Object> original) ->
                        Keys.pressed(Keys.mouseInScreen(), () -> original.call(k)));
    }

    private static void clientOnly(Rgct rgct, Pattern p, List<String> done) {
        boolean contexts = p.names("client/keymapping/v1/KeyMappingContext");     // they hear the screens' keys and mouse themselves
        boolean keys = contexts || p.names("client/screen/v1/ScreenKeyboardEvents");
        boolean mouse = contexts || p.names("client/screen/v1/ScreenMouseEvents");
        if (p.names("client/screen/v1/ScreenEvents") || p.names("client/screen/v1/Screens") || keys || mouse) {
            // a screen's own events are made as it's initialized: the keyboard's and the mouse's need that too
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
            Rgct.Call removed = Rgct.call(screen, "removed", "()V");
            rgct.target(gui).method("setScreen", "(L" + screen.replace('.', '/') + ";)V")
                    .interceptAfterCall(removed, ctx -> Scenes.removed(ctx.self()));
            // the screen the game had as it closes, and the loading screen while a world loads: Fabric's too
            String mc = "net.minecraft.client.Minecraft";
            rgct.target(mc).method("exitWorldAndClose", "()V")
                    .interceptAfterCall(removed, ctx -> Scenes.removed(((Minecraft) ctx.self()).gui));
            rgct.target(mc).method("doWorldLoad", "(Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;"
                            + "Lnet/minecraft/server/packs/repository/PackRepository;Lnet/minecraft/server/WorldStem;"
                            + "Ljava/util/Optional;Z)V")
                    .interceptCall(Rgct.call("net.minecraft.client.gui.screens.LevelLoadingScreen", "tick", "()V"),
                            ctx -> Scenes.tick(((Minecraft) ctx.self()).gui, true))
                    .interceptCall(Rgct.call(mc, "renderFrame", "(Z)V"),
                            ctx -> Scenes.tick(((Minecraft) ctx.self()).gui, false));
            screenDrawing(rgct, screen);
            done.add("screens");
        }
        if (keys) {
            String screen = "net.minecraft.client.gui.screens.Screen";
            String key = "Lnet/minecraft/client/input/KeyEvent;";
            String character = "Lnet/minecraft/client/input/CharacterEvent;";
            rgct.target("net.minecraft.client.KeyboardHandler").method("keyPress", "(JI" + key + ")V")
                    .wrap(Rgct.call(screen, "keyPressed", "(" + key + ")Z"),
                            (Object s, Object e, Redirect.Call2<Object, Object, Object> original) -> Scenes.keyPressed(s, e, original))
                    .wrap(Rgct.call(screen, "keyReleased", "(" + key + ")Z"),
                            (Object s, Object e, Redirect.Call2<Object, Object, Object> original) -> Scenes.keyReleased(s, e, original))
                    .and()
                    .method("charTyped", "(J" + character + ")V")
                    .wrap(Rgct.call(screen, "charTyped", "(" + character + ")Z"),
                            (Object s, Object e, Redirect.Call2<Object, Object, Object> original) -> Scenes.charTyped(s, e, original));
            done.add("screens' keys");
        }
        if (mouse) {
            String screen = "net.minecraft.client.gui.screens.Screen";
            String button = "Lnet/minecraft/client/input/MouseButtonEvent;";
            rgct.target("net.minecraft.client.MouseHandler").method("onButton", "(JLnet/minecraft/client/input/MouseButtonInfo;I)V")
                    .wrap(Rgct.call(screen, "mouseClicked", "(" + button + "Z)Z"),
                            (Object s, Object e, Object twice, Redirect.Call3<Object, Object, Object, Object> original) ->
                                    Scenes.mouseClicked(s, e, twice, original))
                    .wrap(Rgct.call(screen, "mouseReleased", "(" + button + ")Z"),
                            (Object s, Object e, Redirect.Call2<Object, Object, Object> original) -> Scenes.mouseReleased(s, e, original))
                    .and()
                    .method("handleAccumulatedMovement", "()V")
                    .wrap(Rgct.call(screen, "mouseDragged", "(" + button + "DD)Z"),
                            (Object s, Object e, Object dx, Object dy, Redirect.Call4<Object, Object, Object, Object, Object> original) ->
                                    Scenes.mouseDragged(s, e, dx, dy, original))
                    .and()
                    .method("onScroll", "(JDD)V")
                    .wrap(Rgct.call(screen, "mouseScrolled", "(DDDD)Z"),
                            (Object s, Object x, Object y, Object h, Object v, Redirect.Call5<Object, Object, Object, Object, Object, Object> original) ->
                                    Scenes.mouseScrolled(s, x, y, h, v, original));
            done.add("screens' mouse");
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
        dyes(rgct, p, done);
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
            rgct.target("net.minecraft.client.KeyMapping$Category")
                    .method("register", "(Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/KeyMapping$Category;")
                    .interceptReturn(ctx -> Keys.sortCategories());
            done.add("keys");
        }
        if (contexts) {
            keyContexts(rgct);
            done.add("keys' contexts");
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
        linings(rgct, p, done);
        levelRendering(rgct, p, done);
    }

    /**
     * Fabric API's model layers, living entities' render layers and tooltip components
     * (client/rendering/v1), each where Fabric's mixin is: {@code LayerDefinitions.createRoots}
     * right before it builds its map, the entity renderers as they're put in theirs (and the two
     * players' as they're made), {@code ClientTooltipComponent.create}'s head.
     */
    private static void linings(Rgct rgct, Pattern p, List<String> done) {
        String v1 = "client/rendering/v1/";
        if (p.names(v1 + "ModelLayerRegistry")) {
            rgct.target("net.minecraft.client.model.geom.LayerDefinitions").method("createRoots", "()Ljava/util/Map;")
                    .wrap(Rgct.call("com.google.common.collect.ImmutableMap$Builder", "build", "()Lcom/google/common/collect/ImmutableMap;"),
                            (Object builder, Redirect.Call1<Object, Object> original) -> {
                                Linings.roots(builder);
                                return original.call(builder);
                            });
            // the game's list of model layers, which a registered one joins (widen.txt), as Fabric's accessor reaches it
            rgct.target("net.minecraft.client.model.geom.ModelLayers").sesame(Rgct.Sesame.ACCESSIBLE, "ALL_MODELS");
            done.add("model layers");
        }
        if (p.names(v1 + "LivingEntityRenderLayerRegistrationCallback")) {
            String builder = "com.google.common.collect.ImmutableMap$Builder";
            rgct.target("net.minecraft.client.renderer.entity.EntityRenderers").method(entityRenderersPut(), entityRenderersPutShape())
                    .wrap(Rgct.call(builder, "put", "(Ljava/lang/Object;Ljava/lang/Object;)L" + builder.replace('.', '/') + ";"),
                            (Object b, Object type, Object renderer, Redirect.Call3<Object, Object, Object, Object> original) -> {
                                Linings.rendered(type, renderer, original.here().local("context"));
                                return original.call(b, type, renderer);
                            })
                    .and()
                    .method("createAvatarRenderers", "(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;)Ljava/util/Map;")
                    .wrap(Rgct.construct("net.minecraft.client.renderer.entity.player.AvatarRenderer",
                                    "(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;Z)V"),
                            (Object context, Object slim, Redirect.Call2<Object, Object, Object> original) -> {
                                Object renderer = original.call(context, slim);
                                Linings.rendered(net.minecraft.world.entity.EntityTypes.PLAYER, renderer, context);
                                return renderer;
                            });
            // what the registration helper calls (widen.txt), as Fabric's invoker does
            rgct.target("net.minecraft.client.renderer.entity.LivingEntityRenderer").sesame(Rgct.Sesame.ACCESSIBLE, "addLayer",
                    "(Lnet/minecraft/client/renderer/entity/layers/RenderLayer;)Z");
            done.add("render layers");
        }
        if (p.names(v1 + "ClientTooltipComponentCallback")) {
            rgct.target("net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent")
                    .method("create", "(Lnet/minecraft/world/inventory/tooltip/TooltipComponent;)"
                            + "Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipComponent;")
                    .interceptHead(ctx -> {
                        Object mine = Linings.tooltip(ctx.arg(0));
                        if (mine != null) {
                            ctx.cancel(mine);
                        }
                    });
            done.add("tooltip components");
        }
    }

    /** Where the entity renderers are put in their map: 26.3 in a lambda of {@code createEntityRenderers}, 26.4 in it (a fallback). */
    static String entityRenderersPut() {
        return "lambda$createEntityRenderers$0";
    }

    static String entityRenderersPutShape() {
        return "(Lcom/google/common/collect/ImmutableMap$Builder;Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;"
                + "Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/client/renderer/entity/EntityRendererProvider;)V";
    }

    private static final String LR = "net.minecraft.client.renderer.LevelRenderer";
    private static final String FRAME = "net.minecraft.client.renderer.feature.FeatureRenderDispatcher$PreparedFrame";
    private static final String PASS = "com.mojang.renderpearl.api.commands.RenderPass";

    /** Whether a mod names Fabric API's level extraction events (their own class, or their names in LevelRenderEvents). */
    static boolean levelExtraction(Pattern p) {
        String events = "client/rendering/v1/level/LevelRenderEvents";
        return p.names("client/rendering/v1/level/LevelExtractionEvents")
                || p.names(events, "AFTER_BLOCK_OUTLINE_EXTRACTION") || p.names(events, "END_EXTRACTION");
    }

    /** Whether a mod names one of Fabric API's level rendering events (LevelRenderEvents' own). */
    static boolean levelRender(Pattern p) {
        for (String e : List.of("BEFORE_BLOCK_OUTLINE", "BEFORE_GIZMOS", "COLLECT_SUBMITS", "BEFORE_RENDER_PASS", "START_MAIN",
                "AFTER_OPAQUE_TERRAIN", "AFTER_SOLID_FEATURES", "AFTER_TRANSLUCENT_FEATURES", "BEFORE_TRANSLUCENT_TERRAIN",
                "AFTER_TRANSLUCENT_TERRAIN", "END_MAIN", "AFTER_RENDER_PASS")) {
            if (p.names("client/rendering/v1/level/LevelRenderEvents", e)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Fabric API's level events (client/rendering/v1/level), each where Fabric's LevelExtractorMixin
     * and LevelRendererMixin have it. The extraction's at {@code LevelExtractor.extract} (its head
     * prepares what they're told, its return ends it) and {@code extractBlockOutline}'s return. The
     * drawing's: the features submitted ({@code submitFeatures}: its head prepares the frame, its
     * pose stack is kept, the block outline asked before it's submitted, then the gizmos, and at its
     * return the mods' submits collected), the sections prepared, then the main pass (made, opaque
     * terrain, solid features, translucent features and terrain, its close), and with improved
     * transparency each stage's translucent terrain and features. The game's shapes differ between
     * 26.3 and 26.4: each place named by a method here, 26.4's by a fallback.
     */
    static void levelRendering(Rgct rgct, Pattern p, List<String> done) {
        if (levelExtraction(p)) {
            String extractor = "net.minecraft.client.renderer.extract.LevelExtractor";
            rgct.target(extractor).method("extract", "(Lnet/minecraft/client/DeltaTracker;Lnet/minecraft/client/Camera;F)V")
                    .interceptHead(ctx -> Tapestry.extracting(ctx.self(), ctx.arg(0)))
                    .interceptReturn(ctx -> Tapestry.extracted())
                    .and()
                    .method("extractBlockOutline", "(Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/state/level/LevelRenderState;)V")
                    .interceptReturn(ctx -> Tapestry.outlineExtracted());
            // what the extraction's context reads of the extractor (widen.txt), as Fabric's mixin shadows it
            rgct.target(extractor).sesame(Rgct.Sesame.ACCESSIBLE, "level").sesame(Rgct.Sesame.ACCESSIBLE, "levelRenderState");
            done.add("level extraction");
        }
        if (!levelRender(p)) {
            return;
        }
        String state = "Lnet/minecraft/client/renderer/state/level/LevelRenderState;";
        String collector = "Lnet/minecraft/client/renderer/SubmitNodeCollector;";
        rgct.target(LR).method("submitFeatures", "(" + state + collector + "Z)V")
                .interceptHead(ctx -> Tapestry.prepare(ctx.self(), ctx.arg(0), ctx.arg(1)))
                .modifyResult(Rgct.construct("com.mojang.blaze3d.vertex.PoseStack", "()V"), (Redirect.Modify<Object>) ps -> Tapestry.poseStack(ps))
                .interceptCall(Rgct.call(LR, "finalizeGizmoCollection", "()V"), ctx -> Tapestry.gizmos())
                .interceptReturn(ctx -> Tapestry.collected())
                .and()
                .method("submitBlockOutline", "(Lcom/mojang/blaze3d/vertex/PoseStack;" + collector + state + ")V")
                .interceptCall(Rgct.harvest("net.minecraft.client.renderer.state.level.CameraRenderState", "pos", "Lnet/minecraft/world/phys/Vec3;"),
                        ctx -> {
                            if (!Tapestry.outline()) {
                                ctx.cancel();
                            }
                        })
                .and()
                .method("frameHasAlwaysOnTopGizmos", "()Z")
                .interceptReturn(ctx -> ctx.setReturnValue(Tapestry.alwaysOnTop((Boolean) ctx.returnValue())))
                .and()
                .method("prepareChunkRenders", "(Lorg/joml/Matrix4fc;Z)Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;")
                .interceptReturn(ctx -> Tapestry.sections(ctx.returnValue()))
                .and()
                .method("prepareChunkRendersIndirect", "(Lorg/joml/Matrix4fc;Z)Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;")
                .interceptReturn(ctx -> Tapestry.sections(ctx.returnValue()))
                .and()
                .method("lambda$addMainPass$0", mainPass())
                .interceptCall(Rgct.call("com.mojang.renderpearl.api.commands.CommandEncoder", "createRenderPass", createRenderPass()),
                        ctx -> Tapestry.beforePass())
                .wrapVoid(Rgct.call(PASS, "close", "()V").encore(0), (Object pass, Redirect.Do1<Object> original) ->
                        Tapestry.endMain(() -> original.call(pass)))
                .and()
                .method("executeSolid", executeShape())
                .wrapManyVoid(Rgct.call("net.minecraft.client.renderer.chunk.ChunkSectionsToRender", "renderGroup", renderGroup()),
                        new Tapestry.Terrain(Tapestry.Terrain.OPAQUE, 2, -1))
                .interceptAfterCall(Rgct.call(FRAME, "executeSolid", "(L" + PASS.replace('.', '/') + ";)V"), ctx -> Tapestry.solidFeatures())
                .and()
                .method("executeClassicTransparency", executeShape())
                .interceptAfterCall(Rgct.call(FRAME, "executeTranslucent", "(L" + PASS.replace('.', '/') + ";)V"),
                        ctx -> Tapestry.translucentFeatures())
                .wrapManyVoid(Rgct.call("net.minecraft.client.renderer.chunk.ChunkSectionsToRender", "renderGroup", renderGroup()),
                        new Tapestry.Terrain(Tapestry.Terrain.TRANSLUCENT, -1, -1))
                .and()
                .method("executeOit", executeOit())
                .wrapVoid(Rgct.call(FRAME, "executeOit", "(Lnet/minecraft/client/renderer/oit/OitStage;L" + PASS.replace('.', '/') + ";)V"),
                        (Object frame, Object stage, Object pass, Redirect.Do3<Object, Object, Object> original) ->
                                Tapestry.stageFeatures(stage, pass, () -> original.call(frame, stage, pass)));
        oitTerrain(rgct);
        done.add("level rendering");
    }

    /** The main pass's lambda in {@code addMainPass} (26.4's takes its arguments in another order: a fallback). */
    static String mainPass() {
        return "(Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;ZLnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;"
                + "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;ZZ)V";
    }

    /** {@code CommandEncoder.createRenderPass} as the main pass makes it (26.4's with a layout: a fallback). */
    static String createRenderPass() {
        return "(Ljava/util/function/Supplier;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/Optional;"
                + "Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/renderpearl/api/commands/RenderPass;";
    }

    /** {@code executeSolid} and {@code executeClassicTransparency} (26.4's with the fog's textures: a fallback). */
    static String executeShape() {
        return "(Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;"
                + "Lcom/mojang/renderpearl/api/commands/RenderPass;)V";
    }

    /** {@code ChunkSectionsToRender.renderGroup}: the object, the group, then the pass (so in 26.4's too). */
    static String renderGroup() {
        return "(Lnet/minecraft/client/renderer/chunk/ChunkSectionLayerGroup;Lcom/mojang/renderpearl/api/commands/RenderPass;"
                + "Lcom/mojang/renderpearl/api/textures/GpuSampler;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Z)V";
    }

    /** {@code LevelRenderer.executeOit}. */
    static String executeOit() {
        return "(Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;)V";
    }

    /**
     * With improved transparency, each stage's translucent terrain. 26.3 draws it with
     * {@code ChunkSectionsToRender.renderOit}, whose passes are its own (none is told: the
     * context's pass is null); 26.4 in the stage's pass, with {@code renderLayers} (a fallback).
     */
    static void oitTerrain(Rgct rgct) {
        rgct.target(LR).method("executeOit", executeOit())
                .wrapManyVoid(Rgct.call("net.minecraft.client.renderer.chunk.ChunkSectionsToRender", "renderOit",
                                "(Lcom/mojang/renderpearl/api/textures/GpuSampler;Lnet/minecraft/client/renderer/oit/OitStage;"
                                        + "Lnet/minecraft/client/renderer/oit/OitRenderPassProvider$Parameters;"
                                        + "Lcom/mojang/renderpearl/api/textures/GpuTextureView;Lcom/mojang/renderpearl/api/textures/GpuTextureView;)V"),
                        new Tapestry.Terrain(Tapestry.Terrain.STAGE, -1, 2));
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

    /** Whether a mod names Fabric API's recipe sync: its payloads, and the datapack sync it rides on, are then wanted. */
    private static boolean recipeSync(Pattern p) {
        return p.names("recipe/v1/sync/RecipeSynchronization") || p.names("recipe/v1/sync/SynchronizedRecipes")
                || p.names("client/recipe/v1/sync/ClientRecipeSynchronizedEvent")
                || p.names("recipe/v1/FabricRecipeAccess") || p.names("recipe/v1/FabricRecipeManager");
    }

    /**
     * Fabric API's recipe sync: the server keeps what each client said it reads while configuring;
     * the client says it as it answers the known packs, and keeps the synced recipes with its recipe
     * container when the game replaces it. The rest rides on the payloads and the datapack sync.
     */
    private static void recipes(Rgct rgct, Pattern p, boolean client, List<String> done) {
        if (!recipeSync(p)) {
            return;
        }
        rgct.target("net.minecraft.server.network.ServerCommonPacketListenerImpl")
                .method("handleCustomPayload", "(Lnet/minecraft/network/protocol/common/ServerboundCustomPayloadPacket;)V")
                .interceptHead(ctx -> {
                    if (Swatches.configured(ctx.self(), ctx.arg(0))) {
                        ctx.cancel();
                    }
                });
        // the sync's channels are said in the handshake: wired by then, even if no mod asked yet
        ANNOUNCING.add(client ? () -> Swatches.Client.wire() : () -> Swatches.wire());
        if (client) {
            rgct.target("net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl")
                    .method("handleSelectKnownPacks", "(Lnet/minecraft/network/protocol/configuration/ClientboundSelectKnownPacks;)V")
                    .atReturn(self -> Swatches.Client.configuring(self));
            rgct.target("net.minecraft.client.multiplayer.ClientPacketListener")
                    .method("handleUpdateRecipes", "(Lnet/minecraft/network/protocol/game/ClientboundUpdateRecipesPacket;)V")
                    .interceptHead(ctx -> Swatches.Client.replacing(ctx.self()))
                    .interceptReturn(ctx -> Swatches.Client.replaced(ctx.self()));
        }
        done.add("recipe sync");
    }

    /**
     * Fabric API's message events (its message module): the server's broadcasts and chat decorator,
     * the client's chat, game messages, titles, and what it sends, each where Fabric's mixins are.
     */
    private static void messages(Rgct rgct, Pattern p, boolean client, List<String> done) {
        String list = "net.minecraft.server.players.PlayerList";
        String chat = "Lnet/minecraft/network/chat/PlayerChatMessage;";
        String bound = "Lnet/minecraft/network/chat/ChatType$Bound;";
        if (p.names("message/v1/ServerMessageEvents")) {
            rgct.target(list)
                    .method("broadcastChatMessage", "(" + chat + SERVER_PLAYER_D + bound + ")V")
                    .interceptHead(ctx -> {
                        if (!Tidings.chatBroadcast(ctx.arg(0), ctx.arg(1), ctx.arg(2))) {
                            ctx.cancel();
                        }
                    })
                    .and()
                    .method("broadcastSystemMessage", "(Lnet/minecraft/network/chat/Component;Ljava/util/function/Function;Z)V")
                    .interceptHead(ctx -> {
                        if (!Tidings.gameBroadcast(ctx.self(), ctx.arg(0), ctx.arg(2))) {
                            ctx.cancel();
                        }
                    })
                    .and()
                    .method("broadcastChatMessage", "(" + chat + "Lnet/minecraft/commands/CommandSourceStack;" + bound + ")V")
                    .interceptHead(ctx -> {
                        if (!Tidings.commandBroadcast(ctx.arg(0), ctx.arg(1), ctx.arg(2))) {
                            ctx.cancel();
                        }
                    });
            done.add("server messages");
        }
        if (p.names("message/v1/ServerMessageDecoratorEvent")) {
            rgct.target(SERVER).method("getChatDecorator", "()Lnet/minecraft/network/chat/ChatDecorator;")
                    .interceptReturn(ctx -> ctx.setReturnValue(Tidings.decorator()));
            done.add("chat decorators");
        }
        if (!client) {
            return;
        }
        String listener = "net.minecraft.client.multiplayer.chat.ChatListener";
        String getChat = "()Lnet/minecraft/client/gui/components/ChatComponent;";
        if (p.names("client/message/v1/ClientReceiveMessageEvents")) {
            // a player's message as it reaches the chat (the second time, its filtered text), the decorated
            // text Fabric's @Local finds there (26.3's parameter of that name, 26.4's local); a disguised one first thing
            Rgct.Call shown = Rgct.call("net.minecraft.client.gui.Hud", "getChat", getChat);
            String show = "(" + bound + chat + "Lnet/minecraft/network/chat/Component;Lcom/mojang/authlib/GameProfile;ZLjava/time/Instant;)Z";
            rgct.target(listener).method("showMessageToPlayer", show)
                    .interceptCall(shown, 0, ctx -> {
                        if (!Tidings.chat(ctx.local("decoratedMessage"), ctx.arg(1), ctx.arg(3), ctx.arg(0), ctx.arg(5))) {
                            ctx.cancel(false);
                        }
                    })
                    .interceptCall(shown, 1, ctx -> {
                        if (!Tidings.chat(Tidings.decorate(ctx.arg(0), ctx.local("filteredContent")), ctx.arg(1), ctx.arg(3),
                                ctx.arg(0), ctx.arg(5))) {
                            ctx.cancel(false);
                        }
                    })
                    .and()
                    .method("lambda$handleDisguisedChatMessage$0", "(" + bound + "Lnet/minecraft/network/chat/Component;Ljava/time/Instant;)Z")
                    .interceptHead(ctx -> {
                        if (!Tidings.chat(Tidings.decorate(ctx.arg(0), ctx.arg(1)), null, null, ctx.arg(0), ctx.arg(2))) {
                            ctx.cancel(false);
                        }
                    })
                    .and()
                    .method("handleSystemMessage", "(Lnet/minecraft/network/chat/Component;Z)V")
                    .interceptHead(ctx -> {
                        Object m = Tidings.game(ctx.arg(0), false);
                        if (m == null) {
                            ctx.cancel();
                        } else {
                            ctx.setArg(0, m);
                        }
                    })
                    .and()
                    .method("handleOverlay", "(Lnet/minecraft/network/chat/Component;)V")
                    .interceptHead(ctx -> {
                        Object m = Tidings.game(ctx.arg(0), true);
                        if (m == null) {
                            ctx.cancel();
                        } else {
                            ctx.setArg(0, m);
                        }
                    });
            String cpl = "net.minecraft.client.multiplayer.ClientPacketListener";
            String component = "(Lnet/minecraft/network/chat/Component;)V";
            rgct.target(cpl)
                    .method("setTitleText", "(Lnet/minecraft/network/protocol/game/ClientboundSetTitleTextPacket;)V")
                    .wrapVoid(Rgct.call(HUD, "setTitle", component),
                            (Object hud, Object title, Redirect.Do2<Object, Object> original) -> Tidings.title(hud, title, original))
                    .and()
                    .method("setSubtitleText", "(Lnet/minecraft/network/protocol/game/ClientboundSetSubtitleTextPacket;)V")
                    .wrapVoid(Rgct.call(HUD, "setSubtitle", component),
                            (Object hud, Object title, Redirect.Do2<Object, Object> original) -> Tidings.subtitle(hud, title, original))
                    .and()
                    .method("handleTitlesClear", "(Lnet/minecraft/network/protocol/game/ClientboundClearTitlesPacket;)V")
                    .interceptCall(Rgct.call(HUD, "clearTitles", "()V"), ctx -> Tidings.titlesCleared(ctx.arg(0)));
            done.add("messages received");
        }
        if (p.names("client/message/v1/ClientSendMessageEvents")) {
            rgct.target("net.minecraft.client.multiplayer.ClientPacketListener")
                    .method("sendChat", "(Ljava/lang/String;)V")
                    .interceptHead(ctx -> {
                        String m = Tidings.sendChat(ctx.arg(0));
                        if (m == null) {
                            ctx.cancel();
                        } else {
                            ctx.setArg(0, m);
                        }
                    })
                    .and()
                    .method("sendCommand", "(Ljava/lang/String;)V")
                    .interceptHead(ctx -> {
                        String c = Tidings.sendCommand(ctx.arg(0));
                        if (c == null) {
                            ctx.cancel();
                        } else {
                            ctx.setArg(0, c);
                        }
                    });
            done.add("messages sent");
        }
    }

    /**
     * A screen's drawing, the four moments ScreenEvents has, where Fabric API's mixins have them (javap'd):
     * before and after around the {@code Gui}'s drawing of its screen only (not the loading overlay's, which
     * draws the screen behind it); after the background and after the foreground inside the screen's drawing,
     * the foreground not for a container screen, which has it inside its own drawing instead: after its contents
     * (before the carried item), and a recipe book screen's after its book. 26.4 draws without the mouse and the
     * delta: a fallback.
     */
    static void screenDrawing(Rgct rgct, String screen) {
        String draw = "(" + GGE + "IIF)V";
        rgct.target("net.minecraft.client.gui.Gui").method("extractRenderState", "(Lnet/minecraft/client/DeltaTracker;ZZ)V")
                .wrapVoid(Rgct.call(screen, "extractRenderStateWithTooltipAndSubtitles", draw),
                        (Object s, Object g, Object x, Object y, Object d, Redirect.Do5<Object, Object, Object, Object, Object> original) -> {
                            Scenes.extract(0, s, g, x, y, d);
                            original.call(s, g, x, y, d);
                            Scenes.extract(3, s, g, x, y, d);
                        });
        rgct.target(screen).method("extractRenderStateWithTooltipAndSubtitles", draw)
                .interceptAfterCall(Rgct.call(screen, "extractBackground", draw),
                        ctx -> Scenes.extract(1, ctx.self(), ctx.arg(0), ctx.arg(1), ctx.arg(2), ctx.arg(3)))
                .interceptAfterCall(Rgct.call(screen, "extractRenderState", draw),
                        ctx -> Scenes.extract(4, ctx.self(), ctx.arg(0), ctx.arg(1), ctx.arg(2), ctx.arg(3)));
        String container = "net.minecraft.client.gui.screens.inventory.AbstractContainerScreen";
        rgct.target(container).method("extractRenderState", draw)
                .interceptAfterCall(Rgct.call(container, "extractContents", draw),
                        ctx -> Scenes.extract(2, ctx.self(), ctx.arg(0), ctx.arg(1), ctx.arg(2), ctx.arg(3)));
        rgct.target("net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen").method("extractRenderState", draw)
                .interceptAfterCall(Rgct.call("net.minecraft.client.gui.screens.recipebook.RecipeBookComponent", "extractRenderState", draw),
                        ctx -> Scenes.extract(2, ctx.self(), ctx.arg(0), ctx.arg(1), ctx.arg(2), ctx.arg(3)));
    }

    /**
     * Fabric API's fluid rendering (whole) and blocks' tints by factory ({@code BlockColorRegistry}),
     * where Fabric's mixins put them (read from its jar; the same in 26.3 and 26.4).
     */
    static void dyes(Rgct rgct, Pattern p, List<String> done) {
        if (p.namesUnder("client/render/fluid/v1/")) {
            String renderer = "net.minecraft.client.renderer.block.FluidRenderer";
            rgct.target(renderer).method("tesselate", "(Lnet/minecraft/client/renderer/block/BlockAndTintGetter;"
                            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/client/renderer/block/FluidRenderer$Output;"
                            + "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/material/FluidState;)V")
                    .interceptHead(ctx -> {
                        if (Dyes.tesselate((net.minecraft.client.renderer.block.FluidRenderer) ctx.self(),
                                (BlockAndTintGetter) ctx.arg(0), (BlockPos) ctx.arg(1),
                                (net.minecraft.client.renderer.block.FluidRenderer.Output) ctx.arg(2), (BlockState) ctx.arg(3),
                                (net.minecraft.world.level.material.FluidState) ctx.arg(4))) {
                            ctx.cancel();
                        }
                    })
                    // the block beside shows the overlay: Fabric's question (glass-like and leaves, or as set) for the game's first
                    .wrap(Rgct.instanceOf("net.minecraft.world.level.block.HalfTransparentBlock"),
                            (Object block, Redirect.Call1<Object, Boolean> original) -> Dyes.overlaid(block));
            // around the whole (static) method, as Fabric's @WrapMethod: what others' hooks inside made (MiracleToolChain's
            // created fluids) is what the registered models join; a return value set beside theirs would clash
            rgct.target("net.minecraft.client.renderer.block.FluidStateModelSet")
                    .method("bake", "(Lnet/minecraft/client/resources/model/sprite/MaterialBaker;)Ljava/util/Map;")
                    .wrapMethod((Object baker, Redirect.Call1<Object, Object> original) -> Dyes.baked(original.call(baker), baker));
            done.add("fluid rendering");
        }
        if (p.names("client/rendering/v1/BlockColorRegistry")) {
            rgct.target("net.minecraft.client.color.block.BlockColors")
                    .method("createDefault", "()Lnet/minecraft/client/color/block/BlockColors;")
                    .interceptReturn(ctx -> Dyes.colors(ctx.returnValue()));
            String mbr = "net.minecraft.client.renderer.block.ModelBlockRenderer";
            rgct.target(mbr).method("computeTintColor", "(Lnet/minecraft/client/renderer/block/BlockAndTintGetter;"
                            + "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;I)I")
                    .interceptAfterCall(Rgct.sow(mbr, "tintSourcesInitialized", "Z"),
                            ctx -> Dyes.tints(ctx.self(), ctx.arg(0), ctx.arg(1), ctx.arg(2)));
            // what Dyes reads of the renderer, as Fabric's mixin shadows it (widen.txt)
            rgct.target(mbr).sesame(Rgct.Sesame.ACCESSIBLE, "tintSources").sesame(Rgct.Sesame.ACCESSIBLE, "computedTintValues");
            done.add("blocks' tints by factory");
        }
    }
}
