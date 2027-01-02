package net.minecraft.world.level;

/**
 * A rack: what Iris and Sodium Extra ask of the game, for translated mixins. A call and a method of
 * ten values, a super call, a field only written, a final field an access widener makes mutable, and
 * a method named like a mod's accessor that isn't public. Pegs made in a lambda (More Culling's
 * ModelManager), each boxed with its length.
 */
public class Rack extends Cupboard {
    private final String maker;
    private int slots;

    public Rack(String maker) {
        this.maker = maker;
    }

    public static int sum(int a, int b, int c, int d, int e, int f, int g, int h, int i, int j) {
        return a + b + c + d + e + f + g + h + i + j;
    }

    public int total() {
        return sum(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
    }

    public String weave(int a, int b, int c, int d, int e, int f, int g, int h, int i) {
        return "woven" + (a + b + c + d + e + f + g + h + i);
    }

    public String fill(int n) {
        slots = n;
        return "filled";
    }

    public int width(int scale) {
        return 2 * scale;
    }

    @Override
    public String label() {
        return "rack/" + super.label();
    }

    public String pegs() {
        return java.util.stream.Stream.of("ash", "elm").map(s -> {
            int n = s.length();
            return box(s, n);
        }).collect(java.util.stream.Collectors.joining(","));
    }

    /** A hook made of two values worked out here (KeyboardInput.tick's new Vec2). */
    public String hang(float forward, float left) {
        float lean = left * 2;
        return new Hook(forward, lean).toString();
    }

    static String box(String s, int n) {
        return s + "/" + n;
    }

    String getMaker() {
        return "made by " + maker;
    }
}
