package net.minecraft.client.gui;

/** Six pixels a character, as near as the real one's average as a test needs. */
public class Font {
    public final int lineHeight = 9;

    public int width(String s) {
        return s.length() * 6;
    }
}
