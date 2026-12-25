package net.minecraft.world.level;

/**
 * A kiln: one size, 256, in its constructor, an instance method and a static one, as the game's
 * FontTexture has its atlas size (ImmediatelyFast changes every 256 of it, method = "*").
 */
public class Kiln {
    private final int size;

    public Kiln() {
        this.size = 256;
    }

    public int size() {
        return size;
    }

    public int limit() {
        return 256;
    }

    public static int standard() {
        return 256;
    }
}
