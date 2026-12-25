package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.rgct.Rgct;
import io.github.hronosin.miracle.toolchain.Scripture;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarFile;

/**
 * Miracle Embroidery: Fabric API, stitched back in MiracleLoader's thread. The API's classes are
 * the ones Fabric mods call; inside, RGCT. At startup it reads the translated Fabric mods' jars for
 * what of the API they name, and stitches only that into the game.
 */
public final class Embroidery implements MiracleMod {

    /**
     * Whether a mod uses Fabric API's convention tags (or a tag's name): then Embroidery's jar
     * brings the module's tags ({@code data/c/tags/}) and their names ({@code assets/fabric-convention-tags-v2/lang/}),
     * as Fabric API's jar does.
     */
    private static volatile boolean conventionTags;

    /** Where OPWGB leaves its plan: a jar that has one is a translated Fabric mod. */
    private static final String PLAN = "META-INF/opwgb/plan.txt";

    @Override
    public void transform(Rgct rgct) {
        List<Path> fabric = new ArrayList<>();
        for (Mods.Mod m : Mods.all()) {
            if (!m.id().equals(rgct.modId()) && translated(m.jar())) {
                fabric.add(m.jar());
            }
        }
        Pattern pattern = Pattern.of(fabric);
        if (fabric.isEmpty()) {
            return;
        }
        List<String> done = new ArrayList<>(Stitches.install(rgct, pattern, Mods.game().client()));
        if (pattern.namesUnder("tag/convention/") || pattern.names("tag/FabricTagKey")
                || pattern.game("net/minecraft/tags/TagKey", "getName") || pattern.game("net/minecraft/tags/TagKey", "getTranslationKey")) {
            conventionTags = true;
            done.add("convention tags");
        }
        int injected = Injects.apply(rgct, pattern, Mods.game().client());
        if (injected > 0) {
            done.add(injected + " interface(s) of Fabric API's in the game's classes");
        }
        int opened = Opens.apply(rgct, pattern);
        if (opened > 0) {
            done.add(opened + " thing(s) of the game opened as Fabric API opens them");
        }
        System.out.println("[Embroidery] for " + fabric.size() + " Fabric mod(s): "
                + (done.isEmpty() ? "nothing of the game to stitch" : String.join(", ", done)));
    }

    @Override
    public void onLaunch() {
        if (conventionTags) {
            Scripture.reveal();
        }
    }

    private static boolean translated(Path jar) {
        if (jar == null) {
            return false;
        }
        try (JarFile jf = new JarFile(jar.toFile())) {
            return jf.getJarEntry(PLAN) != null;
        } catch (IOException e) {
            return false;
        }
    }
}
