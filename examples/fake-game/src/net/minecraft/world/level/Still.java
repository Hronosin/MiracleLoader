package net.minecraft.world.level;

/**
 * A still (since 1.46), for the Kotlin-shaped fixture: a value kept twice where one branch of the
 * choice is itself an assignment, so javac's {@code dup} lands on a stack a jump made (Controlify's
 * case: an expression read back through it).
 */
public class Still {
    private int proof = 12;

    public int brew(boolean strong) {
        int kept;
        int twice = (kept = strong ? proof + 40 : (proof = 30));
        return Math.max(kept, twice) + 1;
    }
}
