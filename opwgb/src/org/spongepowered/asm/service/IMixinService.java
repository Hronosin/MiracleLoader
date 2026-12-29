package org.spongepowered.asm.service;

/** OPWGB's stand-in for Mixin's service. */
public interface IMixinService {
    String getName();

    IClassProvider getClassProvider();

    IClassBytecodeProvider getBytecodeProvider();
}
