package org.spongepowered.asm.service;

import org.objectweb.asm.tree.ClassNode;

/** OPWGB's stand-in for Mixin's: asked whether a class exists, mostly. */
public interface IClassBytecodeProvider {
    ClassNode getClassNode(String name) throws ClassNotFoundException, java.io.IOException;

    default ClassNode getClassNode(String name, boolean runTransformers) throws ClassNotFoundException, java.io.IOException {
        return getClassNode(name);
    }
}
