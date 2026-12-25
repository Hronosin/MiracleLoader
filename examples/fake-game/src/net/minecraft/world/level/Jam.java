package net.minecraft.world.level;

/** A jam: the game's enum, for a translated enum mixin to add a constant to (Iris's GpuFormat). */
public enum Jam {
    PLUM(3),
    FIG(5);

    private final int sweet;

    Jam(int sweet) {
        this.sweet = sweet;
    }

    public int sweet() {
        return sweet;
    }
}
