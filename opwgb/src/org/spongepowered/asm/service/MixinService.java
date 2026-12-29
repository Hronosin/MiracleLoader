package org.spongepowered.asm.service;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.io.InputStream;

/**
 * OPWGB's stand-in for Mixin's: config plugins ask it whether a class exists (another mod's, to
 * stand aside for it), or read a class as a tree (a mixin's own annotations: conditional-mixin's
 * {@code @Restriction}s, since 1.46). A class is read from the file the game's or the mods' class
 * loader has for it (a mixin's is OPWGB's translation, which keeps its annotations); nothing gets
 * loaded.
 */
public final class MixinService {

    private static final IMixinService SERVICE = new IMixinService() {
        @Override
        public String getName() {
            return "Knot/Fabric";               // what Fabric Loader's says: mods tell the loader by it (Controlify)
        }

        @Override
        public IClassProvider getClassProvider() {
            return new IClassProvider() {
                @Override
                public Class<?> findClass(String name) throws ClassNotFoundException {
                    return findClass(name, true);
                }

                @Override
                public Class<?> findClass(String name, boolean initialize) throws ClassNotFoundException {
                    return Class.forName(name, initialize, loader());
                }

                @Override
                public Class<?> findAgentClass(String name, boolean initialize) throws ClassNotFoundException {
                    return Class.forName(name, initialize, MixinService.class.getClassLoader());
                }
            };
        }

        @Override
        public IClassBytecodeProvider getBytecodeProvider() {
            return name -> {
                String file = name.replace('.', '/') + ".class";
                try (InputStream in = loader().getResourceAsStream(file)) {
                    if (in == null) {
                        throw new ClassNotFoundException(name);
                    }
                    ClassNode node = new ClassNode();          // ASM's own
                    new ClassReader(in.readAllBytes()).accept(node, ClassReader.SKIP_FRAMES);
                    return node;
                } catch (IOException e) {
                    throw new ClassNotFoundException(name, e);
                }
            };
        }
    };

    private static ClassLoader loader() {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        return loader != null ? loader : MixinService.class.getClassLoader();
    }

    private MixinService() {
    }

    public static IMixinService getService() {
        return SERVICE;
    }
}
