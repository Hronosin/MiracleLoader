package org.spongepowered.asm.mixin.extensibility;

/** A stand-in with the real one's name, for compiling OPWGB's test mods; not Mixin's code. */
public interface IMixinConfigPlugin {
    boolean shouldApplyMixin(String targetClassName, String mixinClassName);
}
