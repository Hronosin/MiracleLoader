package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;

/** 26.4: the creative screen's tab bars, and the client registry the particle providers go in. */
final class Gussets {

    /** 26.4's screen asks the game for every tab once, as it makes its tab bars: the page's instead. */
    static void tabsOnScreen(Rgct rgct) {
        rgct.target("net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen").method("init", "()V")
                .wrap(Rgct.call("net.minecraft.world.item.CreativeModeTabs", "tabs", "()Ljava/util/List;"),
                        (Redirect.Call0<Object> original) -> Racks.onScreen());
    }

    /**
     * 26.4: the mods' providers go in the client's registry of particle providers before it freezes
     * (after the mods start), or at the latest as the game reads it.
     */
    static void particles(Rgct rgct) {
        rgct.target("net.minecraft.core.registries.BuiltinRegistryBuilder").method("freeze", "()V")
                .atHead(self -> Motes.flush(null));
        rgct.target("net.minecraft.client.particle.ParticleResources").method("buildProviderLookup", "()Ljava/util/Map;")
                .interceptHead(ctx -> Motes.flush(null));
    }
}
