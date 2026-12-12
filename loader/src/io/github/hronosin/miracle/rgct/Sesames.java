package io.github.hronosin.miracle.rgct;

import io.github.hronosin.miracle.Log;

import java.lang.classfile.AccessFlags;
import java.lang.classfile.ClassElement;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.InnerClassInfo;
import java.lang.classfile.attribute.InnerClassesAttribute;
import java.util.ArrayList;
import java.util.List;

/**
 * Open Sesame: a game class, or a field or method of it, opened up when the class loads (since
 * 1.21). Fabric's access wideners do this to the game jar before a mod compiles against it; here
 * it's done to the class as it loads, the way {@code @Henshin} drops {@code final}.
 */
final class Sesames {

    private Sesames() {
    }

    /** One opening: of the class ({@code member} null), a field ({@code desc} null) or a method. */
    record Patch(String modId, Rgct.Sesame how, String member, String desc) {
        String label() {
            String what = member == null ? "class" : desc == null ? "field " + member : "method " + member + desc;
            return how.name().toLowerCase(java.util.Locale.ROOT) + " " + what;
        }
    }

    /** An interface put on the class by name (since 1.23): its methods the class's own, or a graft's defaults. */
    record Implement(String modId, String iface) {
        String label() {
            return "implements " + iface;
        }
    }

    /** The transform opening up the class as asked, and adding interfaces; warns about members it doesn't have. */
    static ClassTransform apply(String className, List<Patch> patches, List<Implement> added) {
        List<Patch> unmet = new ArrayList<>(patches.stream().filter(p -> p.member() != null).toList());
        return new ClassTransform() {
            boolean interfacesSeen;

            @Override
            public void accept(java.lang.classfile.ClassBuilder b, ClassElement e) {
                switch (e) {
                    case java.lang.classfile.Interfaces ifs -> {
                        interfacesSeen = true;
                        b.withInterfaceSymbols(withAdded(ifs.interfaces().stream().map(i -> i.asSymbol()).toList(), added));
                    }
                    case AccessFlags f -> b.withFlags(classFlags(f.flagsMask(), patches));
                    case InnerClassesAttribute ic -> b.with(InnerClassesAttribute.of(ic.classes().stream().map(i -> {
                        if (!i.innerClass().asInternalName().replace('/', '.').equals(className)) {
                            return i;
                        }
                        return InnerClassInfo.of(i.innerClass(), i.outerClass(), i.innerName(),
                                innerFlags(i.flagsMask(), patches));
                    }).toList()));
                    case FieldModel fm -> {
                        int flags = fm.flags().flagsMask();
                        int to = flags;
                        for (Patch p : patches) {
                            if (p.member() != null && p.desc() == null && fm.fieldName().equalsString(p.member())) {
                                unmet.remove(p);
                                to = switch (p.how()) {
                                    case ACCESSIBLE -> open(to);
                                    case MUTABLE -> to & ~ClassFile.ACC_FINAL;
                                    case EXTENDABLE -> to;
                                };
                            }
                        }
                        if (to == flags) {
                            b.with(fm);
                        } else {
                            int done = to;
                            b.withField(fm.fieldName(), fm.fieldType(), fb -> {
                                fb.withFlags(done);
                                fm.forEach(fe -> {
                                    if (!(fe instanceof AccessFlags)) {
                                        fb.with(fe);
                                    }
                                });
                            });
                        }
                    }
                    case MethodModel mm -> {
                        int flags = mm.flags().flagsMask();
                        int to = flags;
                        boolean ctor = mm.methodName().equalsString("<init>");
                        for (Patch p : patches) {
                            if (p.desc() != null && mm.methodName().equalsString(p.member()) && mm.methodType().equalsString(p.desc())) {
                                unmet.remove(p);
                                to = switch (p.how()) {
                                    // a private method made public stays out of overriding, as it was
                                    case ACCESSIBLE -> open(to) | ((to & ClassFile.ACC_PRIVATE) != 0
                                            && (to & ClassFile.ACC_STATIC) == 0 && !ctor ? ClassFile.ACC_FINAL : 0);
                                    case EXTENDABLE -> ((to & ClassFile.ACC_PUBLIC) != 0 ? to
                                            : to & ~(ClassFile.ACC_PRIVATE) | ClassFile.ACC_PROTECTED) & ~ClassFile.ACC_FINAL;
                                    case MUTABLE -> to;
                                };
                            }
                        }
                        if (to == flags) {
                            b.with(mm);
                        } else {
                            int done = to;
                            b.withMethod(mm.methodName(), mm.methodType(), done, mb -> mm.forEach(me -> {
                                if (!(me instanceof AccessFlags)) {
                                    mb.with(me);
                                }
                            }));
                        }
                    }
                    default -> b.with(e);
                }
            }

            @Override
            public void atEnd(java.lang.classfile.ClassBuilder b) {
                if (!interfacesSeen && !added.isEmpty()) {
                    b.withInterfaceSymbols(withAdded(List.of(), added));
                }
                for (Patch p : unmet) {
                    Log.warn("RGCT: mod '" + p.modId() + "' opens " + className + "'s " + p.label().substring(p.label().indexOf(' ') + 1)
                            + ", which it doesn't have. Nothing to open.");
                }
            }
        };
    }

    private static List<java.lang.constant.ClassDesc> withAdded(List<java.lang.constant.ClassDesc> had, List<Implement> added) {
        List<java.lang.constant.ClassDesc> all = new ArrayList<>(had);
        for (Implement i : added) {
            java.lang.constant.ClassDesc d = java.lang.constant.ClassDesc.of(i.iface());
            if (!all.contains(d)) {
                all.add(d);
            }
        }
        return all;
    }

    private static int open(int flags) {
        return flags & ~(ClassFile.ACC_PRIVATE | ClassFile.ACC_PROTECTED) | ClassFile.ACC_PUBLIC;
    }

    private static int classFlags(int flags, List<Patch> patches) {
        for (Patch p : patches) {
            if (p.member() == null) {
                flags = flags | ClassFile.ACC_PUBLIC;
                if (p.how() == Rgct.Sesame.EXTENDABLE) {
                    flags &= ~ClassFile.ACC_FINAL;
                }
            }
        }
        return flags;
    }

    private static int innerFlags(int flags, List<Patch> patches) {
        for (Patch p : patches) {
            if (p.member() == null) {
                flags = open(flags);
                if (p.how() == Rgct.Sesame.EXTENDABLE) {
                    flags &= ~ClassFile.ACC_FINAL;
                }
            }
        }
        return flags;
    }
}
