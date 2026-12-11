package org.spongepowered.asm.mixin.extensibility;

import org.objectweb.asm.tree.ClassNode;

import java.util.List;
import java.util.Set;

/**
 * OPWGB's stand-in for Mixin's: a mixin config's plugin, which OPWGB runs when the mod loads:
 * {@code onLoad}, then {@code shouldApplyMixin} for each mixin and target. {@code getMixins} adds
 * none (OPWGB translated the jar beforehand, with the mixins its configs list), and nothing ever
 * calls {@code preApply} or {@code postApply}: no class is a Mixin ClassNode here.
 */
public interface IMixinConfigPlugin {
    void onLoad(String mixinPackage);

    String getRefMapperConfig();

    boolean shouldApplyMixin(String targetClassName, String mixinClassName);

    void acceptTargets(Set<String> myTargets, Set<String> otherTargets);

    List<String> getMixins();

    void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo);

    void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo);
}
