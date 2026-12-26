package net.minecraft.world.level;

import java.util.ArrayList;
import java.util.List;

/**
 * A pot: field initialisers before its body, a this(...), and a new of its own class after it, for
 * Mixin's {@code @At("CTOR_HEAD")} (its DEFAULT, POST_DELEGATE and PRE_BODY found as Mixin finds
 * them, checked against Fabric's Mixin 0.17.5 with a probe mod of the same class).
 */
public class Pot {
    public static final List<String> SEEN = new ArrayList<>();
    String a = "init-a";
    int n = 5;
    String b;

    public Pot(String b) {
        super();
        SEEN.add("body:" + a + "/" + n + "/" + this.b);
        this.b = b;
    }

    public Pot() {
        this("dflt");
        SEEN.add("after-this:" + b);
    }

    public Pot(int x) {
        this("x" + x);
        Pot other = new Pot("inner");
        SEEN.add("made:" + other.b);
    }
}
