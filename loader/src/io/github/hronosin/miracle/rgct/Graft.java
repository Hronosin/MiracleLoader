package io.github.hronosin.miracle.rgct;

import io.github.hronosin.miracle.Log;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.AccessFlags;
import java.lang.classfile.ClassBuilder;
import java.lang.classfile.ClassElement;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.Interfaces;
import java.lang.classfile.MethodModel;
import java.lang.classfile.TypeKind;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.AccessFlag;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Grafts: a mod's interface that a game class comes to implement. Its abstract methods are
 * getters ({@code T name()}) and setters ({@code void name(T)}); each name becomes a private field
 * of the class, of that type, and the pair reads and writes it. Default methods come along as
 * they are, as Java has it. Every abstract method's name starts with the mod's id and a
 * {@code $} ({@code halo-mod}: {@code halo_mod$}), so two mods can't meet, nor a mod the game.
 *
 * <p>Read from the interface's bytes, not by reflection: reflection would load the game classes
 * its methods name, and in {@code transform()} that's too early.
 */
final class Graft {

    /** One field: its name (the accessors' name), its type, and which of the two accessors there are. */
    record Slot(String name, String descriptor, boolean getter, boolean setter) {
        @Override
        public String toString() {
            String type = descriptor;
            ClassDesc d = ClassDesc.ofDescriptor(descriptor);
            type = d.displayName();
            return name.substring(name.indexOf('$') + 1) + " " + type;
        }
    }

    /** A graft as registered: whose, which interface, its fields, and its default methods (name + descriptor). */
    record Patch(String modId, String iface, List<Slot> slots, Set<String> defaults) {
        String simpleName() {
            return iface.substring(iface.lastIndexOf('/') + 1).replace('$', '.');
        }

        String what() {
            return simpleName() + (slots.isEmpty() ? "" : ": " + String.join(", ", slots.stream().map(Slot::toString).toList()));
        }
    }

    private Graft() {
    }

    /** The prefix every abstract method of a graft starts with, for this mod. */
    static String prefix(String modId) {
        return modId.replace('-', '_').replace('.', '_') + "$";
    }

    /** Reads and checks a mod's graft interface. */
    static Patch read(String modId, Class<?> iface) {
        if (iface == null) {
            throw new IllegalArgumentException("graft: the interface is null");
        }
        String who = "mod '" + modId + "', graft " + iface.getName();
        if (!iface.isInterface() || iface.isAnnotation()) {
            throw new IllegalArgumentException(who + ": a graft is an interface, and this isn't one");
        }
        if (!java.lang.reflect.Modifier.isPublic(iface.getModifiers())) {
            throw new IllegalArgumentException(who + ": a graft has to be public (the game's classes live in other packages)");
        }
        String res = iface.getName().replace('.', '/') + ".class";
        byte[] bytes;
        ClassLoader cl = iface.getClassLoader();
        try (InputStream in = cl == null ? null : cl.getResourceAsStream(res)) {
            if (in == null) {
                throw new IllegalArgumentException(who + ": can't read its class file");
            }
            bytes = in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException(who + ": can't read its class file: " + e, e);
        }
        ClassModel m = ClassFile.of().parse(bytes);
        if (!m.interfaces().isEmpty()) {
            throw new IllegalArgumentException(who + ": a graft can't extend other interfaces (" + String.join(", ",
                    m.interfaces().stream().map(i -> i.asInternalName().replace('/', '.')).toList())
                    + "): their methods wouldn't be there. Put what you need in the graft itself.");
        }
        String prefix = prefix(modId);
        Map<String, String> getters = new LinkedHashMap<>();
        Map<String, String> setters = new LinkedHashMap<>();
        Set<String> defaults = new LinkedHashSet<>();
        for (MethodModel mm : m.methods()) {
            String name = mm.methodName().stringValue();
            AccessFlags flags = mm.flags();
            if (name.startsWith("<") || flags.has(AccessFlag.STATIC) || flags.has(AccessFlag.PRIVATE)) {
                continue;
            }
            MethodTypeDesc type = mm.methodTypeSymbol();
            String desc = mm.methodType().stringValue();
            if (!flags.has(AccessFlag.ABSTRACT)) {
                defaults.add(name + desc);
                continue;
            }
            if (!name.startsWith(prefix) || name.length() == prefix.length()) {
                throw new IllegalArgumentException(who + ": " + name + desc + " has to be named " + prefix
                        + "<something>, so it can't meet another mod's or the game's");
            }
            if (type.parameterCount() == 0 && !type.returnType().equals(ConstantDescs.CD_void)) {
                getters.put(name, type.returnType().descriptorString());
            } else if (type.parameterCount() == 1 && type.returnType().equals(ConstantDescs.CD_void)) {
                setters.put(name, type.parameterType(0).descriptorString());
            } else {
                throw new IllegalArgumentException(who + ": " + name + desc + " is neither a getter (T " + name
                        + "()) nor a setter (void " + name + "(T)); only those become fields. Logic goes in default methods.");
            }
        }
        List<Slot> slots = new ArrayList<>();
        Set<String> names = new LinkedHashSet<>(getters.keySet());
        names.addAll(setters.keySet());
        for (String n : names) {
            String g = getters.get(n);
            String s = setters.get(n);
            if (g != null && s != null && !g.equals(s)) {
                throw new IllegalArgumentException(who + ": " + n + "'s getter is " + ClassDesc.ofDescriptor(g).displayName()
                        + " and its setter takes " + ClassDesc.ofDescriptor(s).displayName() + ": one field has one type");
            }
            slots.add(new Slot(n, g != null ? g : s, g != null, s != null));
        }
        return new Patch(modId, m.thisClass().asInternalName(), List.copyOf(slots), Set.copyOf(defaults));
    }

