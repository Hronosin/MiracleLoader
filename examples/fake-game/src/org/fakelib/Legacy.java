package org.fakelib;

/** Stands in for an old library the game ships (LWJGL, say), for Machina Temporis' macros. */
public final class Legacy {
    private Legacy() {
    }

    public static String shout(String s) {
        return s.toUpperCase();
    }

    public static final class Inner {
        private Inner() {
        }

        public static String shout(String s) {
            return s.toUpperCase() + "!";
        }
    }
}
