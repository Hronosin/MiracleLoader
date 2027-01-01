package net.minecraft.client.gui.components;

/** A button of the menu: only its box. */
public class Button extends AbstractWidget {
    public interface OnPress {
        void onPress(Button button);
    }

    public Button(int x, int y, int width, int height) {
        super(x, y, width, height);
    }
}
