package io.github.hronosin.miracle.opwgb.translate;

import io.github.hronosin.miracle.opwgb.read.Dig;

import java.lang.classfile.AccessFlags;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodElement;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.TypeKind;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.classfile.attribute.SignatureAttribute;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.FieldRefEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.classfile.instruction.BranchInstruction;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LabelTarget;
import java.lang.classfile.instruction.LineNumber;
import java.lang.classfile.instruction.LoadInstruction;
import java.lang.classfile.instruction.LocalVariable;
import java.lang.classfile.instruction.LocalVariableType;
import java.lang.classfile.instruction.NewMultiArrayInstruction;
import java.lang.classfile.instruction.NewReferenceArrayInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.classfile.instruction.StoreInstruction;
import java.lang.classfile.instruction.ThrowInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.DirectMethodHandleDesc;
import java.lang.constant.DynamicCallSiteDesc;
import java.lang.constant.MethodHandleDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.AccessFlag;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * One mixin class, translated. A class mixin {@code M} on target {@code T} becomes a graft
 * interface {@code M$Opwgb}: its instance methods as default methods ({@code this} is the
 * object of {@code T}), its own fields as the graft's fields, its {@code @Shadow}s as limbs; what
 * is left of {@code M} is its static members, made public. Its injections, overwrites included,
 * become lines of the plan, which the mod's entrypoint registers with RGCT. An accessor mixin (an
 * interface) gets limbs for its accessors and invokers, and is grafted as it is.
 */
final class Mixins {

    static final String LIMB = "Lio/github/hronosin/miracle/rgct/Limb;";
    static final String OVO = "Lio/github/hronosin/miracle/rgct/AbOvo;";
    static final String HENSHIN = "Lio/github/hronosin/miracle/rgct/Henshin;";
    static final String MIXIN = Dig.MIXIN;
    static final String CI = "org/spongepowered/asm/mixin/injection/callback/CallbackInfo";
    static final String CIR = "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable";
    static final String OPERATION = "com/llamalad7/mixinextras/injector/wrapoperation/Operation";

    private final Game game;
    private final String prefix;
    private final ClassFile cf;
    /** What came out: classes by entry name, plan lines, and what couldn't be translated. */
    final Map<String, byte[]> classes = new LinkedHashMap<>();
    final List<String> plan = new ArrayList<>();
    final List<String> problems = new ArrayList<>();
    /** The mixin classes rebuilt (by internal name): their instance members are gone, so nothing else may name them. */
    final Map<String, Set<String>> gone = new LinkedHashMap<>();

