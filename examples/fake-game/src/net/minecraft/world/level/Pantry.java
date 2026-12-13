package net.minecraft.world.level;

/**
 * A pantry: locals for OPWGB's translations of {@code @Local}, {@code @ModifyVariable} and old-style
 * local capture to read and set; private statics and a secret for its sesames to open.
 */
public class Pantry extends Cupboard {
    private static int made;
    private final String secret;
    private int jars = 7;

    public Pantry() {
        made++;
        String flavor = "jam";
        secret = flavor;
    }

    private static String brand() {
        return "acme";
    }

    public String stock(int n) {
        int total = n * 2;
        String note = "x";
        total = add(total, 1);
        return note + total;
    }

    private int add(int a, int b) {
        return a + b;
    }

    public String count(String what) {
        int k = what.length();
        return what + k;
    }

    public String reveal() {
        return secret;
    }

    /** Objects made on the spot: something for a translated mixin's {@code @At("NEW")}. */
    public String bag(String what) {
        StringBuilder sb = new StringBuilder(what);
        return sb.append("!").toString();
    }

    public String box() {
        return new StringBuilder().append("box").toString();
    }

    /** Some arithmetic, a local and a lambda: something for a translated mixin's expressions. */
    public String shelf(int n) {
        int room = this.jars / 2 - 1;
        java.util.function.IntFunction<String> name = this::jarName;
        return "jar" + room + name.apply(n);
    }

    private String jarName(int k) {
        return "#" + k;
    }

    /** An override: something for a translated mixin's super call to get past. */
    @Override
    public String label() {
        return "pantry";
    }
}
