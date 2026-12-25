package net.minecraft.client.gui.screens;

import net.minecraft.WorldVersion;

/** The title screen: only its version line, which the loader says it runs on. */
public class TitleScreen {
    private final WorldVersion version = () -> "26.0";

    public String extractRenderState() {
        return "Minecraft " + version.name();
    }
}
