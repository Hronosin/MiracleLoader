package test.kotlish;

import net.fabricmc.api.ClientModInitializer;

/**
 * {@code object KotlishBoot : ClientModInitializer { val greeter = Runnable {...}; fun greet() {...} }}
 * as kotlinc makes it (Zoomify's ZoomifyBootstrap, javap): a final class, its one instance in
 * {@code public static final INSTANCE}, a private constructor; a property a private static field
 * with an instance getter.
 */
public final class KotlishBoot implements ClientModInitializer {
    public static final KotlishBoot INSTANCE;
    private static final Runnable greeter;

    private KotlishBoot() {
    }

    @Override
    public void onInitializeClient() {
        System.out.println("[kotlish] client: the object's own INSTANCE " + (this == INSTANCE));
    }

    public final void greet() {
        System.out.println("[kotlish] greeted by the object's method");
    }

    public final Runnable getGreeter() {
        return greeter;
    }

    static {
        INSTANCE = new KotlishBoot();
        greeter = () -> System.out.println("[kotlish] greeted by the object's property");
    }
}
