package test.kotlish;

/**
 * Top-level functions of {@code Kotlish.kt} as kotlinc makes them (Inventory Profiles Next's
 * InventoryProfilesKt::init, javap): a final class of static methods; a parameter with a
 * default value a synthetic {@code name$default(..., int mask, Object)} beside it.
 */
public final class KotlishKt {
    private KotlishKt() {
    }

    public static final void early() {
        System.out.println("[kotlish] preLaunch: a top-level function, through the adapter's default");
    }

    public static final void plain() {
        System.out.println("[kotlish] a top-level function, Fabric's default adapter");
    }

    public static final String shout(String s, int times) {
        return s.repeat(times) + "!";
    }

    // what kotlinc writes for `times: Int = 2`
    public static /* synthetic */ String shout$default(String s, int times, int mask, Object marker) {
        if ((mask & 2) != 0) {
            times = 2;
        }
        return shout(s, times);
    }
}
