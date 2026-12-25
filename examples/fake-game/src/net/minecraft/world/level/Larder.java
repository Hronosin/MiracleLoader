package net.minecraft.world.level;

/**
 * A larder: for a class mixin's methods that the class doesn't declare but inherits, as the game's
 * Level inherits getMinY from LevelReader (Lithium's inline_height) and AbstractChestBoat inherits
 * rideTick from Entity; and one it declares, a duck interface's too (Lithium's
 * PathNavigationRegion.getBlockState). Abstract, as Level is: its subclasses are what's made.
 */
public abstract class Larder extends Cupboard implements Cellar {
    @Override
    public int top() {
        return floor() + 20;
    }

    public String tally() {
        return floor() + "/" + top() + " " + label();
    }
}
