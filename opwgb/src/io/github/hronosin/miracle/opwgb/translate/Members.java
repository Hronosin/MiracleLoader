package io.github.hronosin.miracle.opwgb.translate;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.FieldRefEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * What a mod calls of Fabric Loader, Mixin's runtime and Fabric API, against the stand-ins this
 * translator has (OPWGB's, and Miracle Embroidery's when it was given): a member they lack would
 * be a {@code NoSuchMethodError} halfway through a game, so it's said before.
 */
final class Members {

    private static final String[] STAND_IN = {"net/fabricmc/", "org/spongepowered/", "com/llamalad7/", "org/objectweb/asm/"};

    private Members() {
    }

    /**
     * A method's parameters as code reads them, {@code (TagKey, int, int)}: a method may be there
     * by one signature and missing by another, and the name alone wouldn't say which.
     */
    static String parameters(String desc) {
        try {
            return java.lang.constant.MethodTypeDesc.ofDescriptor(desc).parameterList().stream()
                    .map(c -> c.displayName().replace('$', '.'))
                    .collect(java.util.stream.Collectors.joining(", ", "(", ")"));
        } catch (IllegalArgumentException e) {
            return "()";
        }
    }

    /** {@code Owner.member} for each member the jar's classes call that the stand-ins don't have. */
    static Set<String> missing(Map<String, byte[]> jar, ClassLoader standIns) {
        Map<String, Optional<ClassModel>> parsed = new HashMap<>();
        Set<String> out = new TreeSet<>();
        for (var e : jar.entrySet()) {
            if (!e.getKey().endsWith(".class") || e.getKey().startsWith("META-INF/")) {
                continue;
            }
            ClassModel cm;
            try {
                cm = ClassFile.of().parse(e.getValue());
            } catch (RuntimeException ex) {
                continue;
            }
            for (PoolEntry pe : cm.constantPool()) {
                if (!(pe instanceof MemberRefEntry m)) {
                    continue;
                }
                String owner = m.owner().asInternalName();
                if (!standIn(owner) || jar.containsKey(owner + ".class") || load(owner, standIns, parsed).isEmpty()) {
                    continue;                           // not a stand-in's (a class it lacks is said elsewhere)
                }
                String name = m.name().stringValue();
                String desc = m.type().stringValue();
                if (!has(owner, name, desc, m instanceof FieldRefEntry, standIns, parsed, 0)) {
                    out.add(owner.substring(owner.lastIndexOf('/') + 1).replace('$', '.') + "." + name
                            + (m instanceof FieldRefEntry ? "" : parameters(desc)));
                }
            }
        }
        return out;
    }

    private static boolean standIn(String owner) {
        for (String p : STAND_IN) {
            if (owner.startsWith(p)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the class or what it extends or implements declares the member; true when a supertype can't be read. */
    private static boolean has(String owner, String name, String desc, boolean field, ClassLoader loader,
                               Map<String, Optional<ClassModel>> parsed, int depth) {
        Optional<ClassModel> c = load(owner, loader, parsed);
        if (c.isEmpty() || depth > 16) {
            return true;
        }
        ClassModel cm = c.get();
        if (field ? cm.fields().stream().anyMatch(f -> f.fieldName().equalsString(name) && f.fieldType().equalsString(desc))
                : cm.methods().stream().anyMatch(mm -> mm.methodName().equalsString(name) && mm.methodType().equalsString(desc))) {
            return true;
        }
        java.util.List<String> supers = new java.util.ArrayList<>();
        cm.superclass().ifPresent(x -> supers.add(x.asInternalName()));
        cm.interfaces().forEach(i -> supers.add(i.asInternalName()));
        for (String sup : supers) {
            // one that can't be read (the game's, say) may have it
            if (load(sup, loader, parsed).isEmpty() || has(sup, name, desc, field, loader, parsed, depth + 1)) {
                return true;
            }
        }
        return false;
    }

    private static Optional<ClassModel> load(String internal, ClassLoader loader, Map<String, Optional<ClassModel>> parsed) {
        return parsed.computeIfAbsent(internal, n -> {
            try (InputStream in = loader.getResourceAsStream(n + ".class")) {
                return in == null ? Optional.empty() : Optional.of(ClassFile.of().parse(in.readAllBytes()));
            } catch (IOException | RuntimeException e) {
                return Optional.empty();
            }
        });
    }

    // --- what Fabric API injects into the game's classes ---------------------------------------------

    /**
     * {@code Owner.member} for each method the jar's classes call on the game's classes that the
     * game hasn't, and that Fabric API injects into it (an interface of its, {@code injects}: Miracle
     * Embroidery's {@code META-INF/embroidery/injects.txt}), but the stand-ins don't have. A method
     * nobody injects (a mod of another game version, another mod's interface) isn't said here.
     */
    static Set<String> injected(Map<String, byte[]> jar, Game game, String injects, ClassLoader standIns) {
        Set<String> out = new TreeSet<>();
        if (injects == null || !game.known()) {
            return out;
        }
        Map<String, Set<String>> into = new HashMap<>();        // game class -> Fabric API's interfaces injected into it
        Set<String> members = new java.util.HashSet<>();        // "interface name desc"
        for (String line : injects.lines().toList()) {
            String[] f = line.trim().split(" ");
            if (f[0].equals("inject")) {
                into.computeIfAbsent(f[1], k -> new java.util.TreeSet<>()).add(f[2]);
            } else if (f[0].equals("member")) {
                members.add(f[1] + " " + f[2] + " " + f[3]);
            }
        }
        Map<String, Optional<ClassModel>> parsed = new HashMap<>();
        for (var e : jar.entrySet()) {
            if (!e.getKey().endsWith(".class") || e.getKey().startsWith("META-INF/")) {
                continue;
            }
            ClassModel cm;
            try {
                cm = ClassFile.of().parse(e.getValue());
            } catch (RuntimeException ex) {
                continue;
            }
            for (PoolEntry pe : cm.constantPool()) {
                if (!(pe instanceof MemberRefEntry m) || m instanceof FieldRefEntry) {
                    continue;
                }
                String owner = m.owner().asInternalName();
                if (standIn(owner) || game.inJar(owner) || owner.startsWith("[") || game.get(owner).isEmpty()) {
                    continue;
                }
                String name = m.name().stringValue();
                String desc = m.type().stringValue();
                if (game.declaring(owner, name, desc).isPresent() || name.startsWith("<")) {
                    continue;
                }
                for (String iface : injectedInto(owner, game, into, new java.util.HashSet<>())) {
                    if (members.contains(iface + " " + name + " " + desc)) {
                        if (!has(iface, name, desc, false, standIns, parsed, 0) || load(iface, standIns, parsed).isEmpty()) {
                            out.add(owner.substring(owner.lastIndexOf('/') + 1).replace('$', '.') + "." + name + "()");
                        }
                        break;
                    }
                }
            }
        }
        return out;
    }

    /** Fabric API's interfaces injected into the class or what it extends or implements. */
    private static Set<String> injectedInto(String cls, Game game, Map<String, Set<String>> into, Set<String> seen) {
        Set<String> out = new java.util.LinkedHashSet<>();
        if (cls == null || !seen.add(cls)) {
            return out;
        }
        out.addAll(into.getOrDefault(cls, Set.of()));
        game.get(cls).ifPresent(c -> {
            c.superclass().ifPresent(x -> out.addAll(injectedInto(x.asInternalName(), game, into, seen)));
            c.interfaces().forEach(i -> out.addAll(injectedInto(i.asInternalName(), game, into, seen)));
        });
        return out;
    }
}
