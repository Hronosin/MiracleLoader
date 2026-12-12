package net.fabricmc.fabric.api.client.rendering.v1;

import io.github.hronosin.miracle.embroidery.Pip;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a mod's picture-in-picture renderer (what draws
 * an entity, a model or a map into the GUI), made with the game's own when its GUI renderer is.
 */
public final class PictureInPictureRendererRegistry {

    private PictureInPictureRendererRegistry() {
    }

    /** {@code factory} makes the renderer once, when the game makes its GUI renderer: register before. */
    public static void register(Factory factory) {
        Pip.register(factory);
    }

    @FunctionalInterface
    public interface Factory {
        PictureInPictureRenderer<?> createRenderer(Context context);
    }

    public interface Context {
        Minecraft minecraft();
    }
}
