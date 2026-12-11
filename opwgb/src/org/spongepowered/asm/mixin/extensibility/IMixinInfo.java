package org.spongepowered.asm.mixin.extensibility;

/** OPWGB's stand-in for Mixin's: one mixin. OPWGB never hands one out (no pre- or postApply). */
public interface IMixinInfo {
    String getName();

    String getClassName();
}
