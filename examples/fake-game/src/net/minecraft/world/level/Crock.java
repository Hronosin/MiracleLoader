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

    @Override
    public String toString() {
        return what + "/" + size + "/" + seen;
    }
}
