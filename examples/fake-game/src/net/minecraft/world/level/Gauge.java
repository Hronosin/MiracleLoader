package net.minecraft.world.level;

/** What a scale is under its pan (since 1.48): the superclass a mixin's own superclass is for. */
public class Gauge {
    protected int zero = 5;

    public String read() {
        return "gauge " + zero;
    }
}
