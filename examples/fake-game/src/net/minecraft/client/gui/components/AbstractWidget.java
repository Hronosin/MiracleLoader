package net.minecraft.client.gui.components;

/** A widget's box, as the title screen's layout reads it. */
public class AbstractWidget {
    private int x;
    private int y;
    private final int width;
    private final int height;

    public AbstractWidget(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public int getX() {
        return x;
    }

    public int getY() {
        return y;
    }

    public int getRight() {
        return x + width;
    }

    public int getBottom() {
        return y + height;
    }

    public void setX(int x) {
        this.x = x;
    }

    public void setY(int y) {
        this.y = y;
    }

    public boolean isVisible() {
        return true;
    }
}
