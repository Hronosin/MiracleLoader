package org.spongepowered.asm.mixin;

/**
 * OPWGB's stand-in for Mixin's: mods ask it for an audit, every mixin applied now, to find those
 * that fail. OPWGB tries every mixin when it translates the mod, so there's nothing left to find.
 */
public final class MixinEnvironment {

    private static final MixinEnvironment ENVIRONMENT = new MixinEnvironment();

    private MixinEnvironment() {
    }

    public static MixinEnvironment getCurrentEnvironment() {
        return ENVIRONMENT;
    }

    public static MixinEnvironment getDefaultEnvironment() {
        return ENVIRONMENT;
    }

    public void audit() {
        System.out.println("[OPWGB] A mod asked for an audit of its mixins: they were all tried when it was translated.");
    }
}
