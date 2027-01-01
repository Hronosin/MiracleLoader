package net.minecraft.client.gui.components;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

/** The title screen's copyright line is one: text you can click (the credits). */
public class PlainTextButton extends Button {
    private final Component message;

    public PlainTextButton(int x, int y, int width, int height, Component message, Button.OnPress onPress, Font font) {
        super(x, y, width, height);
        this.message = message;
    }

    public Component getMessage() {
        return message;
    }
}
