package net.minecraft.world.level;

/**
 * A pantry: locals for OPWGB's translations of {@code @Local}, {@code @ModifyVariable} and old-style
 * local capture to read and set; private statics and a secret for its sesames to open.
 */
public class Pantry extends Cupboard implements Labelled, Stocked {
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

    /** The same call in two methods, and a constant in one: something for a translated mixin's {@code method = "*"}. */
    public String jars() {
        return Integer.toHexString(jars) + "/" + Integer.toHexString(jars * 2);
    }

    public String lids() {
        return Integer.toHexString(jars + 9);
    }

    /** A list made: something for a translated mixin's {@code @Inject} at a {@code NEW}. */
    public String crate() {
        java.util.List<String> l = new java.util.ArrayList<>();
        l.add("crate");
        return l.toString();
    }

    /** One call three times, a mark between: something for a translated mixin's slices. */
    public String tins() {
        String a = String.valueOf(1);
        String mark = "|".trim();
        String b = String.valueOf(2);
        String c = String.valueOf(3);
        return a + mark + b + c;
    }

    private String label;

    /** Comparisons the code jumps on: something for a translated mixin's comparison expressions. */
    public String sort() {
        StringBuilder out = new StringBuilder();
        if (label != null) {
            out.append("labelled ");
        }
        for (int i = 0; i < jars; i++) {
            out.append('j');
        }
        return out.toString();
    }

    private String shelved;

    /** A call's result put in a field: something for a translated mixin's value changed before the store. */
    public String shelve(int n) {
        this.shelved = String.valueOf(n * 3);
        return shelved;
    }

    /** A call's result, cast and kept: something for a translated mixin's {@code shift = BY}. */
    public String pail() {
        String held = (String) pick();
        return held + "!";
    }

    private Object pick() {
        return "pail";
    }

    /** What's in stock: {@link Stocked}'s abstract method. */
    @Override
    public int stock() {
        return 3;
    }

    /** A for-each loop, whose iterator javac keeps without a name: something for a translated mixin's local capture. */
    public String tour(java.util.List<String> rooms) {
        StringBuilder sb = new StringBuilder();
        for (String room : rooms) {
            sb.append(room);
        }
        return sb.toString();
    }

    /** A constant next to a local: something for a translated {@code @ModifyExpressionValue} with a {@code @Local}. */
    public int quota(int n) {
        int extra = n * 3;
        return 7 + extra;
    }

    /** A type test and a class literal: something for a translated mixin's class constants. */
    public String sniff(Object o) {
        String kind = o instanceof Integer ? "int" : "other";
        return kind + "/" + Number.class.getSimpleName();
    }

    /** Another type test: something for a class constant's handler that gives a class. */
    public boolean loose(Object o) {
        return o instanceof Long;
    }

    /** A local the new is made of: something for a translated mixin's {@code @ModifyVariable} at a {@code NEW}. */
    public String parcel(int n) {
        int weight = n * 2;
        StringBuilder sb = new StringBuilder("w" + weight);
        return sb + "/" + weight;
    }

    /** An override: something for a translated mixin's super call to get past. */
    @Override
    public String label() {
        return "pantry";
    }
}
