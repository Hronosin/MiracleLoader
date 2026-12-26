package net.minecraft.world.level;

/** A safe: a private method a mod's @Invoker is named as. */
public class Safe {
    private String secret() {
        return "s3cret";
    }

    public String open() {
        return "open:" + secret();
    }
}