    Mixins(Game game, String modId, Set<String> grafts) {
        this.game = game;
        this.prefix = modId.replace('-', '_') + "$";
        ClassHierarchyResolver ours = ClassHierarchyResolver.of(grafts.stream().map(ClassDesc::ofInternalName).toList(), Map.of());
        ClassHierarchyResolver theirs = ClassHierarchyResolver.ofResourceParsing(d -> {
            byte[] b = game.bytes(d.descriptorString().substring(1, d.descriptorString().length() - 1));
            return b == null ? null : new java.io.ByteArrayInputStream(b);
        });
        this.cf = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(
                ours.orElse(theirs).orElse(ClassHierarchyResolver.defaultResolver())));
    }

    /** The graft interface for a class mixin's target number {@code i} of {@code n}. */
    static String graftName(String mixin, int i, int n) {
        return mixin + "$Opwgb" + (n > 1 ? String.valueOf(i + 1) : "");
    }

    private static String dots(String internal) {
        return internal.replace('/', '.');
    }

    private void problem(String mixin, String what) {
        problems.add(dots(mixin).substring(dots(mixin).lastIndexOf('.') + 1) + ": " + what);
    }

    // --- an accessor mixin --------------------------------------------------------------------------

    void accessor(String name, byte[] bytes, String side, List<String> targets) {
        ClassModel cm = ClassFile.of().parse(bytes);
        if (targets.size() != 1) {
            problem(name, "an accessor mixin for " + targets.size() + " classes: a limb reaches into one");
            return;
        }
        String t = targets.getFirst();
        List<String> wrong = new ArrayList<>();
        byte[] out = ClassFile.of().transformClass(cm, (cb, e) -> {
            if (!(e instanceof MethodModel m) || !m.flags().has(AccessFlag.ABSTRACT)) {
                cb.with(e);
                return;
            }
            List<Annotation> ma = Dig.annotations(m.findAttribute(Attributes.runtimeInvisibleAnnotations()),
                    m.findAttribute(Attributes.runtimeVisibleAnnotations()));
            Annotation acc = Dig.find(ma, MIXIN + "gen/Accessor;");
            Annotation inv = Dig.find(ma, MIXIN + "gen/Invoker;");
            String mname = m.methodName().stringValue();
            MethodTypeDesc type = m.methodTypeSymbol();
            List<Annotation> add = new ArrayList<>();
            if (acc != null) {
                String field = Dig.strings(Dig.element(acc, "value")).stream().findFirst().orElse("");
                if (field.isEmpty()) {
                    field = accessorField(t, mname);
                }
                if (field == null) {
                    wrong.add("@Accessor " + mname + ": no field of " + dots(t) + " by that name");
                }
                add.add(Annotation.of(ClassDesc.ofDescriptor(LIMB), AnnotationElement.ofString("field", dots(t) + "#" + field)));
                if (Dig.find(ma, MIXIN + "Mutable;") != null && type.parameterCount() == 1) {
                    add.add(Annotation.of(ClassDesc.ofDescriptor(HENSHIN)));
                }
            } else if (inv != null) {
                String method = Dig.strings(Dig.element(inv, "value")).stream().findFirst().orElse("");
                if (method.isEmpty()) {
                    method = decap(mname.replaceFirst("^(call|invoke)", ""));
                }
                if (method.equals("<init>") || m.flags().has(AccessFlag.STATIC)) {
                    wrong.add("@Invoker " + mname + ": a static or constructor invoker (a static limb)");
                }
                add.add(Annotation.of(ClassDesc.ofDescriptor(LIMB), AnnotationElement.ofString("method", dots(t) + "#" + method)));
            } else {
                wrong.add("abstract method " + mname + " without @Accessor or @Invoker");
            }
            cb.withMethod(m.methodName(), m.methodType(), m.flags().flagsMask(), mb -> {
                List<Annotation> visible = new ArrayList<>(add);
                for (MethodElement me : m) {
                    if (me instanceof RuntimeVisibleAnnotationsAttribute v) {
                        visible.addAll(v.annotations());
                    } else if (!(me instanceof AccessFlags)) {
                        mb.with(me);
                    }
                }
                mb.with(RuntimeVisibleAnnotationsAttribute.of(visible));
            });
        });
        for (MethodModel m : cm.methods()) {
            if (m.flags().has(AccessFlag.STATIC) && !m.methodName().equalsString("<clinit>")) {
                List<Annotation> ma = Dig.annotations(m.findAttribute(Attributes.runtimeInvisibleAnnotations()),
                        m.findAttribute(Attributes.runtimeVisibleAnnotations()));
                if (Dig.find(ma, MIXIN + "gen/Accessor;") != null || Dig.find(ma, MIXIN + "gen/Invoker;") != null) {
                    wrong.add(m.methodName().stringValue() + ": a static accessor or invoker (a static limb)");
                }
            }
        }
        if (!wrong.isEmpty()) {
            wrong.forEach(w -> problem(name, w));
            return;
        }
        classes.put(name + ".class", out);
        plan.add(String.join("\t", "mixin", dots(name), side, dots(t), dots(name)));
    }

    /** {@code getFoo}, {@code isFoo}, {@code setFoo}: the field {@code foo} (or {@code Foo}), as the target has it. */
    private String accessorField(String target, String accessor) {
        String base = accessor.replaceFirst("^(get|is|set)", "");
        for (String c : List.of(decap(base), base, base.toUpperCase(java.util.Locale.ROOT))) {
            if (!game.known() || game.field(target, c).isPresent()) {
                return c;
            }
        }
        return null;
    }

    private static String decap(String s) {
        return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    // --- a class mixin --------------------------------------------------------------------------------

    /** What a class mixin is made of, read once for all its targets. */
    private static final class Parts {
        final Map<String, FieldModel> shadowFields = new LinkedHashMap<>();  // by name in the mixin
        final Map<String, String> shadowFieldTarget = new LinkedHashMap<>(); // mixin name -> target's name
        final Set<String> mutable = new HashSet<>();
        final Set<String> writtenShadows = new HashSet<>();
        final Map<String, FieldModel> ownFields = new LinkedHashMap<>();
        final Set<String> staticFields = new HashSet<>();
        final Map<String, String> shadowMethods = new LinkedHashMap<>();    // name+desc -> target's name
        final Set<String> staticShadowMethods = new HashSet<>();
        final List<MethodModel> instance = new ArrayList<>();
        final List<MethodModel> statics = new ArrayList<>();
        final List<MethodModel> ctors = new ArrayList<>();
        final Set<String> declared = new HashSet<>();                      // instance name+desc
        final Set<String> ducks = new HashSet<>();                         // name+desc the mixin's interfaces want
    }

    void classMixin(String name, byte[] bytes, String side, List<String> targets, int defaultRequire) {
        ClassModel cm = ClassFile.of().parse(bytes);
        Parts p = parts(name, cm);
        int problemsBefore = problems.size();
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < targets.size(); i++) {
            String t = targets.get(i);
            String g = graftName(name, i, targets.size());
            if (game.known() && game.get(t).isEmpty()) {
                if (t.startsWith("net/minecraft/") || t.startsWith("com/mojang/")) {
                    problem(name, "the game has no " + dots(t));
                }
                continue;               // another mod's class (an integration with a mod that isn't here): it stays out
            }
            if (game.isInterface(t)) {
                problem(name, "a mixin into an interface (" + dots(t) + "): grafts go onto classes");
                continue;
            }
            Map<String, String> renamed = renames(p);
            // nothing of the instance's (only static handlers): nothing to graft
            boolean empty = p.instance.isEmpty() && p.ownFields.isEmpty() && p.shadowFields.isEmpty()
                    && p.staticShadowMethods.containsAll(p.shadowMethods.keySet()) && cm.interfaces().isEmpty();
            lines.add(String.join("\t", "mixin", dots(name), side, dots(t), empty ? "-" : dots(g)));
            handlers(name, cm, p, t, g, renamed, defaultRequire, lines);
            byte[] graft = empty ? null : graft(name, cm, p, t, g, renamed);
            if (graft != null) {
                classes.put(g + ".class", graft);
            }
        }
        if (problems.size() > problemsBefore) {
            return;
        }
        byte[] husk = husk(name, cm, p);
        if (husk != null) {
            classes.put(name + ".class", husk);
            plan.addAll(lines);
            Set<String> instanceMembers = new HashSet<>(p.declared);
            p.ownFields.keySet().forEach(f -> instanceMembers.add(f + ":"));
            p.shadowFields.keySet().forEach(f -> instanceMembers.add(f + ":"));
            gone.put(name, instanceMembers);
        }
    }

    private Parts parts(String name, ClassModel cm) {
        Parts p = new Parts();
        for (FieldModel f : cm.fields()) {
            List<Annotation> fa = Dig.annotations(f.findAttribute(Attributes.runtimeInvisibleAnnotations()),
                    f.findAttribute(Attributes.runtimeVisibleAnnotations()));
            String fname = f.fieldName().stringValue();
            boolean isStatic = f.flags().has(AccessFlag.STATIC);
            Annotation shadow = Dig.find(fa, MIXIN + "Shadow;");
            if (shadow != null) {
                String pre = Dig.strings(Dig.element(shadow, "prefix")).stream().findFirst().orElse("shadow$");
                String real = fname.startsWith(pre) ? fname.substring(pre.length()) : fname;
                if (isStatic) {
                    p.staticFields.add(fname);
                    p.shadowFieldTarget.put(fname, real);
                } else {
                    p.shadowFields.put(fname, f);
                    p.shadowFieldTarget.put(fname, real);
                }
                if (Dig.find(fa, MIXIN + "Mutable;") != null) {
                    p.mutable.add(fname);
                }
            } else if (isStatic) {
                p.staticFields.add(fname);
            } else {
                p.ownFields.put(fname, f);
            }
        }
        for (MethodModel m : cm.methods()) {
            String mname = m.methodName().stringValue();
            String key = mname + m.methodType().stringValue();
            List<Annotation> ma = Dig.annotations(m.findAttribute(Attributes.runtimeInvisibleAnnotations()),
                    m.findAttribute(Attributes.runtimeVisibleAnnotations()));
            boolean isStatic = m.flags().has(AccessFlag.STATIC);
            Annotation shadow = Dig.find(ma, MIXIN + "Shadow;");
            if (mname.equals("<init>")) {
                p.ctors.add(m);
            } else if (shadow != null || m.flags().has(AccessFlag.ABSTRACT)) {
                String pre = shadow == null ? "shadow$" : Dig.strings(Dig.element(shadow, "prefix")).stream().findFirst().orElse("shadow$");
                p.shadowMethods.put(key, mname.startsWith(pre) ? mname.substring(pre.length()) : mname);
                if (isStatic) {
                    p.staticShadowMethods.add(key);
                }
            } else if (isStatic || mname.equals("<clinit>")) {
                p.statics.add(m);
            } else {
                p.instance.add(m);
                p.declared.add(key);
            }
        }
        for (ClassEntry i : cm.interfaces()) {
            ducks(i.asInternalName(), p.ducks, new HashSet<>());
        }
        // which shadow fields are written: those get a setter limb
        for (MethodModel m : cm.methods()) {
            m.code().ifPresent(code -> {
                for (CodeElement e : code) {
                    if (e instanceof FieldInstruction fi && fi.opcode() == Opcode.PUTFIELD && fi.owner().asInternalName().equals(name)) {
                        p.writtenShadows.add(fi.name().stringValue());
                    }
                }
            });
        }
        return p;
    }

    /** The abstract methods of a duck interface and its superinterfaces: the mixin's methods for those keep their names. */
    private void ducks(String iface, Set<String> out, Set<String> seen) {
        if (!seen.add(iface)) {
            return;
        }
        game.get(iface).ifPresent(c -> {
            for (MethodModel m : c.methods()) {
                if (!m.flags().has(AccessFlag.STATIC)) {
                    out.add(m.methodName().stringValue() + m.methodType().stringValue());
                }
            }
            c.interfaces().forEach(i -> ducks(i.asInternalName(), out, seen));
        });
    }

    /** Each instance method's name in the graft: the mod's prefix, but for what a duck interface asks for. */
    private Map<String, String> renames(Parts p) {
        Map<String, String> out = new LinkedHashMap<>();
        for (MethodModel m : p.instance) {
            String n = m.methodName().stringValue();
            String key = n + m.methodType().stringValue();
            out.put(key, p.ducks.contains(key) || n.startsWith(prefix) ? n : prefix + n);
        }
        return out;
    }

    /** A mixin field's accessors in the graft: never the name of one of its methods (a duck's getter may be the field's name). */
    private String accessorName(String field) {
        return prefix + "field$" + (field.startsWith(prefix) ? field.substring(prefix.length()) : field);
    }

    private String limbName(String member) {
        return prefix + "limb$" + member;
    }

    /** {@code LM;} as {@code LG;}: the mixin's type, wherever it's named, is the graft's. */
    private static String map(String desc, String m, String g) {
        return desc.replace("L" + m + ";", "L" + g + ";");
    }

    private static ClassDesc map(ClassDesc d, String m, String g) {
        return ClassDesc.ofDescriptor(map(d.descriptorString(), m, g));
    }

    private static MethodTypeDesc map(MethodTypeDesc d, String m, String g) {
        return MethodTypeDesc.ofDescriptor(map(d.descriptorString(), m, g));
    }

    // --- the graft interface ----------------------------------------------------------------------------

    private byte[] graft(String m, ClassModel cm, Parts p, String t, String g, Map<String, String> renamed) {
        String view = game.known() ? game.publicView(t) : t;
        List<ClassDesc> ducks = cm.interfaces().stream().map(ClassEntry::asSymbol).toList();
        List<String> wrong = new ArrayList<>();
        Map<String, List<CodeElement>> eggs = eggs(m, p);
        byte[] out;
        try {
            out = cf.build(ClassDesc.ofInternalName(g), cb -> {
                cb.withVersion(Math.max(cm.majorVersion(), ClassFile.JAVA_17_VERSION), 0);
                cb.withFlags(AccessFlag.PUBLIC, AccessFlag.INTERFACE, AccessFlag.ABSTRACT);
                cb.withSuperclass(ConstantDescs.CD_Object);
                cb.withInterfaceSymbols(ducks);
                // the target's own fields: limbs
                for (var e : p.shadowFields.entrySet()) {
                    ClassDesc type = e.getValue().fieldTypeSymbol();
                    String real = p.shadowFieldTarget.get(e.getKey());
                    Annotation limb = Annotation.of(ClassDesc.ofDescriptor(LIMB), AnnotationElement.ofString("field", dots(t) + "#" + real));
                    cb.withMethod(limbName(e.getKey()), MethodTypeDesc.of(type), ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT,
                            mb -> mb.with(RuntimeVisibleAnnotationsAttribute.of(limb)));
                    if (p.writtenShadows.contains(e.getKey())) {
                        List<Annotation> as = new ArrayList<>(List.of(limb));
                        if (p.mutable.contains(e.getKey())) {
                            as.add(Annotation.of(ClassDesc.ofDescriptor(HENSHIN)));
                        }
                        cb.withMethod(limbName(e.getKey()), MethodTypeDesc.of(ConstantDescs.CD_void, type),
                                ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT, mb -> mb.with(RuntimeVisibleAnnotationsAttribute.of(as)));
                    }
                }
                // the target's own methods: limbs
                for (var e : p.shadowMethods.entrySet()) {
                    if (p.staticShadowMethods.contains(e.getKey())) {
                        continue;
                    }
                    String key = e.getKey();
                    String desc = key.substring(key.indexOf('('));
                    String mname = key.substring(0, key.indexOf('('));
                    Annotation limb = Annotation.of(ClassDesc.ofDescriptor(LIMB), AnnotationElement.ofString("method", dots(t) + "#" + e.getValue()));
                    cb.withMethod(limbName(mname), MethodTypeDesc.ofDescriptor(map(desc, m, g)), ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT,
                            mb -> mb.with(RuntimeVisibleAnnotationsAttribute.of(limb)));
                }
                // the mixin's own fields: the graft's, with their first values as eggs
                for (var e : p.ownFields.entrySet()) {
                    ClassDesc type = map(e.getValue().fieldTypeSymbol(), m, g);
                    String acc = accessorName(e.getKey());
                    cb.withMethod(acc, MethodTypeDesc.of(type), ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT, mb -> { });
                    cb.withMethod(acc, MethodTypeDesc.of(ConstantDescs.CD_void, type), ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT, mb -> { });
                    List<CodeElement> egg = eggs.get(e.getKey());
                    if (egg != null) {
                        Annotation ovo = Annotation.of(ClassDesc.ofDescriptor(OVO), AnnotationElement.ofString("value", acc));
                        cb.withMethod(acc + "$ovo", MethodTypeDesc.of(type), ClassFile.ACC_PUBLIC, mb -> {
                            mb.with(RuntimeVisibleAnnotationsAttribute.of(ovo));
                            mb.withCode(b -> {
                                CodeTransform body = body(m, p, g, view, renamed, wrong, true);
                                for (CodeElement x : egg) {
                                    body.accept(b, x);
                                }
                                b.return_(TypeKind.from(type));
                            });
                        });
                    }
                }
                // the mixin's methods
                for (MethodModel mm : p.instance) {
                    String key = mm.methodName().stringValue() + mm.methodType().stringValue();
                    int flags = mm.flags().flagsMask() & (ClassFile.ACC_VARARGS | ClassFile.ACC_SYNTHETIC | ClassFile.ACC_BRIDGE)
                            | ClassFile.ACC_PUBLIC;
                    if (mm.flags().has(AccessFlag.SYNCHRONIZED)) {
                        wrong.add(mm.methodName() + " is synchronized: a graft's method can't be");
                    }
                    CodeModel code = mm.code().orElse(null);
                    if (code == null) {
                        wrong.add(mm.methodName() + " has no code");
                        continue;
                    }
                    cb.withMethod(renamed.get(key), map(mm.methodTypeSymbol(), m, g), flags,
                            mb -> mb.transformCode(code, body(m, p, g, view, renamed, wrong, true)));
                }
            });
        } catch (IllegalArgumentException | IllegalStateException e) {
            problem(m, "the graft for " + dots(t) + " can't be built: " + e.getMessage());
            return null;
        }
        if (!wrong.isEmpty()) {
            wrong.forEach(w -> problem(m, w));
            return null;
        }
        return out;
    }

    /**
     * A mixin method's code, as a graft's: {@code this} cast to what may be named of the target,
     * the mixin's fields and methods reached through the graft, the target's through limbs.
     */
    private CodeTransform body(String m, Parts p, String g, String view, Map<String, String> renamed, List<String> wrong,
                               boolean instance) {
        ClassDesc gd = ClassDesc.ofInternalName(g);
        ClassDesc viewDesc = ClassDesc.ofInternalName(view);
        return (CodeBuilder b, CodeElement e) -> {
            switch (e) {
                case LoadInstruction li when instance && li.slot() == 0 && li.typeKind() == TypeKind.REFERENCE -> {
                    b.with(li);
                    if (!view.equals("java/lang/Object")) {
                        b.checkcast(viewDesc);
                    }
                }
                case FieldInstruction fi when fi.owner().asInternalName().equals(m) -> field(b, fi, m, p, g, gd, wrong);
                case InvokeInstruction ii when ii.owner().asInternalName().equals(m) -> invoke(b, ii, m, p, g, gd, renamed, wrong);
                case InvokeInstruction ii -> {
                    String desc = ii.type().stringValue();
                    if (desc.contains("L" + m + ";")) {
                        MethodTypeDesc t = map(ii.typeSymbol(), m, g);
                        b.invoke(ii.opcode(), ii.owner().asSymbol(), ii.name().stringValue(), t, ii.isInterface());
                    } else {
                        b.with(ii);
                    }
                }
                case FieldInstruction fi -> b.with(fi);
                case TypeCheckInstruction tc when tc.type().asInternalName().equals(m) -> {
                    if (tc.opcode() == Opcode.CHECKCAST) {
                        b.checkcast(gd);
                    } else {
                        b.instanceOf(gd);
                    }
                }
                case NewReferenceArrayInstruction na when na.componentType().asInternalName().equals(m) -> b.anewarray(gd);
                case NewMultiArrayInstruction na when na.arrayType().asInternalName().contains("L" + m + ";") -> wrong.add("an array of the mixin's own type");
                case ConstantInstruction ci when ci.constantValue() instanceof ClassDesc cd && cd.descriptorString().contains("L" + m + ";") ->
                        b.ldc(map(cd, m, g));
                case InvokeDynamicInstruction indy -> indy(b, indy, m, p, g, renamed, wrong);
                case LocalVariable lv -> { }
                case LocalVariableType lvt -> { }
                default -> b.with(e);
            }
        };
    }

    private void field(CodeBuilder b, FieldInstruction fi, String m, Parts p, String g, ClassDesc gd, List<String> wrong) {
        String f = fi.name().stringValue();
        ClassDesc type = map(fi.typeSymbol(), m, g);
        boolean get = fi.opcode() == Opcode.GETFIELD || fi.opcode() == Opcode.GETSTATIC;
        if (p.shadowFields.containsKey(f)) {
            b.invokeinterface(gd, limbName(f), get ? MethodTypeDesc.of(type) : MethodTypeDesc.of(ConstantDescs.CD_void, type));
        } else if (p.ownFields.containsKey(f)) {
            b.invokeinterface(gd, accessorName(f), get ? MethodTypeDesc.of(type) : MethodTypeDesc.of(ConstantDescs.CD_void, type));
        } else if (p.shadowFieldTarget.containsKey(f)) {   // a static @Shadow: the target's, if anyone may name it
            String real = p.shadowFieldTarget.get(f);
            String owner = staticOwner(p, f, real);
            if (owner == null) {
                wrong.add("reaches the target's static field " + real + ", which isn't public (a static limb)");
                b.with(fi);
            } else {
                b.fieldAccess(fi.opcode(), ClassDesc.ofInternalName(owner), real, type);
            }
        } else if (p.staticFields.contains(f)) {
            b.with(fi);                                       // the mixin's own static field: it stays in the mixin class
        } else {
            wrong.add("reaches a field " + f + " the mixin doesn't declare (inherited?)");
            b.with(fi);
        }
    }

    private String target;   // the target of the graft being built, for static shadows

    private String staticOwner(Parts p, String field, String real) {
        if (target == null || !game.known()) {
            return target;
        }
        return game.field(target, real).filter(f -> f.flags().has(AccessFlag.PUBLIC)).isPresent() && game.isPublic(target) ? target : null;
    }

    private void invoke(CodeBuilder b, InvokeInstruction ii, String m, Parts p, String g, ClassDesc gd,
                        Map<String, String> renamed, List<String> wrong) {
        String name = ii.name().stringValue();
        String key = name + ii.type().stringValue();
        MethodTypeDesc type = map(ii.typeSymbol(), m, g);
        if (ii.opcode() == Opcode.INVOKESTATIC) {
            if (p.staticShadowMethods.contains(key)) {
                String real = p.shadowMethods.get(key);
                boolean ok = target != null && (!game.known() || game.isPublic(target)
                        && game.method(target, real, ii.type().stringValue()).filter(x -> x.flags().has(AccessFlag.PUBLIC)).isPresent());
                if (!ok) {
                    wrong.add("calls the target's static method " + real + ", which isn't public (a static limb)");
                }
                b.invokestatic(ClassDesc.ofInternalName(target == null ? m : target), real, type);
            } else {
                b.invokestatic(ii.owner().asSymbol(), name, type, ii.isInterface());
            }
            return;
        }
        if (p.shadowMethods.containsKey(key)) {
            b.invokeinterface(gd, limbName(name), type);
        } else if (renamed.containsKey(key)) {
            b.invokeinterface(gd, renamed.get(key), type);
        } else if (ii.opcode() == Opcode.INVOKESPECIAL) {
            wrong.add("calls super." + name + "(): a graft's method can't");
            b.with(ii);
        } else {
            wrong.add("calls " + name + ", which the mixin inherits: not yet");
            b.with(ii);
        }
    }

    private void indy(CodeBuilder b, InvokeDynamicInstruction indy, String m, Parts p, String g, Map<String, String> renamed,
                      List<String> wrong) {
        List<ConstantDesc> args = new ArrayList<>();
        for (ConstantDesc a : indy.bootstrapArgs()) {
            if (a instanceof DirectMethodHandleDesc h && h.owner().descriptorString().equals("L" + m + ";")) {
                String key = h.methodName() + h.lookupDescriptor();
                switch (h.kind()) {
                    case STATIC, INTERFACE_STATIC -> args.add(MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.STATIC,
                            ClassDesc.ofInternalName(m), h.methodName(), map(h.invocationType(), m, g)));
                    case VIRTUAL, SPECIAL, INTERFACE_VIRTUAL, INTERFACE_SPECIAL -> {
                        String to = p.shadowMethods.containsKey(key) ? limbName(h.methodName()) : renamed.get(key);
                        if (to == null) {
                            wrong.add("a method reference to " + h.methodName() + ", which the mixin inherits: not yet");
                            args.add(a);
                        } else {
                            args.add(MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.INTERFACE_VIRTUAL,
                                    ClassDesc.ofInternalName(g), to, MethodTypeDesc.ofDescriptor(map(h.lookupDescriptor(), m, g))));
                        }
                    }
                    default -> {
                        wrong.add("a method handle to the mixin's " + h.methodName() + " (" + h.kind() + "): not yet");
                        args.add(a);
                    }
                }
            } else if (a instanceof MethodTypeDesc t) {
                args.add(map(t, m, g));
            } else {
                args.add(a);
            }
        }
        b.invokedynamic(DynamicCallSiteDesc.of(indy.bootstrapMethod(), indy.name().stringValue(),
                map(indy.typeSymbol(), m, g), args.toArray(ConstantDesc[]::new)));
    }

    /**
     * The mixin's field initializers ({@code private int x = 3;}): for each field, the code that
     * makes its first value, for an egg. Fields that start at 0, false or null need none. A
     * constructor doing anything else is a problem.
     */
    private Map<String, List<CodeElement>> eggs(String m, Parts p) {
        Map<String, List<CodeElement>> out = new LinkedHashMap<>();
        if (p.ctors.size() > 1) {
            problem(m, p.ctors.size() + " constructors: a mixin's fields start one way");
            return out;
        }
        if (p.ctors.isEmpty() || p.ctors.getFirst().code().isEmpty()) {
            return out;
        }
        boolean pastSuper = false;
        List<CodeElement> pending = null;
        for (CodeElement e : p.ctors.getFirst().code().get()) {
            if (e instanceof LineNumber || e instanceof LocalVariable || e instanceof LocalVariableType || e instanceof LabelTarget) {
                if (e instanceof LabelTarget && pending != null) {
                    problem(m, "its constructor branches: only plain first values for its fields translate");
                    return out;
                }
                continue;
            }
            if (!pastSuper) {
                if (e instanceof InvokeInstruction ii && ii.opcode() == Opcode.INVOKESPECIAL && ii.name().equalsString("<init>")) {
                    pastSuper = true;
                }
                continue;
            }
            if (pending == null) {
                if (e instanceof LoadInstruction li && li.slot() == 0) {
                    pending = new ArrayList<>();
                } else if (e instanceof ReturnInstruction) {
                    break;
                } else {
                    problem(m, "its constructor does more than give its fields their first values");
                    return out;
                }
                continue;
            }
            if (e instanceof FieldInstruction fi && fi.opcode() == Opcode.PUTFIELD && fi.owner().asInternalName().equals(m)) {
                String f = fi.name().stringValue();
                if (!p.ownFields.containsKey(f)) {
                    problem(m, "its constructor sets the target's own field " + f);
                    return out;
                }
                if (!trivial(pending)) {
                    out.put(f, pending);
                }
                pending = null;
                continue;
            }
            if (e instanceof LoadInstruction || e instanceof StoreInstruction || e instanceof BranchInstruction
                    || e instanceof ReturnInstruction || e instanceof ThrowInstruction) {
                problem(m, "its constructor gives a field a first value worked out from other things: not yet");
                return out;
            }
            pending.add(e);
        }
        return out;
    }

    private static boolean trivial(List<CodeElement> code) {
        if (code.size() != 1 || !(code.getFirst() instanceof ConstantInstruction c)) {
            return false;
        }
        ConstantDesc v = c.constantValue();
        return v == null || v.equals(0) || v.equals(0L) || v.equals(0f) || v.equals(0d) || v == ConstantDescs.NULL;
    }

    // --- what's left of the mixin class ------------------------------------------------------------

    private byte[] husk(String m, ClassModel cm, Parts p) {
        List<String> wrong = new ArrayList<>();
        for (MethodModel s : p.statics) {
            s.code().ifPresent(code -> {
                for (CodeElement e : code) {
                    if (e instanceof FieldInstruction fi && fi.owner().asInternalName().equals(m)
                            && (p.ownFields.containsKey(fi.name().stringValue()) || p.shadowFields.containsKey(fi.name().stringValue())
                                || p.shadowFieldTarget.containsKey(fi.name().stringValue()))) {
                        wrong.add("static " + s.methodName() + " reaches the instance's field or a @Shadow " + fi.name());
                    } else if (e instanceof InvokeInstruction ii && ii.owner().asInternalName().equals(m)
                            && (p.declared.contains(ii.name().stringValue() + ii.type().stringValue())
                                || p.shadowMethods.containsKey(ii.name().stringValue() + ii.type().stringValue()))) {
                        wrong.add("static " + s.methodName() + " calls the instance's " + ii.name());
                    }
                }
            });
        }
        if (!wrong.isEmpty()) {
            wrong.forEach(w -> problem(m, w));
            return null;
        }
        Set<String> statics = new HashSet<>();
        p.statics.forEach(s -> statics.add(s.methodName().stringValue() + s.methodType().stringValue()));
        return ClassFile.of().transformClass(cm, (cb, e) -> {
            switch (e) {
                case AccessFlags f -> cb.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_SUPER | ClassFile.ACC_ABSTRACT);
                case java.lang.classfile.Superclass s -> cb.withSuperclass(ConstantDescs.CD_Object);
                case java.lang.classfile.Interfaces i -> { }
                case SignatureAttribute s -> { }
                case FieldModel f -> {
                    if (f.flags().has(AccessFlag.STATIC) && !p.shadowFieldTarget.containsKey(f.fieldName().stringValue())) {
                        cb.withField(f.fieldName(), f.fieldType(), fb -> {
                            fb.withFlags(publicize(f.flags().flagsMask()));
                            f.forEach(fe -> {
                                if (!(fe instanceof AccessFlags)) {
                                    fb.with(fe);
                                }
                            });
                        });
                    }
                }
                case MethodModel mm -> {
                    if (statics.contains(mm.methodName().stringValue() + mm.methodType().stringValue())) {
                        cb.withMethod(mm.methodName(), mm.methodType(), mm.methodName().equalsString("<clinit>")
                                ? mm.flags().flagsMask() : publicize(mm.flags().flagsMask()), mb -> mm.forEach(me -> {
                            if (!(me instanceof AccessFlags)) {
                                mb.with(me);
                            }
                        }));
                    }
                }
                default -> cb.with(e);
            }
        });
    }

    private static int publicize(int flags) {
        return flags & ~(ClassFile.ACC_PRIVATE | ClassFile.ACC_PROTECTED) | ClassFile.ACC_PUBLIC;
    }

    // --- injections: the plan ---------------------------------------------------------------------------

    private void handlers(String m, ClassModel cm, Parts p, String t, String g, Map<String, String> renamed, int defaultRequire,
                          List<String> lines) {
        this.target = t;
        for (MethodModel mm : cm.methods()) {
            String mname = mm.methodName().stringValue();
            String mdesc = mm.methodType().stringValue();
            String key = mname + mdesc;
            boolean isStatic = mm.flags().has(AccessFlag.STATIC);
            if (mname.startsWith("<") || p.shadowMethods.containsKey(key)) {
                continue;
            }
            List<Annotation> ma = Dig.annotations(mm.findAttribute(Attributes.runtimeInvisibleAnnotations()),
                    mm.findAttribute(Attributes.runtimeVisibleAnnotations()));
            String owner = isStatic ? dots(m) : dots(g);
            String hname = isStatic ? mname : renamed.get(key);
            String hdesc = isStatic ? mdesc : map(mdesc, m, g);
            String self = isStatic ? "0" : "1";
            Annotation inj = Dig.injector(ma);
            if (inj != null) {
                injection(m, mm, inj, t, owner, hname, hdesc, self, defaultRequire, lines);
                continue;
            }
            boolean explicit = Dig.find(ma, MIXIN + "Overwrite;") != null;
            boolean unique = Dig.find(ma, MIXIN + "Unique;") != null;
            if (unique || mm.flags().has(AccessFlag.SYNTHETIC) || mname.startsWith("lambda$")) {
                continue;
            }
            Optional<MethodModel> theirs = game.method(t, mname, mdesc);
            if (explicit || theirs.isPresent()) {
                if (explicit && game.known() && theirs.isEmpty()) {
                    problem(m, "@Overwrite " + mname + mdesc + ": the game's " + dots(t) + " has no such method");
                    continue;
                }
                if (theirs.isPresent() && theirs.get().flags().has(AccessFlag.STATIC) != isStatic) {
                    problem(m, mname + ": overwrites a " + (isStatic ? "non-static" : "static") + " method with a "
                            + (isStatic ? "static" : "non-static") + " one");
                    continue;
                }
                lines.add(String.join("\t", "overwrite", mname, mdesc, owner, hname, hdesc, self));
            }
        }
    }

    private record Sel(String name, String desc) {
    }

    /** A target method as an injection names it, as the game has it: each overload, or the name alone without the game. */
    private List<Sel> select(String t, String selector) {
        String s = selector;
        if (s.startsWith("L") && s.contains(";")) {
            s = s.substring(s.indexOf(';') + 1);
        }
        if (s.endsWith("*")) {
            s = s.substring(0, s.length() - 1);
        }
        int paren = s.indexOf('(');
        String name = paren < 0 ? s : s.substring(0, paren);
        String desc = paren < 0 ? null : s.substring(paren);
        if (!game.known()) {
            return List.of(new Sel(name, desc == null ? "*" : desc));
        }
        List<Sel> out = new ArrayList<>();
        game.get(t).ifPresent(c -> c.methods().forEach(mm -> {
            if (mm.methodName().equalsString(name) && (desc == null || mm.methodType().equalsString(desc))) {
                out.add(new Sel(name, mm.methodType().stringValue()));
            }
        }));
        return out;
    }

    private void injection(String m, MethodModel mm, Annotation a, String t, String owner, String hname, String hdesc,
                           String self, int defaultRequire, List<String> lines) {
        String c = a.className().stringValue();
        String kind = c.substring(c.lastIndexOf('/') + 1, c.length() - 1);
        String what = "@" + kind + " " + mm.methodName();
        if (Dig.element(a, "slice") != null || Dig.hasLocalParams(mm)
                || !Dig.enumValue(Dig.element(a, "locals")).isEmpty() && !Dig.enumValue(Dig.element(a, "locals")).equals("NO_CAPTURE")) {
            return;                     // the reader said why already
        }
        Annotation at = null;
        for (AnnotationValue v : Dig.values(Dig.element(a, "at"))) {
            if (v instanceof AnnotationValue.OfAnnotation an) {
                at = an.annotation();
                break;
            }
        }
        String atValue = at == null ? "" : Dig.strings(Dig.element(at, "value")).stream().findFirst().orElse("");
        String atTarget = at == null ? "" : Dig.strings(Dig.element(at, "target")).stream().findFirst().orElse("");
        int ordinal = at == null ? -1 : Dig.intValue(Dig.element(at, "ordinal"), -1);
        int opcode = at == null ? -1 : Dig.intValue(Dig.element(at, "opcode"), -1);
        List<String> args = at == null ? List.of() : Dig.strings(Dig.element(at, "args"));
        int require = Dig.intValue(Dig.element(a, "require"), -1);
        if (require < 0) {
            require = defaultRequire;
        }
        boolean cancellable = Dig.boolValue(Dig.element(a, "cancellable"));
        MethodTypeDesc h = MethodTypeDesc.ofDescriptor(hdesc);
        int params = h.parameterCount();
        List<Sel> sels = new ArrayList<>();
        for (String sel : Dig.strings(Dig.element(a, "method"))) {
            List<Sel> found = select(t, sel);
            if (found.isEmpty()) {
                if (require > 0) {
                    problem(m, what + ": the game's " + dots(t) + " has no " + sel);
                }
                continue;
            }
            sels.addAll(found);
        }
        for (Sel s : sels) {
            int targetParams = s.desc().equals("*") ? Integer.MAX_VALUE : MethodTypeDesc.ofDescriptor(s.desc()).parameterCount();
            if (game.known() && self.equals("1") && game.method(t, s.name(), s.desc()).map(x -> x.flags().has(AccessFlag.STATIC)).orElse(false)) {
                problem(m, what + ": a non-static handler for the static " + s.name());
                continue;
            }
            switch (kind) {
                case "Inject" -> {
                    String where = switch (atValue) {
                        case "HEAD" -> "head";
                        case "RETURN", "TAIL" -> "return";
                        default -> null;
                    };
                    if (where == null) {
                        continue;                       // the reader said why
                    }
                    String last = params == 0 ? "" : h.parameterType(params - 1).descriptorString();
                    if (!last.equals("L" + CI + ";") && !last.equals("L" + CIR + ";")) {
                        problem(m, what + ": its last parameter isn't a CallbackInfo");
                        continue;
                    }
                    if (params != 1 && params - 1 != targetParams) {
                        problem(m, what + ": takes " + (params - 1) + " of the method's " + targetParams + " arguments");
                        continue;
                    }
                    lines.add(String.join("\t", "inject", s.name(), s.desc(), where, owner, hname, hdesc, self,
                            cancellable ? "1" : "0", String.valueOf(require)));
                }
                case "ModifyReturnValue" -> {
                    if (params != 1) {
                        problem(m, what + ": takes " + params + " values, not the one returned");
                        continue;
                    }
                    lines.add(String.join("\t", "wrap", s.name(), s.desc(), "returnvalue", "-", "-", "-", "-", "-1", "0", "0", "-1",
                            owner, hname, hdesc, self));
                }
                case "Redirect", "WrapOperation", "WrapWithCondition", "ModifyArg", "ModifyExpressionValue" -> {
                    Call call = call(atValue, atTarget, opcode, args);
                    if (call == null) {
                        continue;                       // the reader said why
                    }
                    String k = switch (kind) {
                        case "Redirect" -> "redirect";
                        case "WrapOperation" -> "operation";
                        case "WrapWithCondition" -> "condition";
                        case "ModifyArg" -> "modifyarg";
                        default -> "expression";
                    };
                    int n = call.values();
                    int extra = switch (k) {
                        case "redirect", "condition" -> params - n;
                        case "operation" -> params - n - 1;
                        default -> params - 1;
                    };
                    if (extra < 0 || extra > targetParams) {
                        problem(m, what + ": takes " + params + " values, which doesn't fit the call's " + n + " and the method's "
                                + targetParams);
                        continue;
                    }
                    if (n > 9) {
                        problem(m, what + ": a call of " + n + " values (RGCT's wraps go to 9)");
                        continue;
                    }
                    int index = -1;
                    if (k.equals("modifyarg")) {
                        index = Dig.intValue(Dig.element(a, "index"), -1);
                        MethodTypeDesc ct = MethodTypeDesc.ofDescriptor(call.desc());
                        if (index < 0) {
                            ClassDesc want = h.parameterType(0);
                            List<Integer> fits = new ArrayList<>();
                            for (int i = 0; i < ct.parameterCount(); i++) {
                                if (ct.parameterType(i).equals(want)) {
                                    fits.add(i);
                                }
                            }
                            if (fits.size() != 1) {
                                problem(m, what + ": which argument? " + fits.size() + " of the call's are " + want.displayName());
                                continue;
                            }
                            index = fits.getFirst();
                        }
                        if (index >= ct.parameterCount() || !ct.parameterType(index).equals(h.parameterType(0))) {
                            problem(m, what + ": takes the call's arguments all at once: not yet");
                            continue;
                        }
                    }
                    if (k.equals("operation") && !h.parameterType(n).descriptorString().equals("L" + OPERATION + ";")) {
                        problem(m, what + ": value " + n + " isn't the Operation");
                        continue;
                    }
                    lines.add(String.join("\t", "wrap", s.name(), s.desc(), k, call.kind(), dots(call.owner()), call.name(), call.desc(),
                            String.valueOf(ordinal), String.valueOf(n), call.isVoid() ? "1" : "0", String.valueOf(index),
                            owner, hname, hdesc, self));
                }
                default -> {
                    // the reader said why
                }
            }
        }
    }

    /** A call (or field access) as an injection's {@code @At} names it. */
    private record Call(String kind, String owner, String name, String desc, int values, boolean isVoid) {
    }

    private Call call(String atValue, String atTarget, int opcode, List<String> args) {
        if (!atTarget.startsWith("L") || !atTarget.contains(";")) {
            return null;
        }
        String owner = atTarget.substring(1, atTarget.indexOf(';'));
        String rest = atTarget.substring(atTarget.indexOf(';') + 1);
        if (atValue.equals("INVOKE") && rest.contains("(")) {
            String name = rest.substring(0, rest.indexOf('('));
            String desc = rest.substring(rest.indexOf('('));
            boolean isStatic = game.isStaticMethod(owner, name, desc).orElse(false);
            int n = MethodTypeDesc.ofDescriptor(desc).parameterCount() + (isStatic ? 0 : 1);
            return new Call("call", owner, name, desc, n, desc.endsWith(")V"));
        }
        if (atValue.equals("FIELD") && rest.contains(":")) {
            String name = rest.substring(0, rest.indexOf(':'));
            String type = rest.substring(rest.indexOf(':') + 1);
            if (args.contains("array=get")) {
                return new Call("element", owner, name, type, 2, false);
            }
            if (args.stream().anyMatch(x -> x.startsWith("array="))) {
                return null;
            }
            boolean isStatic = opcode == 0xb2 || opcode == 0xb3
                    || opcode < 0 && game.isStaticField(owner, name).orElse(false);
            boolean put = opcode == 0xb5 || opcode == 0xb3;
            if (opcode < 0) {
                put = false;                // Mixin: a FIELD without an opcode is any access; reads are what's redirected in practice
            }
            int n = (isStatic ? 0 : 1) + (put ? 1 : 0);
            return new Call(put ? "sow" : "harvest", owner, name, type, n, put);
        }
        return null;
    }

    // --- what else in the jar names a translated mixin's instance members ------------------------------

    void others(String entry, byte[] bytes) {
        ClassModel cm;
        try {
            cm = ClassFile.of().parse(bytes);
        } catch (RuntimeException e) {
            return;
        }
        String self = cm.thisClass().asInternalName();
        if (gone.containsKey(self)) {
            return;
        }
        for (PoolEntry pe : cm.constantPool()) {
            if (pe instanceof MemberRefEntry ref && gone.containsKey(ref.owner().asInternalName())) {
                Set<String> members = gone.get(ref.owner().asInternalName());
                String key = ref instanceof FieldRefEntry ? ref.name().stringValue() + ":" : ref.name().stringValue() + ref.type().stringValue();
                if (members.contains(key)) {
                    problems.add(dots(self) + " reaches " + dots(ref.owner().asInternalName()) + "'s instance member " + ref.name()
                            + ", which became the graft's: not yet");
                }
            }
        }
    }
}
