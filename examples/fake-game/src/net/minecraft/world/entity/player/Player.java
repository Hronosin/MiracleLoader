package net.minecraft.world.entity.player;

/** A very small Steve. */
public class Player extends net.minecraft.world.entity.Entity {
    private static int ticks;
    private final String name;
    private int health = 20;

    public Player(String name) {
        this.name = name;
        System.out.println("[FakeMinecraft] player created: '" + name + "'");
    }

    public void jumpFromGround() {
        System.out.print(name);
        System.out.println(" jumps");
        ticks++;
    }

    /** Two return paths on purpose: RGCT must patch both. */
    public int getScore() {
        if (name.isEmpty()) {
            return 0;
        }
        return 42;
    }

    public String getName() {
        return name;
    }

    public static int ticks() {
        return ticks;
    }

    public float getJumpPower() {
        return 0.42f;
    }

    public void damage(float amount, String source) {
        System.out.println("[FakeMinecraft] " + name + " takes " + amount + " damage from " + source);
    }

    public void explode() {
        System.out.println("[FakeMinecraft] BOOM");
    }

    /** Wide locals (long, double) and small ones (boolean, char) in one signature. */
    public double move(long dx, double dy, boolean fast, char tag) {
        double result = dx + dy + (fast ? 1000 : 0);
        System.out.println("[FakeMinecraft] move " + dx + " " + dy + " " + fast + " " + tag + " -> " + result);
        return result;
    }

    /** Locals of one type and of another, in two scopes: something for RGCT's locals to read. */
    public int heal(int amount) {
        int before = 20 - amount;
        int after = Math.min(20, before + amount * 2);
        String note = name + " heals " + amount;
        System.out.println("[FakeMinecraft] " + note + ": " + before + " -> " + after);
        if (after == 20) {
            double ratio = after / 20.0;
            System.out.println("[FakeMinecraft] full, ratio " + ratio);
        }
        return after;
    }

    /** A field read twice and written once: something for RGCT's harvest and sow. */
    public int hurt(int dmg) {
        health = health - dmg;
        return health;
    }

    public static String motd() {
        return "vanilla";
    }

    /** Two calls (one static, one virtual) for RGCT redirects to replace. */
    public String title() {
        return motd() + "/" + getName();
    }

    /** A new object, built and used on the spot: something for RGCT to redirect a {@code new} in. */
    public String badge() {
        return new StringBuilder(getName()).reverse().toString();
    }

    /** A cast: where a translated mixin's class constant can't be, as under Mixin. */
    public String grip(Object o) {
        return (String) o;
    }

    /** A call to a method Player inherits: javac spells a method reference to it with Entity. */
    public String status() {
        return isAlive() ? "alive" : "gone";
    }

    /** A super call: something only Rgct.superCall can name. */
    @Override
    public String describe() {
        return "player, " + super.describe();
    }

    /** A private call: something only Rgct.call can name. */
    public String secret() {
        return whisper("psst");
    }

    private String whisper(String s) {
        return s + "...";
    }

    /** Exists here but not in test-fixtures/fake-obf-game: something for miracle-bake to catch. */
    public void fly() {
        System.out.println("[FakeMinecraft] " + name + " flies");
    }
}
