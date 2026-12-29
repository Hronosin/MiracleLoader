package org.spongepowered.asm.service;

/** OPWGB's stand-in for Mixin's: a class by its name, loaded as the mods' classes are (since OPWGB 1.15). */
public interface IClassProvider {
    Class<?> findClass(String name) throws ClassNotFoundException;

    Class<?> findClass(String name, boolean initialize) throws ClassNotFoundException;

    Class<?> findAgentClass(String name, boolean initialize) throws ClassNotFoundException;
}
