package net.minecraft.world.level;

/**
 * A crock: constructors that call one another ({@code this(...)}), as the game's CompoundTag and
 * EntityCollisionContext do, and a method that makes a new one, as CompoundTag's shallowCopy does.
 */
public class Crock extends Cupboard {
    protected final String what;
    protected final int size;
    protected String seen = "-";

    public Crock() {
        this("plum", 1);
    }

    public Crock(String what) {
        this(what, what.length());
    }

    public Crock(String what, int size) {
        this.what = what;
        this.size = size;
    }

    public Crock copy() {
        return new Crock(what + "+", size);
    }

    /** A call of thirteen values, its receiver included, as the game's GuiGraphicsExtractor blits a map (ImmediatelyFast wraps it). */
    public String drawn() {
        String label = what + ":map";
        return blit(label, 0, 0, 128, 128, 0f, 0f, 1f, 1f, -1, 7, true);
    }

    public String blit(String label, int x0, int y0, int x1, int y1, float u0, float v0, float u1, float v1, int color, int z, boolean lit) {
        return label + " " + x0 + "," + y0 + ".." + x1 + "," + y1 + " uv " + u0 + "," + v0 + ".." + u1 + "," + v1 + " " + color + "/" + z + "/" + lit;
    }

    @Override
    public String toString() {
        return what + "/" + size + "/" + seen;
    }
}
