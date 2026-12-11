package io.github.hronosin.miracle.opwgb.translate;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.reflect.AccessFlag;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/**
 * Classes as the translator sees them: the mod's own (from its jar) first, then the game's, its
 * libraries' and the JDK's (from {@code game}, a class's bytes by internal name). Parsed once each.
 */
final class Game {

    private final Map<String, byte[]> jar;
    private final Function<String, byte[]> game;
    private final Map<String, Optional<ClassModel>> parsed = new HashMap<>();

    Game(Map<String, byte[]> jar, Function<String, byte[]> game) {
        this.jar = jar;
        this.game = game;
    }

    /** Whether the game's classes are known at all: without them, nothing is checked against the game. */
    boolean known() {
        return game != null;
    }

    Optional<ClassModel> get(String internal) {
        return parsed.computeIfAbsent(internal, n -> {
            byte[] b = jar.get(n + ".class");
            if (b == null && game != null) {
                b = game.apply(n);
            }
            if (b == null) {
                return Optional.empty();
            }
            try {
                return Optional.of(ClassFile.of().parse(b));
            } catch (RuntimeException e) {
                return Optional.empty();
            }
        });
    }

    byte[] bytes(String internal) {
        byte[] b = jar.get(internal + ".class");
        return b != null || game == null ? b : game.apply(internal);
    }

    boolean isPublic(String internal) {
        return get(internal).map(c -> c.flags().has(AccessFlag.PUBLIC)).orElse(false);
    }

    boolean isInterface(String internal) {
        return get(internal).map(c -> c.flags().has(AccessFlag.INTERFACE)).orElse(false);
    }

    String superOf(String internal) {
        return get(internal).flatMap(ClassModel::superclass).map(ClassEntry::asInternalName).orElse(null);
    }

    /** The class itself if it's public, else the nearest public superclass: what code outside its package may call it. */
    String publicView(String internal) {
        for (String c = internal; c != null; c = superOf(c)) {
            if (isPublic(c)) {
                return c;
            }
        }
        return "java/lang/Object";
    }

    Optional<MethodModel> method(String owner, String name, String desc) {
        return get(owner).flatMap(c -> c.methods().stream()
                .filter(m -> m.methodName().equalsString(name) && m.methodType().equalsString(desc)).findFirst());
    }

    Optional<FieldModel> field(String owner, String name) {
        return get(owner).flatMap(c -> c.fields().stream().filter(f -> f.fieldName().equalsString(name)).findFirst());
    }

    /**
     * Whether {@code owner.name desc}, as a call names it, is static: looked up in the class, its
     * superclasses and interfaces. Empty when it can't be found.
     */
    Optional<Boolean> isStaticMethod(String owner, String name, String desc) {
        for (String c = owner; c != null; c = superOf(c)) {
            Optional<MethodModel> m = method(c, name, desc);
            if (m.isPresent()) {
                return Optional.of(m.get().flags().has(AccessFlag.STATIC));
            }
            Optional<Boolean> fromInterfaces = inInterfaces(c, name, desc);
            if (fromInterfaces.isPresent()) {
                return fromInterfaces;
            }
        }
        return Optional.empty();
    }

    private Optional<Boolean> inInterfaces(String cls, String name, String desc) {
        Optional<ClassModel> cm = get(cls);
        if (cm.isEmpty()) {
            return Optional.empty();
        }
        for (ClassEntry i : cm.get().interfaces()) {
            Optional<MethodModel> m = method(i.asInternalName(), name, desc);
            if (m.isPresent()) {
                return Optional.of(m.get().flags().has(AccessFlag.STATIC));
            }
            Optional<Boolean> deeper = inInterfaces(i.asInternalName(), name, desc);
            if (deeper.isPresent()) {
                return deeper;
            }
        }
        return Optional.empty();
    }

    /** Whether a field, as code names it, is static: looked up in the class and its superclasses. */
    Optional<Boolean> isStaticField(String owner, String name) {
        for (String c = owner; c != null; c = superOf(c)) {
            Optional<FieldModel> f = field(c, name);
            if (f.isPresent()) {
                return Optional.of(f.get().flags().has(AccessFlag.STATIC));
            }
        }
        return Optional.empty();
    }
}
