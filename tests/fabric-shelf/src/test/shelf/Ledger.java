package test.shelf;

/** The mod's own class, for another Fabric mod's mixins to reach into (Iris's into Sodium's). */
public class Ledger {
    private int entries = 3;

    public String total() {
        return "ledger:" + entries;
    }
}
