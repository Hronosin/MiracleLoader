package net.minecraft.world.level;

/**
 * Something that keeps stock: an interface's abstract method, and a default method whose lambda
 * javac makes a private method, for a translated interface mixin's shadows (Lithium's BlockGetter).
 */
public interface Stocked {
    int stock();

    default String report() {
        java.util.function.IntFunction<String> say = n -> "stock " + n + "/" + stock();
        return say.apply(stock());
    }

    /** How long it keeps: a default method calling another, for an interface mixin's private redirect (Lithium's EntityGetter). */
    default String shelfLife() {
        return "life " + age(2);
    }

    default int age(int n) {
        return n;
    }

    /** A static method, and a default method whose lambda javac makes private static: an interface mixin's static shadows (Lithium's traverseBlocks). */
    static String tag(int n) {
        return "#" + n;
    }

    default String shelfTag() {
        java.util.function.IntFunction<String> plain = n -> "plain" + n;
        return tag(stock()) + plain.apply(stock());
    }
}
