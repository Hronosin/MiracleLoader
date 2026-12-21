package io.github.hronosin.miracle.rgct;

/**
 * The comparisons RGCT names ({@link Rgct#compare}) as methods: what a wrapped comparison's
 * {@code original} runs. Public for the patched classes' sake; not an API.
 */
public final class Comparisons {
    private Comparisons() {
    }

    /** The method for {@code op:form} ({@code !=:null}): {@link #method}'s names below. */
    static String method(String key) {
        String op = key.substring(0, key.indexOf(':'));
        String form = key.substring(key.indexOf(':') + 1);
        String name = switch (op) {
            case "==" -> "eq";
            case "!=" -> "ne";
            case "<" -> "lt";
            case ">=" -> "ge";
            case ">" -> "gt";
            default -> "le";
        };
        return switch (form) {
            case "0" -> name + "Zero";
            case "null" -> name + "Null";
            default -> name;
        };
    }

    public static boolean eq(int a, int b) {
        return a == b;
    }

    public static boolean ne(int a, int b) {
        return a != b;
    }

    public static boolean lt(int a, int b) {
        return a < b;
    }

    public static boolean ge(int a, int b) {
        return a >= b;
    }

    public static boolean gt(int a, int b) {
        return a > b;
    }

    public static boolean le(int a, int b) {
        return a <= b;
    }

    public static boolean eq(Object a, Object b) {
        return a == b;
    }

    public static boolean ne(Object a, Object b) {
        return a != b;
    }

    public static boolean eqZero(int a) {
        return a == 0;
    }

    public static boolean neZero(int a) {
        return a != 0;
    }

    public static boolean ltZero(int a) {
        return a < 0;
    }

    public static boolean geZero(int a) {
        return a >= 0;
    }

    public static boolean gtZero(int a) {
        return a > 0;
    }

    public static boolean leZero(int a) {
        return a <= 0;
    }

    public static boolean eqNull(Object a) {
        return a == null;
    }

    public static boolean neNull(Object a) {
        return a != null;
    }
}
