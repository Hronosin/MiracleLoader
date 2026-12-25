package org.spongepowered.asm.service;

import org.objectweb.asm.tree.ClassNode;

/**
 * OPWGB's stand-in for Mixin's: config plugins ask it whether a class exists (another mod's, to
 * stand aside for it). A class exists if the game's or the mods' class loader has its file;
 * nothing gets loaded.
 */
public final class MixinService {

    private static final IMixinService SERVICE = new IMixinService() {
        @Override
        public String getName() {
            return "OPWGB (MiracleLoader)";
        }

        @Override
        public IClassBytecodeProvider getBytecodeProvider() {
            return name -> {
                String file = name.replace('.', '/') + ".class";
                ClassLoader loader = Thread.currentThread().getContextClassLoader();
                if (loader == null) {
                    loader = MixinService.class.getClassLoader();
                }
                if (loader.getResource(file) == null) {
                    throw new ClassNotFoundException(name);
                }
                ClassNode node = new ClassNode();          // ASM's own, empty but for its name
                node.name = name.replace('.', '/');
                return node;
            };
        }
    };

    private MixinService() {
    }

    public static IMixinService getService() {
        return SERVICE;
    }
}
