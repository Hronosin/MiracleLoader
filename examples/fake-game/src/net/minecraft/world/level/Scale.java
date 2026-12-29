package net.minecraft.world.level;

/** A scale (since 1.48), for expressions: operations, a negation, casts, choices, a field stored and read in turn. */
public class Scale extends Gauge {
    private int pan = 4;

    public int weigh(int gross, int tare) {
        int net = gross - tare;
        return net * 3 + 1;
    }

    public int lean(boolean left, int n) {
        return Math.max(left ? n : -n, 2);
    }

    public String kind(Object thing) {
        if (thing instanceof String) {
            return "text";
        }
        return "number " + ((Number) thing).intValue();
    }

    public int fill(int n) {
        pan = n;
        pan = pan + 1;
        return pan;
    }

    public String leverLeft() {
        return "left";
    }

    public String leverRight() {
        return "right";
    }

    @Override
    public String read() {
        return "scale over " + super.read();
    }
}
