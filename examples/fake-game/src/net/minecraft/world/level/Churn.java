package net.minecraft.world.level;

/**
 * A churn, as the game's BufferBuilder is: a class a mod gives an interface only partly (Iris's
 * BlockSensitiveBufferBuilder). And two overloads of one name, only one making a call, as the game's
 * AbstractEndPortalRenderer has two submitCube (Iris wraps the call in submitCube*).
 */
public class Churn {
    public String turned() {
        return "butter";
    }

    public String pour(int jugs) {
        return "poured " + jugs + " of " + turned();
    }

    public String pour(String into) {
        return "poured into " + into;
    }
}
