package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.rgct.Here;
import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;

import java.util.List;

/**
 * Where Fabric API's creative tab, menu and particle provider modules meet the game: the creative
 * tabs' contents and pages ({@link Shelves}, {@link Racks}), the menus opened with data
 * ({@link Sleeves}), the mods' particle providers ({@link Motes}). Each only when a mod names it.
 * No game type here: this runs while the game's classes are being transformed. The pieces that
 * differ in 26.4 are its fallback.
 */
final class Gussets {

    private static final String TAB = "net.minecraft.world.item.CreativeModeTab";
    private static final String TABS = "net.minecraft.world.item.CreativeModeTabs";
    private static final String SCREEN = "net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen";
    private static final String GGE = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;";

    private Gussets() {
    }

    static void install(Rgct rgct, Pattern p, boolean client, List<String> done) {
        if (creativeTabs(p)) {
            rgct.target(TAB).method("buildContents", "(Lnet/minecraft/world/item/CreativeModeTab$ItemDisplayParameters;)V")
                    .interceptReturn(ctx -> Shelves.built(ctx.self(), ctx.arg(0)));
            rgct.target(TABS).method("validate", "()V")
                    .interceptHead(ctx -> {
                        Shelves.place();
                        ctx.cancel();
                    });
            if (client) {
                pages(rgct);
            }
            done.add("creative tabs");
        }
        if (p.namesUnder("menu/v1/")) {
            menus(rgct, client);
            done.add("menus with data");
        }
        if (client && p.names("client/particle/v1/ParticleProviderRegistry")) {
            particles(rgct);
            done.add("particle providers");
        }
    }

    /** Whether a mod names Fabric's creative tabs, or makes a tab of its own (the pages place it). */
    static boolean creativeTabs(Pattern p) {
        return p.namesUnder("creativetab/v1/") || p.namesUnder("client/creativetab/v1/")
                || p.game("net/minecraft/world/item/CreativeModeTab", "builder");
    }

    /** Whether the payloads are wanted for the menus (Fabric's open-screen payload). */
    static boolean payloads(Pattern p) {
        return p.namesUnder("menu/v1/");
    }

    /** The creative inventory's pages: its tabs those of the page on screen, the buttons and keys that turn them. */
    private static void pages(Rgct rgct) {
        rgct.target(SCREEN).method("<init>", "(Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/world/flag/FeatureFlagSet;Z)V")
                .atReturn(self -> Racks.constructed());
        rgct.target(SCREEN).method("selectTab", "(L" + TAB.replace('.', '/') + ";)V")
                .interceptHead(ctx -> {
                    if (!Racks.selectable(ctx.arg(0))) {
                        ctx.cancel();
                    }
                });
        rgct.target(SCREEN).method("keyPressed", "(Lnet/minecraft/client/input/KeyEvent;)Z")
                .interceptHead(ctx -> {
                    if (Racks.key(ctx.self(), ctx.arg(0))) {
                        ctx.cancel(true);
                    }
                });
        rgct.target(SCREEN).method("init", "()V")
                .interceptAfterCall(Rgct.call("net.minecraft.client.gui.components.EditBox", "setTextColor", "(I)V"),
                        ctx -> Racks.buttons(ctx.self()));
        tabsOnScreen(rgct);
    }

    /** 26.3's screen asks the game for every tab where it draws and clicks them: the page's instead. */
    static void tabsOnScreen(Rgct rgct) {
        String event = "Lnet/minecraft/client/input/MouseButtonEvent;";
        for (String[] m : new String[][] {
                {"mouseClicked", "(" + event + "Z)Z"},
                {"mouseReleased", "(" + event + ")Z"},
                {"extractRenderState", "(" + GGE + "IIF)V"},
                {"extractBackground", "(" + GGE + "IIF)V"}}) {
            rgct.target(SCREEN).method(m[0], m[1])
                    .wrap(Rgct.call(TABS, "tabs", "()Ljava/util/List;"), (Redirect.Call0<Object> original) -> Racks.onScreen());
        }
    }

    /**
     * {@code ServerPlayer.openMenu}: the open menu closed as the provider says, and Fabric's payload
     * sent instead of the game's packet for an extended provider. The client opens what it gets.
     */
    private static void menus(Rgct rgct, boolean client) {
        // ExtendedMenuType calls the game's private constructor, as Fabric API's access widener opens it
        rgct.target("net.minecraft.world.inventory.MenuType").sesame(Rgct.Sesame.ACCESSIBLE, "<init>",
                "(Lnet/minecraft/world/inventory/MenuType$MenuSupplier;Lnet/minecraft/world/flag/FeatureFlagSet;)V");
        rgct.target("net.minecraft.server.level.ServerPlayer").method("openMenu", "(Lnet/minecraft/world/MenuProvider;)Ljava/util/OptionalInt;")
                .wrapVoid(Rgct.call("net.minecraft.server.level.ServerPlayer", "closeContainer", "()V"),
                        (Object player, Redirect.Do1<Object> original) ->
                                Sleeves.closing(player, original.here().arg(0), () -> original.call(player)))
                .wrapVoid(Rgct.call("net.minecraft.server.network.ServerGamePacketListenerImpl", "send",
                                "(Lnet/minecraft/network/protocol/Packet;)V"),
                        (Object listener, Object packet, Redirect.Do2<Object, Object> original) -> {
                            Here here = original.here();
                            Sleeves.opening(here.self(), here.arg(0), here.local("menu"), () -> original.call(listener, packet));
                        });
        // the payload's codec is there before the server's first one arrives
        Stitches.ANNOUNCING.add(client ? () -> Sleeves.Client.wire() : () -> Sleeves.wire());
    }

    /** 26.3: the particle resources made, with the mods' providers (and later ones straight in). */
    static void particles(Rgct rgct) {
        rgct.target("net.minecraft.client.particle.ParticleResources").method("registerProviders", "()V")
                .atReturn(self -> Motes.flush(self));
    }
}
