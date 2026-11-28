package test.macro;

/** Where the replacement lives: its own toUpperCase() stays the real one, or this would never end. */
public final class Anachronisms {
    private Anachronisms() {
    }

    public static String upper(String s) {
        return "<" + Nested.real(s) + ">";
    }

    static final class Nested {
        static String real(String s) {
            return s.toUpperCase();
        }
    }
}
