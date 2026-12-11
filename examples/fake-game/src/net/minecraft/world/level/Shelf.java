package net.minecraft.world.level;

/** A shelf of things: something for OPWGB's translated Fabric mod to change. */
public class Shelf {
    private final String[] items = {"apple", "bread", "cake"};
    private int weight = 5;
    private final String owner;

    public Shelf(String owner) {
        this.owner = owner;
    }

    /** An element of an array field: what a Fabric mod redirects with {@code @At(args = "array=get")}. */
    public String item(int i) {
        return items[i];
    }

    public int weigh() {
        return weight * 2;
    }

    public String label() {
        return "shelf of " + whose();
    }

    private String whose() {
        return owner;
    }

    /** What a Fabric mod replaces without a word: an implicit overwrite. */
    public String sound() {
        return "creak";
    }

    public int biggest(int a, int b) {
        return Math.max(a, b);
    }

    public String shout() {
        return owner.toUpperCase();
    }
}
