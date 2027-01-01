package net.minecraft.client.gui;

/** What a screen draws on: here, text goes to the console with where it would be. */
public class GuiGraphicsExtractor {
    private final int width;
    private final int height;

    public GuiGraphicsExtractor(int width, int height) {
        this.width = width;
        this.height = height;
    }

    public int guiWidth() {
        return width;
    }

    public int guiHeight() {
        return height;
    }

    public void text(Font font, String text, int x, int y, int color) {
        System.out.println("[FakeMinecraft] " + width + "x" + height + " text " + x + "," + y + " #" + Integer.toHexString(color) + ": " + text);
    }
}
