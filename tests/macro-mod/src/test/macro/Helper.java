package test.macro;

/** Inside the macro's packages, loaded after transform(): rewritten like a library. */
final class Helper {
    private Helper() {
    }

    static String shout(String s) {
        return s.toUpperCase();
    }
}
