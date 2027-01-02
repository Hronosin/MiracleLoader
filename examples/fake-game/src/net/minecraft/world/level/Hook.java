package net.minecraft.world.level;

/** A hook on a rack, made of two floats (as the game's Vec2), for a translated @ModifyArgs at a new. */
public class Hook {
    private final float x;
    private final float y;

    public Hook(float x, float y) {
        this.x = x;
        this.y = y;
    }

    @Override
    public String toString() {
        return "hook(" + x + "," + y + ")";
    }
}
