package com.example.jumpcounter;

/**
 * Grafted onto the game's ServerPlayer: the jump count lives in the player itself, a field of
 * its own, instead of in a map of ours. A new player object (after death, or another dimension)
 * starts from zero: jumps per life.
 */
public interface Counted {
    int jump_counter$jumps();

    void jump_counter$jumps(int value);

    default int jump_counter$jump() {
        jump_counter$jumps(jump_counter$jumps() + 1);
        return jump_counter$jumps();
    }
}
