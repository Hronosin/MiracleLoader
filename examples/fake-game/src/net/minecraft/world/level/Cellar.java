package net.minecraft.world.level;

/** A cellar: a heighted thing whose floor is a default again, as LevelReader re-declares getMinY. */
public interface Cellar extends Heighted {
    @Override
    default int floor() {
        return -1;
    }
}
