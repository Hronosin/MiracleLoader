package test.nest;

import net.minecraft.world.entity.player.Player;

/**
 * Fallback for fake-obf: say() without flying, with an anonymous class of its own (renamed, and a
 * nestmate: it reads the real class's private field), and Feathers replaced whole, without Wings.
 */
final class NestMod {

    private static String mood;

    static String say() {
        // A loop with class constants in it: renamed and copied in, the JDK once counted its
        // stack wrong (bake died with "bitIndex < 0: -1").
        int strings = 0;
        for (Class<?> c : new Class<?>[] {String.class, Integer.class, String.class}) {
            if (c == String.class) {
                strings++;
            }
        }
        if (strings != 2) {
            throw new AssertionError(strings);
        }
        Object anon = new Object() {
            @Override
            public String toString() {
                return "a fallback's anonymous walk, " + mood + " " + new Step().how();
            }
        };
        return anon.toString();
    }

    static final class Feathers {
        public String flap() {
            return "no feathers in this version";
        }
    }

    /** Only in the fallback: added. */
    static final class Step {
        String how() {
            return "step by step";
        }
    }

    /** perch(Wings), in this version's types. */
    static String perch(Player p) {
        return "perched on " + p.getName();
    }
}
