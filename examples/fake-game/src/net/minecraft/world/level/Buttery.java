package net.minecraft.world.level;

/** A larder that says its own label: a subclass's override, which a mixin's method on Larder doesn't take away. */
public class Buttery extends Larder {
    @Override
    public String label() {
        return "buttery";
    }
}
