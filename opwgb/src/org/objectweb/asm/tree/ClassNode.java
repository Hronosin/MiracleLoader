package org.objectweb.asm.tree;

/**
 * A stand-in for ASM's, only so that what names it loads: OPWGB carries no ASM. A config plugin
 * asking Mixin's service for one gets it for a class that exists, with its name, and nothing else.
 */
public class ClassNode {
    public String name;

    public ClassNode() {
    }

    public ClassNode(String name) {
        this.name = name;
    }
}
