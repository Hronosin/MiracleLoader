package test.fabric.mixin;

import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;

/** A config plugin: decides at load which mixins apply. */
public final class Plugin implements IMixinConfigPlugin {
    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return true;
    }
}
