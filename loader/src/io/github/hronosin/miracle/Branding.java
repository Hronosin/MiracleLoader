package io.github.hronosin.miracle;

import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;
import io.github.hronosin.miracle.rgct.TransformRegistry;

/**
 * What the game says it runs (since 1.42): its brand is {@code miracle}, the client's and the
 * server's, as Fabric's is {@code fabric}, so a client knows the server isn't vanilla (JEI asks), and
 * the title screen says MiracleLoader's version next to the game's, with what runs alongside (OPWGB:
 * "FabricMC via OPWGB", see {@link Mods#alongside}). Installed before the mods' transforms, under
 * the name {@code miracle}. {@code -Dmiracle.brand=vanilla} (or any word) for another.
 */
@io.github.hronosin.miracle.api.Internal
public final class Branding {

    static final String ID = "miracle";

    private Branding() {
    }

    /** The brand: {@code miracle}, unless {@code -Dmiracle.brand} says. */
    public static String brand() {
        return System.getProperty("miracle.brand", ID);
    }

    /** The title screen's version line: the game's version, then ours, then what runs alongside. */
    public static String version(String game) {
        StringBuilder s = new StringBuilder(game).append(" · MiracleLoader ").append(MiracleMain.VERSION);
        for (String a : Mods.alongside()) {
            s.append(" · ").append(a);
        }
        return s.toString();
    }

    /** Only on classes this game has: a dedicated server has no client's, and an obfuscated title screen isn't named so. */
    static void install(TransformRegistry registry, java.util.function.Predicate<String> has) {
        Rgct rgct = registry.viewFor(ID);
        // both kept by name in every version, obfuscated or not
        if (has.test("net.minecraft.client.ClientBrandRetriever")) {
            rgct.target("net.minecraft.client.ClientBrandRetriever").method("getClientModName", "()Ljava/lang/String;")
                    .replaceBody("io/github/hronosin/miracle/Branding", "brand", "()Ljava/lang/String;", false);
        }
        if (has.test("net.minecraft.server.MinecraftServer")) {
            rgct.target("net.minecraft.server.MinecraftServer").method("getServerModName", "()Ljava/lang/String;")
                    .replaceBody("io/github/hronosin/miracle/Branding", "brand", "()Ljava/lang/String;", false);
        }
        if (has.test("net.minecraft.client.gui.screens.TitleScreen") && has.test("net.minecraft.WorldVersion")) {
            rgct.target("net.minecraft.client.gui.screens.TitleScreen").method("extractRenderState")
                    .wrap(Rgct.call("net.minecraft.WorldVersion", "name", "()Ljava/lang/String;"),
                            (Redirect.WrapCall1<Object, String>) (v, original) -> version(original.call(v)));
        }
    }
}
