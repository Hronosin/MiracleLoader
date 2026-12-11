package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.rgct.Rgct;

/** 26.4: container screens draw their labels in extractLabels(GuiGraphicsExtractor), without the mouse. */
final class Easel {

    static void install(Rgct rgct) {
        rgct.target("net.minecraft.client.gui.screens.inventory.AbstractContainerScreen")
                .method("extractLabels", "(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V")
                .interceptReturn(ctx -> Brush.caption(ctx.self(), ctx.arg(0)));
    }
}
