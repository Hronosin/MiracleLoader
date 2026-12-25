package net.minecraft.world.level;

/** Something with a floor and a top, as the game's LevelHeightAccessor has getMinY and getMaxY. */
public interface Heighted {
    int floor();

    default int top() {
        return floor() + 10;
    }
}
