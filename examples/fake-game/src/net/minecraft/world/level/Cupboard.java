package net.minecraft.world.level;

/** A cupboard: what a pantry is, for a translated mixin that reaches what its target inherits. */
public class Cupboard {
    protected int doors = 2;

    protected String open() {
        return "open:" + doors;
    }

    public String label() {
        return "cupboard";
    }
}
