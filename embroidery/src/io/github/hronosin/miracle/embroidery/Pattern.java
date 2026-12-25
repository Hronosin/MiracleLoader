package io.github.hronosin.miracle.embroidery;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * The pattern to embroider: what of Fabric API the mods' classes name, read from their jars
 * before anything runs. Only that gets stitched into the game; what no mod asks for costs nothing.
 */
final class Pattern {

    private static final String API = "net/fabricmc/fabric/api/";
    private static final String IMPL = "net/fabricmc/fabric/impl/";

    private final Set<String> names = new HashSet<>();     // classes, and members as owner.name
    private final Set<String> game = new HashSet<>();      // the same, of the game's: for what Fabric API opens
    private final Set<String> called = new HashSet<>();    // the names of the game's members they name: for what it injects
    private final Set<String> declared = new HashSet<>();  // the methods they declare, as name and name+descriptor: overrides of what it injects

    static Pattern of(List<Path> jars) {
        Pattern p = new Pattern();
        for (Path jar : jars) {
            try {
                p.read(Files.readAllBytes(jar));
            } catch (IOException e) {
                throw new IllegalStateException("Embroidery: can't read " + jar, e);
            }
        }
        return p;
    }

    private void read(byte[] jar) throws IOException {
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                if (!e.getName().endsWith(".class")) {
                    continue;
                }
                byte[] bytes = z.readAllBytes();
                try {
                    java.lang.classfile.ClassModel cm = ClassFile.of().parse(bytes);
                    for (java.lang.classfile.MethodModel mm : cm.methods()) {
                        declared.add(mm.methodName().stringValue());
                        declared.add(mm.methodName().stringValue() + mm.methodType().stringValue());
                    }
                    for (PoolEntry pe : cm.constantPool()) {
                        if (pe instanceof MemberRefEntry m) {
                            String o = m.owner().asInternalName();
                            (fabric(o) ? names : game).add(o + "." + m.name().stringValue());
                            if (!fabric(o)) {
                                called.add(m.name().stringValue());
                            }
                        } else if (pe instanceof ClassEntry c) {
                            (fabric(c.asInternalName()) ? names : game).add(c.asInternalName());
                        }
                    }
                } catch (RuntimeException ex) {
                    // a class that doesn't parse: it names nothing we can tell
                }
            }
        }
    }

    /** Whether a mod names the game's (or anyone's) class {@code internal}, or its {@code member} when that isn't null. */
    boolean game(String internal, String member) {
        return game.contains(member == null ? internal : internal + "." + member);
    }

    /** Whether a mod names a member called {@code name} of any class not Fabric API's (whose, a subclass may hide). */
    boolean calls(String name) {
        return called.contains(name);
    }

    /**
     * Whether a mod's class declares a method {@code name} (with {@code descriptor}, when that
     * isn't null): an item overriding what Fabric API's {@code FabricItem} gives every item, say.
     */
    boolean declares(String name, String descriptor) {
        return declared.contains(descriptor == null ? name : name + descriptor);
    }

    boolean any() {
        return !names.isEmpty();
    }

    /** Whether a mod names {@code member} of {@code cls} (below net/fabricmc/fabric/api/). */
    boolean names(String cls, String member) {
        return names.contains(API + cls + "." + member);
    }

    /** Fabric API's, its insides included. */
    private static boolean fabric(String internal) {
        return internal.startsWith(API) || internal.startsWith(IMPL);
    }

    /** Whether a mod names an inside class of Fabric API (below net/fabricmc/fabric/impl/). */
    boolean impl(String cls) {
        return names.contains(IMPL + cls);
    }

    /** Whether a mod names any class below the package (below net/fabricmc/fabric/api/). */
    boolean namesUnder(String pkg) {
        for (String n : names) {
            if (n.startsWith(API + pkg)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a mod names the class (below net/fabricmc/fabric/api/). */
    boolean names(String cls) {
        return names.contains(API + cls);
    }
}