    /** The class transform that grafts {@code grafts} onto {@code className}. */
    static ClassTransform apply(String className, List<Patch> grafts) {
        ClassDesc self = ClassDesc.of(className);
        return ClassTransform.ofStateful(() -> new ClassTransform() {
            boolean interfacesSeen;
            boolean checked;

            @Override
            public void accept(ClassBuilder builder, ClassElement element) {
                if (element instanceof Interfaces ifs) {
                    interfacesSeen = true;
                    List<ClassDesc> all = new ArrayList<>();
                    ifs.interfaces().forEach(i -> all.add(i.asSymbol()));
                    for (Patch g : grafts) {
                        all.add(ClassDesc.ofInternalName(g.iface()));
                    }
                    builder.withInterfaceSymbols(all);
                    return;
                }
                if (element instanceof AccessFlags flags && !checked) {
                    checked = true;
                    if (flags.has(AccessFlag.INTERFACE)) {
                        throw new IllegalStateException("RGCT: " + grafts.get(0).modId() + " grafts onto " + className
                                + ", an interface: grafts go onto classes");
                    }
                }
                if (element instanceof MethodModel mm) {
                    String sig = mm.methodName().stringValue() + mm.methodType().stringValue();
                    for (Patch g : grafts) {
                        for (Slot s : g.slots()) {
                            if (sig.equals(s.name() + "()" + s.descriptor()) || sig.equals(s.name() + "(" + s.descriptor() + ")V")) {
                                throw new IllegalStateException("RGCT: " + g.modId() + "'s graft " + g.simpleName() + " on "
                                        + className + " needs " + s.name() + ", which the class already has");
                            }
                        }
                        if (g.defaults().contains(sig)) {
                            Log.warn("RGCT: " + g.modId() + "'s graft " + g.simpleName() + " has a default method "
                                    + mm.methodName().stringValue() + ", and " + className + " has its own: the class's wins.");
                        }
                    }
                }
                builder.with(element);
            }

            @Override
            public void atEnd(ClassBuilder builder) {
                if (!interfacesSeen) {
                    List<ClassDesc> all = new ArrayList<>();
                    for (Patch g : grafts) {
                        all.add(ClassDesc.ofInternalName(g.iface()));
                    }
                    builder.withInterfaceSymbols(all);
                }
                for (Patch g : grafts) {
                    for (Slot s : g.slots()) {
                        ClassDesc type = ClassDesc.ofDescriptor(s.descriptor());
                        TypeKind kind = TypeKind.from(type);
                        builder.withField(s.name(), type, ClassFile.ACC_PRIVATE | ClassFile.ACC_SYNTHETIC);
                        if (s.getter()) {
                            builder.withMethodBody(s.name(), MethodTypeDesc.of(type), ClassFile.ACC_PUBLIC,
                                    cb -> cb.aload(0).getfield(self, s.name(), type).return_(kind));
                        }
                        if (s.setter()) {
                            builder.withMethodBody(s.name(), MethodTypeDesc.of(ConstantDescs.CD_void, type), ClassFile.ACC_PUBLIC,
                                    cb -> cb.aload(0).loadLocal(kind, 1).putfield(self, s.name(), type).return_());
                        }
                    }
                }
            }
        });
    }
}
