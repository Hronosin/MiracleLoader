package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.rgct.Here;
import net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Mods' picture-in-picture renderers, made with the game's when its GUI renderer is. */
public final class Pip {

    private static final List<PictureInPictureRendererRegistry.Factory> FACTORIES = new CopyOnWriteArrayList<>();

    private Pip() {
    }

    public static void register(PictureInPictureRendererRegistry.Factory factory) {
        FACTORIES.add(java.util.Objects.requireNonNull(factory, "factory"));
    }

    /** The game's list of renderers (the GameRenderer's constructor makes it), with the mods' after. */
    static List<?> extend(List<?> list, Here here) {
        if (FACTORIES.isEmpty()) {
            return list;
        }
        Minecraft mc = (Minecraft) here.arg(0);
        List<PictureInPictureRenderer<?>> out = new ArrayList<>();
        for (Object r : list) {
            out.add((PictureInPictureRenderer<?>) r);
        }
        PictureInPictureRendererRegistry.Context context = () -> mc;
        for (PictureInPictureRendererRegistry.Factory f : FACTORIES) {
            out.add(f.createRenderer(context));
        }
        return List.copyOf(out);
    }
}
