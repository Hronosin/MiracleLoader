package io.github.hronosin.miracle.opwgb.translate;

import io.github.hronosin.miracle.opwgb.read.Dig;
import io.github.hronosin.miracle.opwgb.read.Expressions;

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
import java.lang.classfile.Instruction;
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
import java.util.Collections;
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
    static final String NOMEN = "Lio/github/hronosin/miracle/rgct/Nomen;";
    static final String OWN = "Lio/github/hronosin/miracle/rgct/Own;";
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
    /** The same, each with the mixin it's in (internal name; null when it's another class's): what exhume shows. */
    final List<Problem> located = new ArrayList<>();

    /** A problem of the translator's: in which mixin (internal name, or null), and what, as {@link #problems} has it. */
    public record Problem(String mixin, String text) {
    }
    /** The mixin classes rebuilt (by internal name): their instance members are gone, so nothing else may name them. */
    final Map<String, Set<String>> gone = new LinkedHashMap<>();
    /** A class mixin's one graft (internal names), when it has one: what its inner classes take for it (since 1.40). */
    final Map<String, String> soleGraft = new LinkedHashMap<>();
    /**
     * A class mixin's instance members as its one graft has them (since 1.46): {@code get:field},
     * {@code put:field} and {@code call:name+descriptor} to the graft's method and its descriptor.
     * What its inner classes reach through their outer object, the game's object now.
     */
    final Map<String, Map<String, String[]>> graftMembers = new LinkedHashMap<>();
    /** What of the game the translated code needs opened (sesame lines of the plan), whatever mixins apply. */
    final Set<String> opens = new java.util.LinkedHashSet<>();

    /** The game's class, opened if code outside its package can't name it. */
    private void openClass(String cls) {
        if (game.known() && !game.inJar(cls) && game.get(cls).isPresent() && !game.isPublic(cls)) {
            opens.add(String.join("\t", "sesame", "accessible", dots(cls), "-", "-"));
        }
    }

    /** A game member, opened if it isn't public ({@code desc} null for a field). */
    private void open(Game.Found f, String name, String desc) {
        if (game.inJar(f.owner())) {
            return;
        }
        openClass(f.owner());
        if (!f.isPublic()) {
            opens.add(String.join("\t", "sesame", "accessible", dots(f.owner()), name, desc == null ? "-" : desc));
        }
    }

    /**
     * What translated code reaches of the game that isn't public, opened: under Mixin that code
     * was the target's own, in its package (and a subclass of what it extends); here it's a graft
     * of the mod's package. The JDK's stays as it is.
     */
    private void reaches(byte[] bytes) {
        if (!game.known()) {
            return;
        }
        for (PoolEntry pe : ClassFile.of().parse(bytes).constantPool()) {
            switch (pe) {
                case FieldRefEntry f when ours(f.owner().asInternalName()) ->
                        game.declaringField(f.owner().asInternalName(), f.name().stringValue())
                                .ifPresent(d -> open(d, f.name().stringValue(), null));
                case MemberRefEntry m when ours(m.owner().asInternalName()) ->
                        game.declaring(m.owner().asInternalName(), m.name().stringValue(), m.type().stringValue())
                                .ifPresent(d -> open(d, m.name().stringValue(), m.type().stringValue()));
                case ClassEntry c -> {
                    String n = c.asInternalName().replaceFirst("^\\[+L?", "").replaceFirst(";$", "");
                    if (ours(n)) {
                        openClass(n);
                    }
                }
                default -> {
                }
            }
        }
    }

    /** Whether a class is one a sesame can open: not the JDK's, not an array. */
    private static boolean ours(String internal) {
        return !internal.startsWith("[") && !internal.startsWith("java/") && !internal.startsWith("javax/")
                && !internal.startsWith("jdk/") && !internal.startsWith("sun/") && !internal.startsWith("com/sun/");
    }

    /** A game field made settable (its final dropped). */
    private void mutable(String owner, String name) {
        opens.add(String.join("\t", "sesame", "mutable", dots(owner), name, "-"));
    }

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

    /**
     * Whether an interface a mixin implements goes on the target by name ({@code implement}), not
     * as one the graft extends: the game's (and the JDK's), which loading the graft would load
     * while the mods transform, before their patches are in.
     */
    boolean byName(String iface) {
        return !game.inJar(iface) && game.get(iface).isPresent();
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
        located.add(new Problem(mixin, what));
    }

    // --- an accessor mixin --------------------------------------------------------------------------

    /**
     * An interface mixin: accessors and invokers become limbs, and it's grafted as it is; its
     * static injectors are handlers like a class mixin's. Without accessors there's no graft. The
     * game's interfaces it extends go (a graft on a class gets them by name), so loading it loads
     * nothing of the game.
     */
    void accessor(String name, byte[] bytes, String side, List<String> targets, int defaultRequire) {
        ClassModel cm = ClassFile.of().parse(bytes);
        if (targets.size() != 1) {
            problem(name, "an accessor mixin for " + targets.size() + " classes: a limb reaches into one");
            return;
        }
        String t = targets.getFirst();
        if (game.known() && game.get(t).isEmpty() && !t.startsWith("net/minecraft/") && !t.startsWith("com/mojang/")
                && !t.startsWith("net/fabricmc/")) {
            absent(name, cm, side, t);
            return;                     // another mod's class, and that mod isn't here: it stays out (since 1.44)
        }
        tag = tagOf(name);
        targetCount = 1;
        // grafted when it has limbs (accessors, invokers) or default methods to give the target
        boolean limbs = cm.methods().stream().anyMatch(m -> m.flags().has(AccessFlag.ABSTRACT)
                || !m.flags().has(AccessFlag.STATIC) && m.code().isPresent())
                // or the mod's own interfaces to give the target (Lithium's ContainerMixin: Container becomes its inventories), since 1.40
                || cm.interfaces().stream().anyMatch(i -> !byName(i.asInternalName()))
                // or nothing at all: Mixin still puts the interface on the target, and a mod casts to it (Sodium's GameRendererAccessor), since 1.42
                || cm.methods().isEmpty();
        List<String> wrong = new ArrayList<>();
        Map<String, String> shadows = shadows(name, cm, t);
        // its handlers, named as the plan names them (a class mixin's are too): not the target's own (an overwrite's)
        Parts parts = parts(name, cm);
        Map<String, String> handlerNames = new LinkedHashMap<>();
        renames(parts).forEach((k, v) -> {
            MethodModel hm = parts.instance.stream().filter(x -> k.equals(x.methodName().stringValue() + x.methodType().stringValue()))
                    .findFirst().orElse(null);
            if (hm != null && handler(hm)) {
                handlerNames.put(k, v);
            }
        });
        Map<String, String> renamedHere = new LinkedHashMap<>(shadows);
        renamedHere.putAll(handlerNames);
        byte[] out = cf.transformClass(cm, (cb, e) -> {
            if (e instanceof MethodModel m && (!renamedHere.isEmpty() || !parts.staticShadowMethods.isEmpty())
                    && m.code().isPresent() && !m.flags().has(AccessFlag.STATIC)) {
                // the mixin's own calls of its shadows (the graft's limbs) and handlers: renamed
                String key = m.methodName().stringValue() + m.methodType().stringValue();
                // a handler is called by OPWGB's runtime, from outside: public, as a class mixin's are
                int flags = handlerNames.containsKey(key) ? publicize(m.flags().flagsMask()) : m.flags().flagsMask();
                cb.withMethod(renamedHere.getOrDefault(key, m.methodName().stringValue()), m.methodTypeSymbol(), flags,
                        mb -> mb.transform(m, java.lang.classfile.MethodTransform.dropping(me -> me instanceof AccessFlags)    // the flags above, not the method's
                                .andThen(java.lang.classfile.MethodTransform.transformingCode(
                                        shadowCalls(name, renamedHere).andThen(staticShadowCalls(name, parts, t, wrong))))));
                return;
            }
            if (e instanceof java.lang.classfile.Interfaces ifs) {
                cb.withInterfaceSymbols(ifs.interfaces().stream().filter(i -> !byName(i.asInternalName())).map(ClassEntry::asSymbol).toList());
                return;
            }
            if (e instanceof MethodModel m && m.flags().has(AccessFlag.STATIC) && !m.methodName().equalsString("<clinit>")) {
                String key = m.methodName().stringValue() + m.methodType().stringValue();
                staticAccessor(cb, m, t, wrong, parts.staticShadowMethods.isEmpty() || parts.staticShadowMethods.contains(key)
                        ? null : staticShadowCalls(name, parts, t, wrong));
                return;
            }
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
            } else if (shadows.containsKey(mname + m.methodType().stringValue())) {
                // a shadow of the target's own method: a limb that calls it, as Mixin's calls of it become the target's
                add.add(Annotation.of(ClassDesc.ofDescriptor(LIMB), AnnotationElement.ofString("method", dots(t) + "#" + mname)));
            } else {
                wrong.add("abstract method " + mname + " without @Accessor or @Invoker");
            }
            String renamed = shadows.getOrDefault(mname + m.methodType().stringValue(), mname);
            cb.withMethod(renamed, m.methodTypeSymbol(), m.flags().flagsMask(), mb -> {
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
        if (!wrong.isEmpty()) {
            wrong.forEach(w -> problem(name, w));
            return;
        }
        int problemsBefore = problems.size();
        List<String> lines = new ArrayList<>();
        lines.add(String.join("\t", "mixin", dots(name), side, dots(t), limbs ? dots(name) : "-"));
        if (limbs && !game.isInterface(t)) {
            for (ClassEntry iface : cm.interfaces()) {
                if (byName(iface.asInternalName())) {
                    lines.add(String.join("\t", "implement", dots(t), dots(iface.asInternalName())));
                }
            }
        }
        handlers(name, cm, parts, t, name, renames(parts), defaultRequire, lines);
        if (problems.size() > problemsBefore) {
            return;
        }
        classes.put(name + ".class", out);
        plan.addAll(lines);
    }

    /**
     * An interface mixin's shadows (since 1.40): its abstract methods, neither accessor nor invoker,
     * that the target itself declares, non-static, by name and descriptor (Lithium's getChunk, a
     * lambda's private method). Mixin makes the mixin's calls of them the target's; here each is a
     * limb that calls the target's, named as the graft's methods are, so it can't meet the target's
     * own. By name and descriptor: the limb's new name.
     */
    private Map<String, String> shadows(String name, ClassModel cm, String t) {
        Map<String, String> out = new LinkedHashMap<>();
        ClassModel target = game.known() ? game.get(t).orElse(null) : null;
        if (target == null) {
            return out;
        }
        for (MethodModel m : cm.methods()) {
            if (!m.flags().has(AccessFlag.ABSTRACT) || m.flags().has(AccessFlag.STATIC)) {
                continue;
            }
            List<Annotation> ma = Dig.annotations(m.findAttribute(Attributes.runtimeInvisibleAnnotations()),
                    m.findAttribute(Attributes.runtimeVisibleAnnotations()));
            if (Dig.find(ma, MIXIN + "gen/Accessor;") != null || Dig.find(ma, MIXIN + "gen/Invoker;") != null) {
                continue;
            }
            String n = m.methodName().stringValue();
            String d = m.methodType().stringValue();
            boolean own = target.methods().stream().anyMatch(x -> x.methodName().equalsString(n) && x.methodType().equalsString(d)
                    && !x.flags().has(AccessFlag.STATIC));
            if (own) {
                out.put(n + d, prefix + tag + "$" + n);
            }
        }
        return out;
    }

    /** Whether a mixin's method is a handler: an injector's or an overwrite. */
    private static boolean handler(MethodModel m) {
        List<Annotation> ma = Dig.annotations(m.findAttribute(Attributes.runtimeInvisibleAnnotations()),
                m.findAttribute(Attributes.runtimeVisibleAnnotations()));
        return Dig.injector(ma) != null || Dig.find(ma, MIXIN + "Overwrite;") != null;
    }

    /** The mixin's own calls (and method handles) of its shadows and handlers: renamed. */
    private static CodeTransform shadowCalls(String name, Map<String, String> shadows) {
        return (b, e) -> {
            if (e instanceof InvokeInstruction ii && ii.owner().asInternalName().equals(name)
                    && shadows.containsKey(ii.name().stringValue() + ii.type().stringValue())) {
                b.invoke(ii.opcode(), ii.owner().asSymbol(), shadows.get(ii.name().stringValue() + ii.type().stringValue()),
                        ii.typeSymbol(), ii.isInterface());
                return;
            }
            if (e instanceof InvokeDynamicInstruction indy) {
                List<ConstantDesc> args = new ArrayList<>();
                boolean changed = false;
                for (ConstantDesc a : indy.bootstrapArgs()) {
                    if (a instanceof DirectMethodHandleDesc h && h.owner().descriptorString().equals("L" + name + ";")
                            && shadows.containsKey(h.methodName() + h.lookupDescriptor())) {
                        args.add(MethodHandleDesc.ofMethod(h.kind(), h.owner(), shadows.get(h.methodName() + h.lookupDescriptor()),
                                MethodTypeDesc.ofDescriptor(h.lookupDescriptor())));
                        changed = true;
                    } else {
                        args.add(a);
                    }
                }
                if (changed) {
                    b.invokedynamic(DynamicCallSiteDesc.of(indy.bootstrapMethod(), indy.name().stringValue(), indy.typeSymbol(),
                            args.toArray(ConstantDesc[]::new)));
                    return;
                }
            }
            b.with(e);
        };
    }

    /**
     * An interface mixin's calls (and method handles) of its static {@code @Shadow}s (since 1.40):
     * the target's own static methods, opened if need be, as a class mixin's are (Lithium's
     * {@code BlockGetter.traverseBlocks}); the mixin's stand-in, which throws, is never called.
     */
    private CodeTransform staticShadowCalls(String name, Parts p, String t, List<String> wrong) {
        return (b, e) -> {
            if (e instanceof InvokeInstruction ii && ii.opcode() == Opcode.INVOKESTATIC && ii.owner().asInternalName().equals(name)
                    && p.staticShadowMethods.contains(ii.name().stringValue() + ii.type().stringValue())) {
                String was = target;
                target = t;
                try {
                    staticShadowCall(b, ii, p, ii.typeSymbol(), wrong);
                } finally {
                    target = was;
                }
                return;
            }
            if (e instanceof InvokeDynamicInstruction indy) {
                List<ConstantDesc> args = new ArrayList<>();
                boolean changed = false;
                for (ConstantDesc a : indy.bootstrapArgs()) {
                    String key = a instanceof DirectMethodHandleDesc h ? h.methodName() + h.lookupDescriptor() : null;
                    if (a instanceof DirectMethodHandleDesc h && h.owner().descriptorString().equals("L" + name + ";")
                            && (h.kind() == DirectMethodHandleDesc.Kind.STATIC || h.kind() == DirectMethodHandleDesc.Kind.INTERFACE_STATIC)
                            && p.staticShadowMethods.contains(key)) {
                        String real = p.shadowMethods.get(key);
                        Optional<Game.Found> d = game.declaring(t, real, h.lookupDescriptor());
                        if (d.isEmpty()) {
                            wrong.add("a method reference to the target's static " + real + ", which the game's " + dots(t) + " hasn't got");
                            args.add(a);
                        } else {
                            open(d.get(), real, h.lookupDescriptor());
                            args.add(MethodHandleDesc.ofMethod(d.get().isInterface() ? DirectMethodHandleDesc.Kind.INTERFACE_STATIC
                                    : DirectMethodHandleDesc.Kind.STATIC, ClassDesc.ofInternalName(d.get().owner()), real,
                                    MethodTypeDesc.ofDescriptor(h.lookupDescriptor())));
                            changed = true;
                        }
                    } else {
                        args.add(a);
                    }
                }
                if (changed) {
                    b.invokedynamic(DynamicCallSiteDesc.of(indy.bootstrapMethod(), indy.name().stringValue(), indy.typeSymbol(),
                            args.toArray(ConstantDesc[]::new)));
                    return;
                }
            }
            b.with(e);
        };
    }

    /**
     * A static {@code @Accessor} or {@code @Invoker} (a constructor's too): its body (Mixin's
     * stand-in that throws) becomes the access itself, the member opened if need be. Any other
     * static method stays as it is.
     */
    private void staticAccessor(java.lang.classfile.ClassBuilder cb, MethodModel m, String t, List<String> wrong, CodeTransform calls) {
        List<Annotation> ma = Dig.annotations(m.findAttribute(Attributes.runtimeInvisibleAnnotations()),
                m.findAttribute(Attributes.runtimeVisibleAnnotations()));
        Annotation acc = Dig.find(ma, MIXIN + "gen/Accessor;");
        Annotation inv = Dig.find(ma, MIXIN + "gen/Invoker;");
        if (acc == null && inv == null) {
            if (m.flags().has(AccessFlag.PRIVATE)) {        // a handler, perhaps: OPWGB's runtime calls it
                cb.withMethod(m.methodName(), m.methodType(), publicize(m.flags().flagsMask()), mb -> m.forEach(me -> {
                    if (me instanceof CodeModel code && calls != null) {
                        mb.transformCode(code, calls);
                    } else if (!(me instanceof AccessFlags)) {
                        mb.with(me);
                    }
                }));
            } else if (calls != null && m.code().isPresent()) {
                cb.transformMethod(m, java.lang.classfile.MethodTransform.transformingCode(calls));
            } else {
                cb.with(m);
            }
            return;
        }
        String mname = m.methodName().stringValue();
        MethodTypeDesc type = m.methodTypeSymbol();
        ClassDesc owner = ClassDesc.ofInternalName(t);
        java.util.function.Consumer<CodeBuilder> body;
        if (acc != null) {
            String field = Dig.strings(Dig.element(acc, "value")).stream().findFirst().orElse("");
            if (field.isEmpty()) {
                field = accessorField(t, mname);
            }
            Optional<Game.Found> d = field == null || !game.known() ? Optional.empty() : game.declaringField(t, field);
            if (field == null || game.known() && d.isEmpty()) {
                wrong.add("@Accessor " + mname + ": no static field of " + dots(t) + " by that name");
                cb.with(m);
                return;
            }
            String f = field;
            d.ifPresent(x -> open(x, f, null));
            boolean set = type.parameterCount() == 1;
            if (set && d.isPresent() && (d.get().flags() & ClassFile.ACC_FINAL) != 0) {
                if (Dig.find(ma, MIXIN + "Mutable;") == null) {
                    wrong.add("@Accessor " + mname + ": sets the final " + f + " without @Mutable");
                }
                mutable(d.get().owner(), f);
            }
            ClassDesc fieldOwner = d.map(x -> ClassDesc.ofInternalName(x.owner())).orElse(owner);
            body = set
                    ? b -> {
                        b.loadLocal(TypeKind.from(type.parameterType(0)), 0);
                        b.putstatic(fieldOwner, f, type.parameterType(0));
                        b.return_();
                    }
                    : b -> {
                        b.getstatic(fieldOwner, f, type.returnType());
                        b.return_(TypeKind.from(type.returnType()));
                    };
        } else {
            String method = Dig.strings(Dig.element(inv, "value")).stream().findFirst().orElse("");
            if (method.isEmpty()) {
                method = decap(mname.replaceFirst("^(call|invoke|new|create)", ""));
                if (type.returnType().equals(owner) && game.known() && game.method(t, method, type.descriptorString()).isEmpty()) {
                    method = "<init>";            // Mixin: an invoker returning the target, named for no method, is a constructor's
                }
            }
            if (method.equals("<init>")) {
                MethodTypeDesc ctor = MethodTypeDesc.of(ConstantDescs.CD_void, type.parameterList().toArray(ClassDesc[]::new));
                Optional<java.lang.classfile.MethodModel> c = game.known() ? game.method(t, "<init>", ctor.descriptorString()) : Optional.empty();
                if (game.known() && c.isEmpty()) {
                    wrong.add("@Invoker " + mname + ": " + dots(t) + " has no constructor " + ctor.descriptorString());
                    cb.with(m);
                    return;
                }
                c.ifPresent(x -> open(new Game.Found(t, false, x.flags().flagsMask()), "<init>", ctor.descriptorString()));
                openClass(t);
                body = b -> {
                    b.new_(owner);
                    b.dup();
                    int slot = 0;
                    for (ClassDesc pt : type.parameterList()) {
                        b.loadLocal(TypeKind.from(pt), slot);
                        slot += TypeKind.from(pt).slotSize();
                    }
                    b.invokespecial(owner, "<init>", ctor);
                    b.return_(TypeKind.REFERENCE);
                };
            } else {
                String mm = method;
                Optional<Game.Found> d = game.known() ? game.declaring(t, mm, type.descriptorString()) : Optional.empty();
                if (game.known() && d.isEmpty()) {
                    wrong.add("@Invoker " + mname + ": " + dots(t) + " has no static " + mm + type.descriptorString());
                    cb.with(m);
                    return;
                }
                d.ifPresent(x -> open(x, mm, type.descriptorString()));
                ClassDesc methodOwner = d.map(x -> ClassDesc.ofInternalName(x.owner())).orElse(owner);
                boolean itf = d.map(Game.Found::isInterface).orElse(false);
                body = b -> {
                    int slot = 0;
                    for (ClassDesc pt : type.parameterList()) {
                        b.loadLocal(TypeKind.from(pt), slot);
                        slot += TypeKind.from(pt).slotSize();
                    }
                    b.invokestatic(methodOwner, mm, type, itf);
                    b.return_(TypeKind.from(type.returnType()));
                };
            }
        }
        java.util.function.Consumer<CodeBuilder> code = body;
        cb.withMethod(m.methodName(), m.methodType(), m.flags().flagsMask(), mb -> {
            for (MethodElement me : m) {
                if (!(me instanceof CodeModel) && !(me instanceof AccessFlags)) {
                    mb.with(me);
                }
            }
            mb.withCode(code);
        });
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
        final Map<String, String> accessors = new LinkedHashMap<>();       // name+desc of an @Accessor -> its field ("": by its name)
        final Set<String> mutableAccessors = new HashSet<>();
        final List<MethodModel> instance = new ArrayList<>();
        final List<MethodModel> statics = new ArrayList<>();
        final List<MethodModel> ctors = new ArrayList<>();
        final Set<String> staticKeys = new HashSet<>();                    // the mixin's own static methods
        String superName = "java/lang/Object";                             // what the mixin extends
        final List<String> interfaces = new ArrayList<>();                 // what it implements
        final Set<String> declared = new HashSet<>();                      // instance name+desc
        final Set<String> ducks = new HashSet<>();                         // name+desc the mixin's interfaces want
        final Map<String, String> superCalls = new LinkedHashMap<>();      // super limb name+desc -> the method's name
    }

    /** A method a class mixin adds to a target: its graft interface (dotted), its name there and its descriptor there. */
    private record Added(String graft, String name, String desc) {
    }

    /** What the jar's class mixins add to each target (internal name), by the method's own name and descriptor. */
    private final Map<String, Map<String, Added>> added = new LinkedHashMap<>();

    // --- a mixin of a mixin (since OPWGB 1.15) ----------------------------------------------------------

    /** The jar's class mixins, by internal name: a mixin may extend one, the way its target extends that one's. */
    private final Map<String, ClassModel> classMixins = new LinkedHashMap<>();
    private final Map<String, List<String>> classTargets = new LinkedHashMap<>();
    private final Map<String, Parts> classParts = new LinkedHashMap<>();

    void known(String name, byte[] bytes, List<String> targets) {
        classMixins.put(name, ClassFile.of().parse(bytes));
        classTargets.put(name, targets);
    }

    /**
     * A mixin this one extends: what it's made of, the target of its that this one's target is or
     * extends, and its graft there with the names in it. Mixin merges it into that class, so what
     * it declares is inherited; here that class has its graft, which this one's target has too.
     */
    private record Above(String mixin, Parts p, String t, String g, String tag, Map<String, String> renamed) {
    }

    /** The mixins {@code p}'s extends, nearest first, over the target {@code t}; none when it extends no mixin. */
    private List<Above> above(Parts p, String t) {
        List<Above> out = new ArrayList<>();
        String of = t;
        for (String s = p.superName; of != null && classMixins.containsKey(s); ) {
            List<String> targets = classTargets.get(s);
            int at = -1;
            for (String c = of; c != null && at < 0; c = game.superOf(c)) {
                at = targets.indexOf(c);
            }
            if (at < 0) {
                break;                          // not a class over this target: Mixin refuses it too
            }
            String name = s;
            Parts up = classParts.computeIfAbsent(s, k -> parts(name, classMixins.get(name)));
            String was = tag;
            tag = tagOf(s) + (targets.size() > 1 ? String.valueOf(at + 1) : "");
            out.add(new Above(s, up, targets.get(at), graftName(s, at, targets.size()), tag, renames(up, targets.get(at))));
            tag = was;
            of = targets.get(at);
            s = up.superName;
        }
        return out;
    }

    /** What {@code p}'s mixin extends past the mixins it extends: a class of the game's, or Object. */
    private String superPast(Parts p, String t) {
        List<Above> above = above(p, t);
        return above.isEmpty() ? p.superName : above.getLast().p().superName;
    }

    /** The name a method of the mixin's has where a mixin it extends adds the method it overrides; null if none does. */
    private String overridden(Parts p, String t, MethodModel m) {
        if (t == null || !game.known() || m.flags().has(AccessFlag.PRIVATE) || handler(m)
                || game.method(t, m.methodName().stringValue(), m.methodType().stringValue()).isPresent()) {
            return null;
        }
        String key = m.methodName().stringValue() + m.methodType().stringValue();
        for (Above a : above(p, t)) {
            if (a.renamed().containsKey(key) && a.p().instance.stream().anyMatch(x -> !x.flags().has(AccessFlag.PRIVATE) && !handler(x)
                    && key.equals(x.methodName().stringValue() + x.methodType().stringValue()))) {
                return a.renamed().get(key);
            }
        }
        return null;
    }

    /** A limb's or a field accessor's name in the graft of a mixin above. */
    private String nameIn(Above a, java.util.function.Supplier<String> name) {
        String was = tag;
        tag = a.tag();
        try {
            return name.get();
        } finally {
            tag = was;
        }
    }

    /** A call of what a mixin this one extends declares or shadows. False if none of them does. */
    private boolean aboveCall(CodeBuilder b, InvokeInstruction ii, Parts p, MethodTypeDesc type, List<String> wrong) {
        String name = ii.name().stringValue();
        String desc = ii.type().stringValue();
        String key = name + desc;
        for (Above a : above(p, target)) {
            ClassDesc ga = ClassDesc.ofInternalName(a.g());
            MethodTypeDesc there = map(type, a.mixin(), a.g());
            if (ii.opcode() == Opcode.INVOKESTATIC ? a.p().staticKeys.contains(key) : a.renamed().containsKey(key)) {
                if (ii.opcode() == Opcode.INVOKESTATIC) {
                    b.invokestatic(ClassDesc.ofInternalName(a.mixin()), name, there);
                } else {
                    b.invokeinterface(ga, a.renamed().get(key), there);
                }
                return true;
            }
            if (a.p().accessors.containsKey(key)) {
                b.invokeinterface(ga, nameIn(a, () -> limbName(name)), there);
                return true;
            }
            if (a.p().shadowMethods.containsKey(key)) {
                String real = a.p().shadowMethods.get(key);
                Optional<Game.Found> d = game.declaring(a.t(), real, desc);
                if (d.isEmpty()) {
                    wrong.add("calls " + real + desc + ", which " + dots(a.mixin()) + " shadows and the game's " + dots(a.t()) + " hasn't got");
                    b.with(ii);
                } else {
                    direct(b, d.get(), ii.opcode() == Opcode.INVOKESTATIC, real, desc, type);
                }
                return true;
            }
            if (ii.opcode() != Opcode.INVOKESTATIC && a.p().ducks.contains(key)) {
                Optional<Game.Found> d = game.declaring(ownInterfaceOwner(a.p(), name, desc), name, desc);
                if (d.isPresent()) {
                    b.invokeinterface(ClassDesc.ofInternalName(d.get().owner()), name, type);
                    return true;
                }
            }
        }
        return false;
    }

    /** A field of a mixin this one extends: its graft's, or the game's it shadows. False if none of them has it. */
    private boolean aboveField(CodeBuilder b, FieldInstruction fi, Parts p, ClassDesc type, List<String> wrong) {
        String f = fi.name().stringValue();
        boolean get = fi.opcode() == Opcode.GETFIELD || fi.opcode() == Opcode.GETSTATIC;
        for (Above a : above(p, target)) {
            if (a.p().ownFields.containsKey(f)) {
                ClassDesc there = map(type, a.mixin(), a.g());
                b.invokeinterface(ClassDesc.ofInternalName(a.g()), nameIn(a, () -> accessorName(f)),
                        get ? MethodTypeDesc.of(there) : MethodTypeDesc.of(ConstantDescs.CD_void, there));
                return true;
            }
            if (a.p().shadowFieldTarget.containsKey(f)) {
                String real = a.p().shadowFieldTarget.get(f);
                Optional<Game.Found> d = game.declaringField(a.t(), real);
                if (d.isEmpty()) {
                    wrong.add("reaches " + real + ", which " + dots(a.mixin()) + " shadows and the game's " + dots(a.t()) + " hasn't got");
                    b.with(fi);
                    return true;
                }
                open(d.get(), real, null);
                if (!get && (d.get().flags() & ClassFile.ACC_FINAL) != 0) {
                    if (!a.p().mutable.contains(f)) {
                        wrong.add("sets the game's final field " + real + ", which " + dots(a.mixin()) + " shadows without @Mutable");
                    }
                    mutable(d.get().owner(), real);
                }
                b.fieldAccess(fi.opcode(), ClassDesc.ofInternalName(d.get().owner()), real, type);
                return true;
            }
            if (a.p().staticFields.contains(f)) {
                b.fieldAccess(fi.opcode(), ClassDesc.ofInternalName(a.mixin()), f, type);
                return true;
            }
        }
        return false;
    }

    /** What {@code super.name(...)} calls: the method's name in the target's superclass, a mixin's there under its graft's name. */
    private String superName(Parts p, String name, String desc) {
        for (Above a : above(p, target)) {
            if (a.renamed().containsKey(name + desc)) {
                return a.renamed().get(name + desc);
            }
            if (a.p().shadowMethods.containsKey(name + desc)) {
                return a.p().shadowMethods.get(name + desc);
            }
        }
        return name;
    }

    private void direct(CodeBuilder b, Game.Found d, boolean isStatic, String name, String desc, MethodTypeDesc type) {
        open(d, name, desc);
        ClassDesc owner = ClassDesc.ofInternalName(d.owner());
        if (isStatic) {
            b.invokestatic(owner, name, type, d.isInterface());
        } else if (d.isInterface()) {
            b.invokeinterface(owner, name, type);
        } else {
            b.invokevirtual(owner, name, type);
        }
    }

    /**
     * Notes the methods a class mixin adds to its targets, as its graft will have them (renamed): an
     * injection naming one of them, this mixin's or another's of the jar, goes into the graft's
     * method, as Mixin merges every mixin's methods before it injects. Before any is translated.
     */
    void grafting(String name, byte[] bytes, List<String> targets) {
        ClassModel cm = ClassFile.of().parse(bytes);
        String baseTag = tagOf(name);
        String was = tag;
        Parts p = parts(name, cm);
        for (int i = 0; i < targets.size(); i++) {
            String t = targets.get(i);
            if (game.known() && (game.get(t).isEmpty() || game.isInterface(t))) {
                continue;
            }
            String g = graftName(name, i, targets.size());
            tag = baseTag + (targets.size() > 1 ? String.valueOf(i + 1) : "");
            Map<String, String> renamed = renames(p, t);
            for (MethodModel mm : p.instance) {
                String key = mm.methodName().stringValue() + mm.methodType().stringValue();
                List<Annotation> ma = Dig.annotations(mm.findAttribute(Attributes.runtimeInvisibleAnnotations()),
                        mm.findAttribute(Attributes.runtimeVisibleAnnotations()));
                boolean unique = Dig.find(ma, MIXIN + "Unique;") != null;
                if (Dig.injector(ma) != null || Dig.find(ma, MIXIN + "Overwrite;") != null || mm.flags().has(AccessFlag.SYNTHETIC)
                        || !unique && game.method(t, mm.methodName().stringValue(), mm.methodType().stringValue()).isPresent()) {
                    continue;                   // a handler, an overwrite: not a method of the class
                }
                added.computeIfAbsent(t, k -> new LinkedHashMap<>()).putIfAbsent(key,
                        new Added(dots(g), renamed.get(key), map(mm.methodType().stringValue(), name, g)));
            }
        }
        tag = was;
    }

    /** The methods mixins add to {@code t} that a selector names (a name alone: each of that name), none when the game has it. */
    private List<Added> addedFor(String t, String selector) {
        String s = selector.startsWith("L") && selector.contains(";") ? selector.substring(selector.indexOf(';') + 1) : selector;
        int paren = s.indexOf('(');
        String name = paren < 0 ? s : s.substring(0, paren);
        List<Added> out = new ArrayList<>();
        added.getOrDefault(t, Map.of()).forEach((key, a) -> {
            if (paren < 0 ? key.substring(0, key.indexOf('(')).equals(name) : key.equals(s)) {
                out.add(a);
            }
        });
        return out;
    }

    void classMixin(String name, byte[] bytes, String side, List<String> targets, int defaultRequire) {
        ClassModel cm = ClassFile.of().parse(bytes);
        if (io.github.hronosin.miracle.opwgb.read.EnumMixin.is(cm)) {
            enumMixin(name, cm, side, targets);
            return;
        }
        String baseTag = tagOf(name);
        tag = baseTag;
        targetCount = targets.size();
        Parts p = parts(name, cm);
        int problemsBefore = problems.size();
        List<String> lines = new ArrayList<>();
        List<String> grafts = new ArrayList<>();
        List<String> grafted = new ArrayList<>();                       // their targets
        List<String> graftedTags = new ArrayList<>();                   // and the names they were made with
        for (int i = 0; i < targets.size(); i++) {
            String t = targets.get(i);
            String g = graftName(name, i, targets.size());
            // a graft's own names, each target's: a class extending two of them would get both
            tag = baseTag + (targets.size() > 1 ? String.valueOf(i + 1) : "");
            if (game.known() && game.get(t).isEmpty()) {
                if (t.startsWith("net/minecraft/") || t.startsWith("com/mojang/")) {
                    problem(name, "the game has no " + dots(t));
                } else {
                    absent(name, cm, side, t);
                }
                continue;               // another mod's class (an integration with a mod that isn't here): it stays out
            }
            if (game.isInterface(t)) {
                problem(name, "a mixin into an interface (" + dots(t) + "): grafts go onto classes");
                continue;
            }
            Map<String, String> renamed = renames(p, t);
            // nothing of the instance's (only static handlers): nothing to graft
            boolean empty = p.instance.isEmpty() && p.ownFields.isEmpty() && p.shadowFields.isEmpty()
                    && p.staticShadowMethods.containsAll(p.shadowMethods.keySet()) && cm.interfaces().isEmpty();
            lines.add(String.join("\t", "mixin", dots(name), side, dots(t), empty ? "-" : dots(g)));
            for (ClassEntry iface : cm.interfaces()) {
                if (byName(iface.asInternalName())) {
                    lines.add(String.join("\t", "implement", dots(t), dots(iface.asInternalName())));
                }
            }
            handlers(name, cm, p, t, g, renamed, defaultRequire, lines);
            byte[] graft = empty ? null : graft(name, cm, p, t, g, renamed);
            if (graft != null) {
                classes.put(g + ".class", graft);
                reaches(graft);
                grafts.add(g);
                grafted.add(t);
                graftedTags.add(tag);
            }
        }
        if (grafts.size() == 1) {
            tag = graftedTags.getFirst();       // the husk reaches into that one graft
        }
        if (problems.size() > problemsBefore) {
            return;
        }
        byte[] husk = husk(name, cm, p, grafts.size() == 1 ? grafts.getFirst() : null, grafts.size() == 1 ? grafted.getFirst() : null,
                renames(p, grafts.size() == 1 ? grafted.getFirst() : null));
        if (husk != null) {
            classes.put(name + ".class", husk);
            reaches(husk);
            plan.addAll(lines);
            Set<String> instanceMembers = new HashSet<>(p.declared);
            p.ownFields.keySet().forEach(f -> instanceMembers.add(f + ":"));
            p.shadowFields.keySet().forEach(f -> instanceMembers.add(f + ":"));
            gone.put(name, instanceMembers);
            if (grafts.size() == 1) {
                soleGraft.put(name, grafts.getFirst());
                graftMembers.put(name, graftMembers(name, p, grafts.getFirst(), renames(p, grafted.getFirst())));
            }
        }
    }

    /** {@link #graftMembers} of a mixin with one graft, its tag the graft's. */
    private Map<String, String[]> graftMembers(String m, Parts p, String g, Map<String, String> renamed) {
        Map<String, String[]> out = new LinkedHashMap<>();
        for (var e : p.shadowFields.entrySet()) {
            String type = map(e.getValue().fieldType().stringValue(), m, g);
            out.put("get:" + e.getKey(), new String[] {limbName(e.getKey()), "()" + type});
            if (p.writtenShadows.contains(e.getKey())) {
                out.put("put:" + e.getKey(), new String[] {limbName(e.getKey()), "(" + type + ")V"});
            }
        }
        for (var e : p.ownFields.entrySet()) {
            String type = map(e.getValue().fieldType().stringValue(), m, g);
            out.put("get:" + e.getKey(), new String[] {accessorName(e.getKey()), "()" + type});
            out.put("put:" + e.getKey(), new String[] {accessorName(e.getKey()), "(" + type + ")V"});
        }
        for (String key : p.shadowMethods.keySet()) {
            if (!p.staticShadowMethods.contains(key)) {
                String desc = key.substring(key.indexOf('('));
                out.put("call:" + key, new String[] {limbName(key.substring(0, key.indexOf('('))), map(desc, m, g)});
            }
        }
        for (var e : renamed.entrySet()) {
            String key = e.getKey();
            out.put("call:" + key, new String[] {e.getValue(), map(key.substring(key.indexOf('(')), m, g)});
        }
        return out;
    }

    // --- an enum mixin (since OPWGB 1.11) -----------------------------------------------------------

    /**
     * An enum mixin: each constant an {@code enum} plan line (RGCT's {@code enumConstant} on the
     * target), its other arguments made by a static method {@code <prefix>enum$<NAME>} the mixin
     * class becomes a holder of (nothing else is left of it: under Mixin it was merged away).
     */
    private void enumMixin(String name, ClassModel cm, String side, List<String> targets) {
        io.github.hronosin.miracle.opwgb.read.EnumMixin.Result r = io.github.hronosin.miracle.opwgb.read.EnumMixin.read(cm);
        if (r.problem() != null) {
            problem(name, "an enum mixin: " + r.problem());
            return;
        }
        if (targets.size() != 1) {
            problem(name, "an enum mixin of " + targets.size() + " targets: not yet");
            return;
        }
        String t = targets.getFirst();
        if (game.known()) {
            Optional<ClassModel> tm = game.get(t);
            if (tm.isEmpty()) {
                if (t.startsWith("net/minecraft/") || t.startsWith("com/mojang/")) {
                    problem(name, "the game has no " + dots(t));
                } else {
                    absent(name, cm, side, t);
                }
                return;                 // another mod's enum: it stays out
            }
            if (!tm.get().flags().has(AccessFlag.ENUM)) {
                problem(name, "an enum mixin into " + dots(t) + ", which isn't an enum");
                return;
            }
            for (io.github.hronosin.miracle.opwgb.read.EnumMixin.Constant c : r.constants()) {
                if (game.method(t, "<init>", c.constructor()).isEmpty()) {
                    problem(name, "constant " + c.name() + " is made with a constructor " + c.constructor() + " the game's "
                            + dots(t) + " hasn't got");
                    return;
                }
            }
        }
        List<String> lines = new ArrayList<>();
        lines.add(String.join("\t", "mixin", dots(name), side, dots(t), "-"));
        byte[] holder = cf.build(ClassDesc.ofInternalName(name), cb -> {
            cb.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_FINAL | ClassFile.ACC_SUPER);
            cb.withSuperclass(ConstantDescs.CD_Object);
            for (io.github.hronosin.miracle.opwgb.read.EnumMixin.Constant c : r.constants()) {
                String method = prefix + "enum$" + c.name();
                lines.add(String.join("\t", "enum", dots(t), c.name(), c.constructor(), dots(name), method));
                MethodTypeDesc ctor = MethodTypeDesc.ofDescriptor(c.constructor());
                cb.withMethodBody(method, MethodTypeDesc.of(ConstantDescs.CD_Object.arrayType()),
                        ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC, b -> enumArguments(b, c, ctor));
            }
        });
        classes.put(name + ".class", holder);
        reaches(holder);
        plan.addAll(lines);
    }

    /** The constant's arguments after its name and ordinal, as the mixin made them, boxed into one array. */
    private static void enumArguments(CodeBuilder b, io.github.hronosin.miracle.opwgb.read.EnumMixin.Constant c, MethodTypeDesc ctor) {
        c.arguments().forEach(b::with);
        int n = ctor.parameterCount() - 2;
        int[] slots = new int[n];
        for (int i = 0; i < n; i++) {
            slots[i] = b.allocateLocal(TypeKind.from(ctor.parameterType(i + 2)));
        }
        for (int i = n - 1; i >= 0; i--) {
            b.storeLocal(TypeKind.from(ctor.parameterType(i + 2)), slots[i]);
        }
        b.loadConstant(n);
        b.anewarray(ConstantDescs.CD_Object);
        for (int i = 0; i < n; i++) {
            ClassDesc type = ctor.parameterType(i + 2);
            b.dup();
            b.loadConstant(i);
            b.loadLocal(TypeKind.from(type), slots[i]);
            if (type.isPrimitive()) {
                ClassDesc box = switch (type.descriptorString()) {
                    case "Z" -> ConstantDescs.CD_Boolean;
                    case "C" -> ConstantDescs.CD_Character;
                    case "B" -> ConstantDescs.CD_Byte;
                    case "S" -> ConstantDescs.CD_Short;
                    case "I" -> ConstantDescs.CD_Integer;
                    case "J" -> ConstantDescs.CD_Long;
                    case "F" -> ConstantDescs.CD_Float;
                    default -> ConstantDescs.CD_Double;
                };
                b.invokestatic(box, "valueOf", MethodTypeDesc.of(box, type));
            }
            b.aastore();
        }
        b.areturn();
    }

    private Parts parts(String name, ClassModel cm) {
        Parts p = new Parts();
        p.superName = cm.superclass().map(ClassEntry::asInternalName).orElse("java/lang/Object");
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
                Annotation acc = isStatic ? null : Dig.find(ma, MIXIN + "gen/Accessor;");
                Annotation inv = isStatic ? null : Dig.find(ma, MIXIN + "gen/Invoker;");
                String real = mname.startsWith(pre) ? mname.substring(pre.length()) : mname;
                if (acc != null) {
                    // an @Accessor in a class mixin (since 1.40): a limb to the field, as an accessor mixin's
                    p.accessors.put(key, Dig.strings(Dig.element(acc, "value")).stream().findFirst().orElse(""));
                    if (Dig.find(ma, MIXIN + "Mutable;") != null) {
                        p.mutableAccessors.add(key);
                    }
                } else if (inv != null) {
                    // an @Invoker in a class mixin (since 1.40): a limb to the method it names
                    String method = Dig.strings(Dig.element(inv, "value")).stream().findFirst().orElse("");
                    real = method.isEmpty() ? decap(mname.replaceFirst("^(call|invoke)", "")) : method;
                }
                p.shadowMethods.put(key, real);
                if (isStatic) {
                    p.staticShadowMethods.add(key);
                }
            } else if (isStatic || mname.equals("<clinit>")) {
                p.statics.add(m);
                p.staticKeys.add(key);
            } else {
                p.instance.add(m);
                p.declared.add(key);
            }
        }
        for (ClassEntry i : cm.interfaces()) {
            ducks(i.asInternalName(), p.ducks, new HashSet<>());
            p.interfaces.add(i.asInternalName());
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

    /** Each instance method's name in the graft: the mod's prefix and the mixin's name, but for what a duck interface asks for. */
    private Map<String, String> renames(Parts p) {
        return renames(p, null);
    }

    /**
     * {@link #renames(Parts)} for a graft onto {@code t} (since 1.40): a method keeps its name where
     * Mixin's merged method meets another of that name: what a duck interface asks for, and what
     * the target inherits (a superclass's method, an interface's). The graft marks it {@link #OWN}:
     * the class makes it its own, as Mixin does, so it overrides the superclass's and beats every
     * interface's default. Not where the target declares it itself: that's an overwrite, whose
     * handler, called on the object, would be the overwritten method again; it's renamed.
     */
    private Map<String, String> renames(Parts p, String t) {
        Map<String, String> out = new LinkedHashMap<>();
        boolean known = t != null && game.known();
        for (MethodModel m : p.instance) {
            String n = m.methodName().stringValue();
            String d = m.methodType().stringValue();
            String key = n + d;
            // the mixin's own name in it: two mixins of one target may each have a method of one name (Mixin renames handlers too)
            boolean keep = !known ? p.ducks.contains(key)
                    : game.method(t, n, d).isEmpty() && !m.flags().has(AccessFlag.PRIVATE) && !handler(m)
                    && (p.ducks.contains(key) || inherits(t, n, d));
            String over = keep ? null : overridden(p, t, m);        // a mixin's method over another's: under that one's name
            out.put(key, keep ? n : over != null ? over : prefix + tag + "$" + n);
        }
        return out;
    }

    /** The methods of a graft onto {@code t} that the class makes its own ({@link #OWN}): those that keep their names. */
    private Set<String> owned(Parts p, String t, Map<String, String> renamed) {
        Set<String> out = new HashSet<>();
        if (t == null || !game.known()) {
            return out;
        }
        for (MethodModel m : p.instance) {
            String key = m.methodName().stringValue() + m.methodType().stringValue();
            if (m.methodName().equalsString(renamed.get(key)) || overridden(p, t, m) != null) {
                out.add(key);
            }
        }
        return out;
    }

    /** Whether {@code t} inherits an instance method {@code name desc}: a superclass's (not private) or an interface's. */
    private boolean inherits(String t, String name, String desc) {
        for (String c = game.superOf(t); c != null; c = game.superOf(c)) {
            Optional<MethodModel> m = game.method(c, name, desc);
            if (m.isPresent() && !m.get().flags().has(AccessFlag.STATIC) && !m.get().flags().has(AccessFlag.PRIVATE)) {
                return true;
            }
        }
        Set<String> seen = new HashSet<>();
        for (String c = t; c != null; c = game.superOf(c)) {
            for (ClassEntry i : game.get(c).map(ClassModel::interfaces).orElse(List.of())) {
                if (interfaceHas(i.asInternalName(), name, desc, seen)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean interfaceHas(String iface, String name, String desc, Set<String> seen) {
        if (!seen.add(iface)) {
            return false;
        }
        Optional<MethodModel> m = game.method(iface, name, desc);
        if (m.isPresent() && !m.get().flags().has(AccessFlag.STATIC) && !m.get().flags().has(AccessFlag.PRIVATE)) {
            return true;
        }
        for (ClassEntry i : game.get(iface).map(ClassModel::interfaces).orElse(List.of())) {
            if (interfaceHas(i.asInternalName(), name, desc, seen)) {
                return true;
            }
        }
        return false;
    }

    /**
     * A mixin field's accessors in the graft: never the name of one of its methods (a duck's getter
     * may be the field's name), and the mixin's own (two mixins' fields of one name are two fields,
     * as under Mixin; RGCT takes a mod's one name for one field).
     */
    private String accessorName(String field) {
        return prefix + "field$" + tag + "$" + (field.startsWith(prefix) ? field.substring(prefix.length()) : field);
    }

    private String limbName(String member) {
        return prefix + "limb$" + tag + "$" + member;
    }

    private String tag = "";      // the class mixin being translated: its simple name (tagOf)

    /** Every mixin of the mod (internal names): a mixin's tag tells it from the others'. */
    private final Set<String> mixinNames = new java.util.LinkedHashSet<>();
    /** The config the mixins translated next are of, and whether a target of theirs that isn't there stops the game (Compat). */
    private String config = "-";
    private boolean strict;

    /** The mixins translated next are of {@code config}; {@code strict}: a target that isn't there stops the game, as under Fabric. */
    void from(String config, boolean strict) {
        this.config = config;
        this.strict = strict;
    }

    /**
     * A target that's another mod's class, and that mod isn't here (since 1.44): the plan says so,
     * and the game says it as Mixin does when it prepares the mixin ({@code MixinInfo.getTargetClass}):
     * a warning, or for a {@code strict} config an error that stops the game. A {@code @Pseudo}
     * mixin's ("virtual") is skipped without a word (Mixin logs it at debug).
     */
    private void absent(String name, ClassModel cm, String side, String t) {
        if (t.startsWith("net/fabricmc/")) {
            return;                     // Fabric API's: Miracle Embroidery's, the stand-in it has or hasn't got (left out, as before)
        }
        if (Dig.find(Dig.annotations(cm.findAttribute(Attributes.runtimeInvisibleAnnotations()),
                cm.findAttribute(Attributes.runtimeVisibleAnnotations())), MIXIN + "Pseudo;") != null) {
            return;
        }
        plan.add(String.join("\t", "absent", dots(name), side, dots(t), config, strict ? "1" : "0"));
    }

    /** The mod's mixins, all of them, before any is translated. */
    void mixinNames(java.util.Collection<String> names) {
        mixinNames.addAll(names);
    }

    /**
     * A mixin's name in what its graft names (its handlers, limbs, fields' accessors): its simple
     * name; with as much of its package before it as tells it from another mixin's of that simple
     * name (since 1.40: two mixins named alike would name one limb or one field twice).
     */
    private String tagOf(String name) {
        String simple = name.substring(name.lastIndexOf('/') + 1).replace('$', '_');
        List<String[]> alike = mixinNames.stream().filter(o -> !o.equals(name)
                && o.substring(o.lastIndexOf('/') + 1).replace('$', '_').equals(simple)).map(o -> o.split("/")).toList();
        if (alike.isEmpty()) {
            return simple;
        }
        String[] own = name.split("/");
        for (int depth = 1; depth < own.length; depth++) {
            int d = depth;
            String tail = String.join("_", java.util.Arrays.copyOfRange(own, own.length - 1 - d, own.length - 1));
            if (alike.stream().noneMatch(o -> o.length - 1 - d >= 0
                    && String.join("_", java.util.Arrays.copyOfRange(o, o.length - 1 - d, o.length - 1)).equals(tail))) {
                return tail + "_" + simple;
            }
        }
        return name.replace('/', '_').replace('$', '_');
    }
    private int targetCount;      // and how many targets it has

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

    static final String LEFT_ABSTRACT = "Lio/github/hronosin/miracle/rgct/LeftAbstract;";

    /**
     * The abstract methods of the interfaces an abstract mixin implements (however far up) that the
     * mixin never declares (since 1.44): its target gets the interfaces without them, as under Mixin,
     * which doesn't check (Iris's MixinBufferBuilder and three of BlockSensitiveBufferBuilder's). The
     * graft says so ({@code @LeftAbstract}), and RGCT doesn't warn about them.
     */
    private List<String> leftAbstract(ClassModel cm) {
        if (!cm.flags().has(AccessFlag.ABSTRACT) || cm.flags().has(AccessFlag.INTERFACE)) {
            return List.of();
        }
        Set<String> declared = new HashSet<>();
        cm.methods().forEach(mm -> declared.add(mm.methodName().stringValue() + mm.methodType().stringValue()));
        Set<String> out = new java.util.LinkedHashSet<>();
        java.util.ArrayDeque<String> todo = new java.util.ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        cm.interfaces().forEach(i -> todo.add(i.asInternalName()));
        while (!todo.isEmpty()) {
            String i = todo.poll();
            if (!seen.add(i)) {
                continue;
            }
            game.get(i).ifPresent(im -> {
                for (MethodModel mm : im.methods()) {
                    String sig = mm.methodName().stringValue() + mm.methodType().stringValue();
                    if (mm.flags().has(AccessFlag.ABSTRACT) && !declared.contains(sig)) {
                        out.add(sig);
                    }
                }
                im.interfaces().forEach(s -> todo.add(s.asInternalName()));
            });
        }
        return List.copyOf(out);
    }

    private byte[] graft(String m, ClassModel cm, Parts p, String t, String g, Map<String, String> renamed) {
        String view = t;
        openClass(t);
        // every interface the mixin implements, the game's too: the graft's defaults then override the
        // interfaces' own (a game interface's default the target inherits would conflict with an
        // unrelated graft's), and Iface.super.name() in them is the graft's own super call
        List<ClassDesc> ducks = cm.interfaces().stream().map(ClassEntry::asSymbol).toList();
        List<String> wrong = new ArrayList<>();
        Map<String, List<CodeElement>> eggs = eggs(m, p);
        p.superCalls.clear();                                              // this target's
        Set<String> own = owned(p, t, renamed);
        List<String> leftAbstract = leftAbstract(cm);
        byte[] out;
        try {
            out = cf.build(ClassDesc.ofInternalName(g), cb -> {
                cb.withVersion(Math.max(cm.majorVersion(), ClassFile.JAVA_17_VERSION), 0);
                cb.withFlags(AccessFlag.PUBLIC, AccessFlag.INTERFACE, AccessFlag.ABSTRACT);
                cb.withSuperclass(ConstantDescs.CD_Object);
                cb.withInterfaceSymbols(ducks);
                if (!leftAbstract.isEmpty()) {
                    cb.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(ClassDesc.ofDescriptor(LEFT_ABSTRACT),
                            AnnotationElement.of("value", AnnotationValue.ofArray(
                                    leftAbstract.stream().map(x -> (AnnotationValue) AnnotationValue.ofString(x)).toList())))));
                }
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
                    List<Annotation> limb = new ArrayList<>();
                    if (p.accessors.containsKey(key)) {
                        String field = p.accessors.get(key).isEmpty() ? accessorField(t, mname) : p.accessors.get(key);
                        if (field == null) {
                            wrong.add("@Accessor " + mname + ": no field of " + dots(t) + " by that name");
                            field = mname;
                        }
                        limb.add(Annotation.of(ClassDesc.ofDescriptor(LIMB), AnnotationElement.ofString("field", dots(t) + "#" + field)));
                        if (p.mutableAccessors.contains(key) && desc.endsWith(")V")) {
                            limb.add(Annotation.of(ClassDesc.ofDescriptor(HENSHIN)));
                        }
                    } else {
                        limb.add(Annotation.of(ClassDesc.ofDescriptor(LIMB), AnnotationElement.ofString("method", dots(t) + "#" + e.getValue())));
                    }
                    MethodTypeDesc lt = MethodTypeDesc.ofDescriptor(map(desc, m, g));
                    cb.withMethod(limbName(mname), lt, ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT,
                            mb -> mb.with(RuntimeVisibleAnnotationsAttribute.of(limb)));
                    if (p.ducks.contains(key) && !p.declared.contains(key)) {
                        // what an interface of the mixin's asks for, the target's by this limb (since 1.40): Mixin's
                        // abstract method is the target's own there, so the interface's method is answered by it
                        ClassDesc gd = ClassDesc.ofInternalName(g);
                        cb.withMethodBody(mname, MethodTypeDesc.ofDescriptor(desc), ClassFile.ACC_PUBLIC, code -> {
                            code.aload(0);
                            int slot = 1;
                            for (ClassDesc pt : lt.parameterList()) {
                                TypeKind k = TypeKind.from(pt);
                                code.loadLocal(k, slot);
                                slot += k.slotSize();
                            }
                            code.invokeinterface(gd, limbName(mname), lt);
                            code.return_(TypeKind.from(lt.returnType()));
                        });
                    }
                }
                // the mixin's own fields: the graft's, with their first values as eggs
                for (var e : p.ownFields.entrySet()) {
                    ClassDesc type = map(e.getValue().fieldTypeSymbol(), m, g);
                    String acc = accessorName(e.getKey());
                    // the field keeps the mixin's name in the class, as under Mixin: mods reach for it by reflection
                    Annotation nomen = Annotation.of(ClassDesc.ofDescriptor(NOMEN), AnnotationElement.ofString("value", e.getKey()));
                    cb.withMethod(acc, MethodTypeDesc.of(type), ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT,
                            mb -> mb.with(RuntimeVisibleAnnotationsAttribute.of(nomen)));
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
                    cb.withMethod(renamed.get(key), map(mm.methodTypeSymbol(), m, g), flags, mb -> {
                        if (own.contains(key)) {
                            // the class's own, as Mixin merges it (since 1.40)
                            mb.with(RuntimeVisibleAnnotationsAttribute.of(Annotation.of(ClassDesc.ofDescriptor(OWN))));
                        }
                        mb.transformCode(code, body(m, p, g, view, renamed, wrong, true));
                    });
                }
                // what the code calls of super: super limbs
                for (var e : p.superCalls.entrySet()) {
                    String key = e.getKey();
                    Annotation limb = Annotation.of(ClassDesc.ofDescriptor(LIMB), AnnotationElement.ofString("superMethod",
                            dots(t) + "#" + e.getValue()));
                    cb.withMethod(key.substring(0, key.indexOf('(')), MethodTypeDesc.ofDescriptor(key.substring(key.indexOf('('))),
                            ClassFile.ACC_PUBLIC | ClassFile.ACC_ABSTRACT, mb -> mb.with(RuntimeVisibleAnnotationsAttribute.of(limb)));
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
                case FieldInstruction fi when (fi.opcode() == Opcode.GETFIELD || fi.opcode() == Opcode.PUTFIELD) && extended(p, fi.owner().asInternalName())
                        && aboveField(b, fi, p, map(fi.typeSymbol(), m, g), wrong) -> { }
                case InvokeInstruction ii when (ii.opcode() == Opcode.INVOKEVIRTUAL) && extended(p, ii.owner().asInternalName())
                        && aboveCall(b, ii, p, map(ii.typeSymbol(), m, g), wrong) -> { }
                case InvokeInstruction ii when instance && ii.opcode() == Opcode.INVOKESPECIAL && !ii.name().equalsString("<init>") -> {
                    // super.name(...): a super limb, which the class makes, past its own override
                    String name = ii.name().stringValue();
                    MethodTypeDesc t = map(ii.typeSymbol(), m, g);
                    if (ii.isInterface()) {
                        // Iface.super.name(): the graft extends every interface the mixin implements, so
                        // that default is the graft's own super, called as is
                        b.with(ii);
                    } else {
                        String limb = prefix + "super$" + tag + "$" + name;
                        p.superCalls.put(limb + t.descriptorString(), superName(p, name, ii.type().stringValue()));
                        b.invokeinterface(gd, limb, t);
                    }
                }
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
                    // the target's own class where it's known: what it inherits is reached on that
                    // (an interface won't do for invokevirtual); the graft's methods take it as well
                    ClassDesc to = view.equals("java/lang/Object") ? gd : viewDesc;
                    if (tc.opcode() == Opcode.CHECKCAST) {
                        b.checkcast(to);
                    } else {
                        b.instanceOf(to);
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
        } else if (!staticShadowField(b, fi, p, type, wrong) && !p.staticFields.contains(f)) {
            inheritedField(b, fi, m, p, type, wrong);
        } else if (p.staticFields.contains(f) && !p.shadowFieldTarget.containsKey(f)) {
            b.with(fi);                                       // the mixin's own static field: it stays in the mixin class
        }
    }

    /** A static {@code @Shadow} field: the target's own, opened if need be. False if {@code fi} isn't one. */
    private boolean staticShadowField(CodeBuilder b, FieldInstruction fi, Parts p, ClassDesc type, List<String> wrong) {
        String f = fi.name().stringValue();
        if (p.shadowFields.containsKey(f) || !p.shadowFieldTarget.containsKey(f)) {
            return false;
        }
        String real = p.shadowFieldTarget.get(f);
        Optional<Game.Found> d = game.known() ? game.declaringField(target, real) : Optional.of(new Game.Found(target, false, 1));
        if (d.isEmpty()) {
            wrong.add("reaches the target's static field " + real + ", which the game's " + dots(target) + " hasn't got");
            b.with(fi);
            return true;
        }
        open(d.get(), real, null);
        boolean put = fi.opcode() == Opcode.PUTSTATIC || fi.opcode() == Opcode.PUTFIELD;
        if (put && (d.get().flags() & ClassFile.ACC_FINAL) != 0) {
            if (!p.mutable.contains(f)) {
                wrong.add("sets the target's final static field " + real + " without @Mutable");
            }
            mutable(d.get().owner(), real);
        }
        b.fieldAccess(fi.opcode(), ClassDesc.ofInternalName(d.get().owner()), real, type);
        return true;
    }

    /** Whether {@code cls} is a mixin that {@code p}'s extends. */
    private boolean extended(Parts p, String cls) {
        return classMixins.containsKey(cls) && target != null && above(p, target).stream().anyMatch(a -> a.mixin().equals(cls));
    }

    /** A field the mixin doesn't declare: its superclass's (which the target inherits), opened if need be. */
    private void inheritedField(CodeBuilder b, FieldInstruction fi, String m, Parts p, ClassDesc type, List<String> wrong) {
        String f = fi.name().stringValue();
        if (aboveField(b, fi, p, type, wrong)) {
            return;
        }
        String sup = superPast(p, target);
        if (game.inJar(sup)) {
            wrong.add("reaches " + f + " of the mixin's superclass " + dots(sup) + ", another of the mod's classes: not yet");
            b.with(fi);
            return;
        }
        Optional<Game.Found> d = game.declaringField(sup, f);
        if (d.isEmpty()) {
            wrong.add("reaches a field " + f + " that neither the mixin nor what it extends declares");
            b.with(fi);
            return;
        }
        open(d.get(), f, null);
        b.fieldAccess(fi.opcode(), ClassDesc.ofInternalName(d.get().owner()), f, type);
    }

    private String target;   // the target of the graft being built, for static shadows

    private void invoke(CodeBuilder b, InvokeInstruction ii, String m, Parts p, String g, ClassDesc gd,
                        Map<String, String> renamed, List<String> wrong) {
        String name = ii.name().stringValue();
        String key = name + ii.type().stringValue();
        MethodTypeDesc type = map(ii.typeSymbol(), m, g);
        if (ii.opcode() == Opcode.INVOKESTATIC) {
            if (!staticShadowCall(b, ii, p, type, wrong)) {
                if (p.staticKeys.contains(key)) {
                    b.invokestatic(ii.owner().asSymbol(), name, type, ii.isInterface());
                } else {
                    inheritedCall(b, ii, p, type, wrong);
                }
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
            inheritedCall(b, ii, p, type, wrong);
        }
    }

    /** A call of a static {@code @Shadow} method: the target's own, opened if need be. False if it isn't one. */
    private boolean staticShadowCall(CodeBuilder b, InvokeInstruction ii, Parts p, MethodTypeDesc type, List<String> wrong) {
        String key = ii.name().stringValue() + ii.type().stringValue();
        if (!p.staticShadowMethods.contains(key)) {
            return false;
        }
        String real = p.shadowMethods.get(key);
        String desc = ii.type().stringValue();
        Optional<Game.Found> d = game.known() ? game.declaring(target, real, desc) : Optional.of(new Game.Found(target, false, 1));
        if (d.isEmpty()) {
            wrong.add("calls the target's static method " + real + desc + ", which the game's " + dots(target) + " hasn't got");
            b.with(ii);
            return true;
        }
        open(d.get(), real, desc);
        b.invokestatic(ClassDesc.ofInternalName(d.get().owner()), real, type, d.get().isInterface());
        return true;
    }

    /**
     * A method the mixin calls on itself but doesn't declare: an interface's it implements (a
     * duck's), else its superclass's (which the target inherits), opened if need be.
     */
    private void inheritedCall(CodeBuilder b, InvokeInstruction ii, Parts p, MethodTypeDesc type, List<String> wrong) {
        String name = ii.name().stringValue();
        String desc = ii.type().stringValue();
        boolean isStatic = ii.opcode() == Opcode.INVOKESTATIC;
        if (!isStatic && p.ducks.contains(name + desc)) {
            Optional<Game.Found> d = game.declaring(ownInterfaceOwner(p, name, desc), name, desc);
            if (d.isPresent()) {
                b.invokeinterface(ClassDesc.ofInternalName(d.get().owner()), name, type);
                return;
            }
        }
        if (aboveCall(b, ii, p, type, wrong)) {
            return;
        }
        String sup = superPast(p, target);
        if (game.inJar(sup)) {
            wrong.add("calls " + name + " of the mixin's superclass " + dots(sup) + ", another of the mod's classes: not yet");
            b.with(ii);
            return;
        }
        Optional<Game.Found> d = game.declaring(sup, name, desc);
        if (d.isEmpty()) {
            wrong.add("calls " + name + desc + ", which neither the mixin nor what it extends declares");
            b.with(ii);
            return;
        }
        direct(b, d.get(), isStatic, name, desc, type);
    }

    /** The first of the mixin's interfaces (searched as the class would) that has the method, for a duck call. */
    private String ownInterfaceOwner(Parts p, String name, String desc) {
        for (String i : p.interfaces) {
            if (game.declaring(i, name, desc).isPresent()) {
                return i;
            }
        }
        return p.interfaces.isEmpty() ? "java/lang/Object" : p.interfaces.getFirst();
    }

    private void indy(CodeBuilder b, InvokeDynamicInstruction indy, String m, Parts p, String g, Map<String, String> renamed,
                      List<String> wrong) {
        List<ConstantDesc> args = new ArrayList<>();
        for (ConstantDesc a : indy.bootstrapArgs()) {
            if (a instanceof DirectMethodHandleDesc h && h.owner().descriptorString().equals("L" + m + ";")) {
                String key = h.methodName() + h.lookupDescriptor();
                switch (h.kind()) {
                    case STATIC, INTERFACE_STATIC -> {
                        if (p.staticKeys.contains(key)) {
                            args.add(MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.STATIC,
                                    ClassDesc.ofInternalName(m), h.methodName(), map(h.invocationType(), m, g)));
                        } else {
                            String real = p.staticShadowMethods.contains(key) ? p.shadowMethods.get(key) : h.methodName();
                            Optional<Game.Found> d = game.declaring(p.staticShadowMethods.contains(key) ? target : p.superName,
                                    real, h.lookupDescriptor());
                            if (d.isEmpty()) {
                                wrong.add("a method reference to " + h.methodName() + ", which nothing declares");
                                args.add(a);
                            } else {
                                open(d.get(), real, h.lookupDescriptor());
                                args.add(MethodHandleDesc.ofMethod(d.get().isInterface() ? DirectMethodHandleDesc.Kind.INTERFACE_STATIC
                                        : DirectMethodHandleDesc.Kind.STATIC, ClassDesc.ofInternalName(d.get().owner()), real,
                                        MethodTypeDesc.ofDescriptor(h.lookupDescriptor())));
                            }
                        }
                    }
                    case VIRTUAL, SPECIAL, INTERFACE_VIRTUAL, INTERFACE_SPECIAL -> {
                        String to = p.shadowMethods.containsKey(key) ? limbName(h.methodName()) : renamed.get(key);
                        String in = g;                      // the graft it's in: this one's, or a mixin's it extends
                        for (Above up : to != null ? List.<Above>of() : above(p, target)) {
                            to = up.p().shadowMethods.containsKey(key) ? nameIn(up, () -> limbName(h.methodName())) : up.renamed().get(key);
                            if (to != null) {
                                in = up.g();
                                break;
                            }
                        }
                        String sup = superPast(p, target);
                        Optional<Game.Found> d = to != null || game.inJar(sup) ? Optional.empty()
                                : game.declaring(sup, h.methodName(), h.lookupDescriptor());
                        if (to == null && d.isPresent()) {
                            open(d.get(), h.methodName(), h.lookupDescriptor());
                            args.add(MethodHandleDesc.ofMethod(d.get().isInterface() ? DirectMethodHandleDesc.Kind.INTERFACE_VIRTUAL
                                    : DirectMethodHandleDesc.Kind.VIRTUAL, ClassDesc.ofInternalName(d.get().owner()), h.methodName(),
                                    MethodTypeDesc.ofDescriptor(h.lookupDescriptor())));
                        } else if (to == null) {
                            wrong.add("a method reference to " + h.methodName() + ", which the mixin inherits from another of the mod's classes: not yet");
                            args.add(a);
                        } else {
                            args.add(MethodHandleDesc.ofMethod(DirectMethodHandleDesc.Kind.INTERFACE_VIRTUAL,
                                    ClassDesc.ofInternalName(in), to, MethodTypeDesc.ofDescriptor(map(h.lookupDescriptor(), m, g))));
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
        // the constructor Mixin takes them from (MixinTargetContext.getConstructor, since 1.46): the first with line
        // numbers, the others left (Mixin warns of them); none with line numbers (a jar stripped of them): no initializers
        MethodModel ctor = p.ctors.stream().filter(c -> c.code().isPresent()
                && c.code().get().elementStream().anyMatch(e -> e instanceof LineNumber)).findFirst().orElse(null);
        if (ctor == null) {
            return out;
        }
        // a constructor that never returns (super(...), then a throw: one only javac needs, as Architectury's
        // MixinLightningBolt) has no initializers: Mixin's getConstructorRange finds no end, and takes none
        if (ctor.code().get().elementStream().noneMatch(e -> e instanceof ReturnInstruction)) {
            return out;
        }
        boolean pastSuper = false;
        List<CodeElement> pending = null;
        for (CodeElement e : ctor.code().get()) {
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
            // the object itself (an inner class made with it, say) is the egg's own: it hatches on the object
            boolean self = e instanceof LoadInstruction li && li.slot() == 0 && li.typeKind() == TypeKind.REFERENCE;
            if (!self && (e instanceof LoadInstruction || e instanceof StoreInstruction || e instanceof BranchInstruction
                    || e instanceof ReturnInstruction || e instanceof ThrowInstruction)) {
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

    /**
     * The mixin class as it stays: its statics only. Static code that reaches an instance's
     * members (a mixin's {@code ((HopperMixin) hopper).cooldown}) goes through the graft, if
     * there's one graft ({@code sole}) for it to mean.
     */
    private byte[] husk(String m, ClassModel cm, Parts p, String sole, String soleTarget, Map<String, String> renamed) {
        List<String> wrong = new ArrayList<>();
        Set<String> instanceReaching = new HashSet<>();
        for (MethodModel s : p.statics) {
            String key = s.methodName().stringValue() + s.methodType().stringValue();
            s.code().ifPresent(code -> {
                for (CodeElement e : code) {
                    String what = null;
                    if (e instanceof FieldInstruction fi && fi.owner().asInternalName().equals(m)
                            && (p.ownFields.containsKey(fi.name().stringValue()) || p.shadowFields.containsKey(fi.name().stringValue()))) {
                        what = "static " + s.methodName() + " reaches the instance's field or a @Shadow " + fi.name();
                    } else if (e instanceof InvokeInstruction ii && ii.owner().asInternalName().equals(m)
                            && ii.opcode() != Opcode.INVOKESTATIC
                            && (p.declared.contains(ii.name().stringValue() + ii.type().stringValue())
                                || p.shadowMethods.containsKey(ii.name().stringValue() + ii.type().stringValue())
                                || p.ducks.contains(ii.name().stringValue() + ii.type().stringValue()))) {
                        what = "static " + s.methodName() + " calls the instance's " + ii.name();
                    }
                    if (what != null) {
                        instanceReaching.add(key);
                        if (sole == null) {
                            wrong.add(what + ": the mixin has more than one target, so which one's?");
                        }
                    }
                }
            });
        }
        if (!wrong.isEmpty()) {
            wrong.forEach(w -> problem(m, w));
            return null;
        }
        // with one graft, the mixin's type wherever static code names it is the graft's
        String g = sole == null ? m : sole;
        Set<String> statics = new HashSet<>();
        p.statics.forEach(s -> statics.add(s.methodName().stringValue() + s.methodType().stringValue()));
        byte[] out = cf.transformClass(cm, (cb, e) -> {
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
                    String key = mm.methodName().stringValue() + mm.methodType().stringValue();
                    if (statics.contains(key)) {
                        boolean reaches = mm.code().map(c -> reachesOut(c, m, p)).orElse(false);
                        boolean throughGraft = sole != null && (instanceReaching.contains(key) || mm.methodType().stringValue().contains("L" + m + ";")
                                || mm.code().map(c -> namesMixin(c, m)).orElse(false));
                        cb.withMethod(mm.methodName().stringValue(), map(mm.methodTypeSymbol(), m, g), mm.methodName().equalsString("<clinit>")
                                ? mm.flags().flagsMask() : publicize(mm.flags().flagsMask()), mb -> mm.forEach(me -> {
                            if (me instanceof CodeModel code && throughGraft) {
                                mb.transformCode(code, body(m, p, g, soleTarget, renamed, wrong, false));
                            } else if (me instanceof CodeModel code && reaches) {
                                mb.transformCode(code, (b, ce) -> {
                                    switch (ce) {
                                        case FieldInstruction fi when fi.owner().asInternalName().equals(m) -> {
                                            if (!staticShadowField(b, fi, p, fi.typeSymbol(), wrong)) {
                                                if (p.staticFields.contains(fi.name().stringValue())) {
                                                    b.with(fi);
                                                } else {
                                                    inheritedField(b, fi, m, p, fi.typeSymbol(), wrong);
                                                }
                                            }
                                        }
                                        case InvokeInstruction ii when ii.owner().asInternalName().equals(m)
                                                && ii.opcode() == Opcode.INVOKESTATIC -> {
                                            if (!staticShadowCall(b, ii, p, ii.typeSymbol(), wrong)) {
                                                if (p.staticKeys.contains(ii.name().stringValue() + ii.type().stringValue())) {
                                                    b.with(ii);
                                                } else {
                                                    inheritedCall(b, ii, p, ii.typeSymbol(), wrong);
                                                }
                                            }
                                        }
                                        default -> b.with(ce);
                                    }
                                });
                            } else if (!(me instanceof AccessFlags)) {
                                mb.with(me);
                            }
                        }));
                    }
                }
                default -> cb.with(e);
            }
        });
        if (!wrong.isEmpty()) {
            wrong.forEach(w -> problem(m, w));
            return null;
        }
        return out;
    }

    /** Whether code names the mixin's type itself: a cast to it, an instanceof, a call with it in the descriptor. */
    private static boolean namesMixin(CodeModel code, String m) {
        String l = "L" + m + ";";
        for (CodeElement e : code) {
            if (e instanceof TypeCheckInstruction tc && tc.type().asInternalName().equals(m)
                    || e instanceof InvokeInstruction ii && ii.type().stringValue().contains(l)
                    || e instanceof FieldInstruction fi && fi.type().stringValue().contains(l)
                    || e instanceof InvokeDynamicInstruction indy && indy.type().stringValue().contains(l)
                    || e instanceof NewReferenceArrayInstruction na && na.componentType().asInternalName().equals(m)) {
                return true;
            }
        }
        return false;
    }

    /** Whether static code of the mixin names what isn't the mixin's own: static @Shadows, what it inherits. */
    private static boolean reachesOut(CodeModel code, String m, Parts p) {
        for (CodeElement e : code) {
            if (e instanceof FieldInstruction fi && fi.owner().asInternalName().equals(m)
                    && (p.shadowFieldTarget.containsKey(fi.name().stringValue()) || !p.staticFields.contains(fi.name().stringValue()))) {
                return true;
            }
            if (e instanceof InvokeInstruction ii && ii.owner().asInternalName().equals(m) && ii.opcode() == Opcode.INVOKESTATIC
                    && !p.staticKeys.contains(ii.name().stringValue() + ii.type().stringValue())) {
                return true;
            }
        }
        return false;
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

    /** Whether a handler could be for this overload: static where it is, and taking all its arguments or none. */
    private boolean fits(String t, Sel s, boolean instance, MethodTypeDesc h, int params) {
        MethodModel tm = game.method(t, s.name(), s.desc()).orElse(null);
        if (tm == null || instance && tm.flags().has(AccessFlag.STATIC)) {
            return false;
        }
        MethodTypeDesc tt = tm.methodTypeSymbol();
        int k = 0;
        while (k < Math.min(tt.parameterCount(), params) && h.parameterType(k).equals(tt.parameterType(k))) {
            k++;
        }
        return k == 0 || k == tt.parameterCount();
    }

    /** A target method as an injection names it, as the game has it: each overload, or the name alone without the game. */
    private List<Sel> select(String t, String selector) {
        if (Dig.pattern(selector)) {
            List<Sel> out = new ArrayList<>();
            game.get(t).ifPresent(c -> c.methods().forEach(mm -> {
                String n = mm.methodName().stringValue();
                String d = mm.methodType().stringValue();
                if (mm.code().isPresent() && Dig.picks(selector, t, n, d)) {
                    out.add(new Sel(n, d));
                }
            }));
            return out;
        }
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
        if (name.isEmpty()) {
            // "*": every method with code, constructors and the static initializer included, as Mixin's
            // TargetSelectors takes them (since 1.43; before, they were left out); the injection drops
            // the static ones for a handler that isn't
            game.get(t).ifPresent(c -> c.methods().forEach(mm -> {
                if (mm.code().isPresent()) {
                    out.add(new Sel(mm.methodName().stringValue(), mm.methodType().stringValue()));
                }
            }));
            return out;
        }
        game.get(t).ifPresent(c -> c.methods().forEach(mm -> {
            if (mm.methodName().equalsString(name) && (desc == null || mm.methodType().equalsString(desc))) {
                out.add(new Sel(name, mm.methodType().stringValue()));
            }
        }));
        return out;
    }

    /** The injection's {@code @Slice}: the one its {@code @At} names by id (none: the one without), else null. */
    private static Annotation slice(Annotation a, Annotation at) {
        String id = at == null ? "" : Dig.strings(Dig.element(at, "slice")).stream().findFirst().orElse("");
        for (AnnotationValue v : Dig.values(Dig.element(a, "slice"))) {
            if (v instanceof AnnotationValue.OfAnnotation an
                    && Dig.strings(Dig.element(an.annotation(), "id")).stream().findFirst().orElse("").equals(id)) {
                return an.annotation();
            }
        }
        return null;
    }

    /**
     * A slice as RGCT says it: the injection's points in the slice (from its {@code from} to its
     * {@code to}, both included: the first match of one, the last of the other, as Mixin takes
     * them), each by its place among all of the method's ({@code encore}). Empty, said, when none.
     */
    private List<Integer> sliced(String m, String what, String t, Sel s, Annotation slice, String atValue, String atTarget,
                                 int opcode, List<String> args, int asked, int require, String kind, Annotation a) {
        MethodModel tm = game.known() ? game.method(t, s.name(), s.desc()).orElse(null) : null;
        if (tm == null) {
            problem(m, what + ": a slice needs the game's method, to find where it starts and ends");
            return List.of();
        }
        Call point = kind.equals("ModifyConstant") ? null : call(atValue, atTarget, opcode, args);
        if (point == null || point.kind().equals("element") || point.desc().equals("?")
                || !List.of("call", "harvest", "sow", "new", "constant").contains(point.kind())) {
            problem(m, what + ": a slice of @At(\"" + atValue + "\"): not yet");
            return List.of();
        }
        int from = bound(tm, Dig.element(slice, "from"), true);
        int to = bound(tm, Dig.element(slice, "to"), false);
        if (from == Integer.MIN_VALUE || to == Integer.MIN_VALUE) {
            problem(m, what + ": a slice whose start or end it can't find in the game's " + s.name());
            return List.of();
        }
        List<Integer> all = Frames.calls(tm, point.kind(), point.owner(), point.name(), point.desc(), -1);
        List<Integer> in = new ArrayList<>();
        for (int k = 0; k < all.size(); k++) {
            if (all.get(k) >= from && all.get(k) <= to) {
                in.add(k);
            }
        }
        if (asked >= 0) {
            in = asked < in.size() ? List.of(in.get(asked)) : List.of();
        }
        if (in.isEmpty() && require > 0) {
            problem(m, what + ": the game's " + s.name() + " has no " + point.name() + " in the slice");
        }
        return in;
    }

    /** Where a slice's {@code from} (the first match) or {@code to} (the last) is; none: the method's start or end. */
    private int bound(MethodModel tm, AnnotationValue v, boolean first) {
        int size = tm.code().orElseThrow().elementList().size();
        if (!(v instanceof AnnotationValue.OfAnnotation an)) {
            return first ? 0 : size;
        }
        Annotation at = an.annotation();
        String value = Dig.strings(Dig.element(at, "value")).stream().findFirst().orElse("");
        int nth = Dig.intValue(Dig.element(at, "ordinal"), -1);
        List<Integer> found = switch (value) {
            case "HEAD" -> List.of(0);
            case "TAIL", "RETURN" -> Frames.returns(tm);
            default -> {
                Call c = call(value, Dig.atTarget(at),
                        Dig.intValue(Dig.element(at, "opcode"), -1), Dig.strings(Dig.element(at, "args")));
                yield c == null || c.kind().equals("element") ? null
                        : Frames.calls(tm, c.kind(), c.owner(), c.name(), c.desc(), nth);
            }
        };
        if (found == null || found.isEmpty()) {
            return Integer.MIN_VALUE;
        }
        return first ? found.getFirst() : found.getLast();
    }

    /** Whether a selector is a plain wildcard, {@code "*"}, every method, not {@code name*} (every overload of one); or patterns. */
    static boolean wildcard(String selector) {
        if (Dig.pattern(selector)) {
            return true;
        }
        String s = selector.startsWith("L") && selector.contains(";") ? selector.substring(selector.indexOf(';') + 1) : selector;
        return s.equals("*");
    }

    /**
     * Whether a method a wildcard picked has what the injection is at: the call or field for
     * {@code INVOKE} and {@code FIELD}, the constant for {@code @ModifyConstant}; any method for the rest.
     */
    private boolean holds(String t, Sel s, String kind, String atValue, String atTarget, int opcode, List<String> args, Annotation a) {
        MethodModel tm = game.method(t, s.name(), s.desc()).orElse(null);
        if (tm == null || tm.code().isEmpty()) {
            return false;
        }
        if (kind.equals("ModifyConstant")) {
            for (AnnotationValue v : Dig.values(Dig.element(a, "constant"))) {
                String[] k = v instanceof AnnotationValue.OfAnnotation an ? Dig.constant(an.annotation()) : null;
                String cls = v instanceof AnnotationValue.OfAnnotation an ? Dig.classValue(an.annotation()) : null;
                if (k != null && hasConstant(tm, k[0], k[1]) || cls != null && !Dig.classSites(tm, cls).isEmpty()) {
                    return true;
                }
            }
            return false;
        }
        if (atValue.equals("INVOKE") || atValue.equals("FIELD")) {
            Call c = call(atValue, atTarget, opcode, args);
            return c != null && !c.kind().equals("element")
                    && !Frames.calls(tm, c.kind(), c.owner(), c.name(), c.desc(), -1).isEmpty();
        }
        return true;
    }

    /** Whether a method's code has a constant of this type ({@code I}, {@code J}, {@code F}, {@code D}, a String) and value. */
    private static boolean hasConstant(MethodModel tm, String type, String value) {
        return tm.code().orElseThrow().elementList().stream()
                .anyMatch(e -> e instanceof ConstantInstruction ci && Frames.constant(ci, type, value));
    }

    private void injection(String m, MethodModel mm, Annotation a, String t, String owner, String hname, String hdesc,
                           String self, int defaultRequire, List<String> lines) {
        String c = a.className().stringValue();
        String kind = c.substring(c.lastIndexOf('/') + 1, c.length() - 1);
        String what = "@" + kind + " " + mm.methodName();
        Annotation at = null;
        for (AnnotationValue v : Dig.values(Dig.element(a, "at"))) {
            if (v instanceof AnnotationValue.OfAnnotation an) {
                at = an.annotation();
                break;
            }
        }
        String atValue = at == null ? "" : Dig.strings(Dig.element(at, "value")).stream().findFirst().orElse("");
        String atTarget = at == null ? "" : Dig.atTarget(at);
        String shift = at == null ? "" : Dig.enumValue(Dig.element(at, "shift"));
        int asked = at == null ? -1 : Dig.intValue(Dig.element(at, "ordinal"), -1);
        int opcode = at == null ? -1 : Dig.intValue(Dig.element(at, "opcode"), -1);
        boolean beforeStore = shift.equals("BEFORE") && kind.equals("ModifyExpressionValue") && atValue.equals("FIELD")
                && (opcode == 179 || opcode == 181);        // PUTSTATIC, PUTFIELD
        Annotation slice = slice(a, at);
        List<String> args = at == null ? List.of() : Dig.strings(Dig.element(at, "args"));
        int require = Dig.intValue(Dig.element(a, "require"), -1);
        if (require < 0) {
            require = defaultRequire;
        }
        boolean cancellable = Dig.boolValue(Dig.element(a, "cancellable"));
        boolean capture = !Dig.enumValue(Dig.element(a, "locals")).isEmpty() && !Dig.enumValue(Dig.element(a, "locals")).equals("NO_CAPTURE");
        MethodTypeDesc h = MethodTypeDesc.ofDescriptor(hdesc);
        List<Sugar> sugar = sugar(m, what, mm);
        if (sugar == null) {
            return;
        }
        if (sugar.stream().anyMatch(x -> x.share() == null) && !game.known()) {
            problem(m, what + ": @Local needs the game's classes, to see its locals");
            return;
        }
        int params = h.parameterCount() - sugar.size();    // the handler's own, @Locals aside
        List<Sel> sels = new ArrayList<>();
        List<String> selectors = Dig.strings(Dig.element(a, "method"));
        List<String> none = new ArrayList<>();
        for (String sel : selectors) {
            boolean every = wildcard(sel);
            if (every && !game.known()) {
                problem(m, what + ": a wildcard target (" + sel + ") needs the game's classes, to see its methods");
                continue;
            }
            List<Sel> found = select(t, sel);
            if (every && self.equals("1")) {
                // Mixin's TargetSelectors: a handler that isn't static takes none of the static methods "*" matches
                found = found.stream().filter(x -> game.method(t, x.name(), x.desc())
                        .map(gm -> !gm.flags().has(AccessFlag.STATIC)).orElse(true)).toList();
            }
            if (every) {
                // every method that has what the injection is at: Mixin's require counts them all
                String av = atValue;
                String atg = atTarget;
                found = found.stream().filter(x -> holds(t, x, kind, av, atg, opcode, args, a)).toList();
            }
            if (found.isEmpty() && !every && !addedFor(t, sel).isEmpty()) {
                // a method a mixin adds: the hook goes on its graft, where the method is
                intoAdded(m, what, kind, atValue, addedFor(t, sel), h, params, sugar, capture, cancellable, require, owner, hname, hdesc,
                        self, lines);
                continue;
            }
            if (found.isEmpty()) {
                none.add(sel);
                continue;
            }
            if (found.size() > 1 && !every && !sel.contains("(") && !sel.endsWith("*")) {
                // a bare name means one method, as Mixin takes it: the overload the handler fits, else the first
                List<Sel> fit = found.stream().filter(x -> fits(t, x, self.equals("1"), h, params)).toList();
                found = List.of(fit.size() == 1 ? fit.getFirst() : found.getFirst());
            }
            sels.addAll(found);
        }
        if (sels.size() > 1 && game.known()) {
            // several methods (name*, or several selectors): Mixin's require counts what's injected in all of them,
            // so one without the call is passed over in silence (InjectionInfo.postInject, since 1.44: Iris's
            // submitCube*, one of whose two overloads makes the call); none with it stays RGCT's to say
            String av = atValue;
            String atg = atTarget;
            List<Sel> holding = sels.stream().filter(x -> holds(t, x, kind, av, atg, opcode, args, a)).toList();
            if (!holding.isEmpty()) {
                sels = new ArrayList<>(holding);
            }
        }
        if (sels.isEmpty() && require > 0 && !none.isEmpty() && targetCount > 1) {      // of one target, the reader said it
            // Mixin's require counts what's injected in all the methods named: none there is a problem, some is fine
            problem(m, what + ": the game's " + dots(t) + " has no " + String.join(", ", none));
        }
        for (Sel s : sels) {
            List<Integer> nths = List.of(asked);
            if (slice != null) {
                nths = sliced(m, what, t, s, slice, atValue, atTarget, opcode, args, asked, require, kind, a);
            }
            for (int ordinal : nths) {

                int targetParams = s.desc().equals("*") ? Integer.MAX_VALUE : MethodTypeDesc.ofDescriptor(s.desc()).parameterCount();
                MethodModel tm = game.known() ? game.method(t, s.name(), s.desc()).orElse(null) : null;
                if (tm != null && self.equals("1") && tm.flags().has(AccessFlag.STATIC)) {
                    problem(m, what + ": a non-static handler for the static " + s.name());
                    continue;
                }
                List<Expressions.Point> points = Collections.singletonList(null);
                if (atValue.equals("MIXINEXTRAS:EXPRESSION")) {
                    if (tm == null) {
                        problem(m, what + ": an expression needs the game's method, to read it");
                        continue;
                    }
                    Expressions.Found found = Expressions.find(mm, at, tm, kind.equals("Inject") || kind.equals("ModifyVariable"));
                    if (found.why() != null) {
                        if (require > 0) {
                            problem(m, what + ": " + found.why());
                        }
                        continue;
                    }
                    points = found.points();
                } else if (atValue.equals("FIELD") && opcode < 0 && slice == null && (kind.equals("Inject") || kind.equals("ModifyVariable"))
                        && !shift.equals("BY") && tm != null && !accesses(tm, atTarget, args).isEmpty()) {
                    // no opcode: any access, reads and writes counted together (Mixin's BeforeFieldAccess; since 1.48)
                    List<Integer> all = accesses(tm, atTarget, args);
                    points = new ArrayList<>();
                    for (int k = 0; k < all.size(); k++) {
                        if (ordinal < 0 || k == ordinal) {
                            Expressions.Point p = Expressions.at(tm, all.get(k));
                            points.add(shift.equals("AFTER") ? new Expressions.Point(p.kind(), p.owner(), p.name(), p.desc(), p.values(),
                                    p.isVoid(), p.nth(), true, p.index()) : p);
                        }
                    }
                    if (points.isEmpty()) {
                        if (require > 0) {
                            problem(m, what + ": the game's " + dots(t) + "." + s.name() + " has " + all.size() + " accesses of "
                                    + atTarget + ", no #" + ordinal);
                        }
                        continue;
                    }
                } else if (atValue.equals("CTOR_HEAD") && kind.equals("Inject") && s.name().equals("<init>")
                        && enforce(args).equals("PRE_BODY")) {
                    // Mixin's ConstructorHead with enforce=PRE_BODY: before the body, past the field initialisers
                    if (tm == null || tm.code().isEmpty()) {
                        problem(m, what + ": CTOR_HEAD needs the game's constructor, to find where its body starts");
                        continue;
                    }
                    Expressions.Point body = preBody(m, what, tm);
                    if (body == null) {
                        continue;
                    }
                    points = List.of(body);
                } else if (atValue.equals("STORE") && kind.equals("ModifyVariable")) {
                    // after each store to the local the handler changes
                    if (tm == null || params < 1) {
                        if (tm == null) {
                            problem(m, what + ": STORE needs the game's method, to find the stores");
                        }
                        continue;
                    }
                    Frames.Ask ask = new Frames.Ask(h.parameterType(0).descriptorString(), Dig.intValue(Dig.element(a, "ordinal"), -1),
                            Dig.intValue(Dig.element(a, "index"), -1), Dig.strings(Dig.element(a, "name")),
                            Dig.boolValue(Dig.element(a, "argsOnly")));
                    List<CodeElement> code = tm.code().orElseThrow().elementList();
                    points = new ArrayList<>();
                    int seen = 0;
                    for (int i = 0; i < code.size(); i++) {
                        if (!(code.get(i) instanceof StoreInstruction st)) {
                            continue;
                        }
                        List<Frames.Var> frame = Frames.at(tm, i + 1);
                        Frames.Var v = frame == null ? null : Frames.pick(frame, ask);
                        if (v == null || v.slot() != st.slot() || ordinal >= 0 && seen++ != ordinal) {
                            continue;
                        }
                        Expressions.Point p = Expressions.afterStore(tm, i);
                        if (p != null) {
                            points.add(p);
                        }
                    }
                    if (points.isEmpty()) {
                        if (require > 0) {
                            problem(m, what + ": the game's " + dots(t) + "." + s.name() + " stores no " + ask.label()
                                    + (ordinal >= 0 ? " #" + ordinal : ""));
                        }
                        continue;
                    }
                } else if (atValue.equals("LOAD") && kind.equals("ModifyVariable")) {
                    // before each load of the local the handler changes
                    if (tm == null || params < 1) {
                        if (tm == null) {
                            problem(m, what + ": LOAD needs the game's method, to find the loads");
                        }
                        continue;
                    }
                    Frames.Ask ask = new Frames.Ask(h.parameterType(0).descriptorString(), Dig.intValue(Dig.element(a, "ordinal"), -1),
                            Dig.intValue(Dig.element(a, "index"), -1), Dig.strings(Dig.element(a, "name")),
                            Dig.boolValue(Dig.element(a, "argsOnly")));
                    List<CodeElement> code = tm.code().orElseThrow().elementList();
                    points = new ArrayList<>();
                    int seen = 0;
                    for (int i = 0; i < code.size(); i++) {
                        if (!(code.get(i) instanceof LoadInstruction ld)) {
                            continue;
                        }
                        List<Frames.Var> frame = Frames.at(tm, i);
                        Frames.Var v = frame == null ? null : Frames.pick(frame, ask);
                        if (v == null || v.slot() != ld.slot() || ordinal >= 0 && seen++ != ordinal) {
                            continue;
                        }
                        Expressions.Point p = Expressions.beforeLoad(tm, i);
                        if (p != null) {
                            points.add(p);
                        }
                    }
                    if (points.isEmpty()) {
                        if (require > 0) {
                            problem(m, what + ": the game's " + dots(t) + "." + s.name() + " loads no " + ask.label()
                                    + (ordinal >= 0 ? " #" + ordinal : ""));
                        }
                        continue;
                    }
                } else if (shift.equals("BY") && (atValue.equals("INVOKE") || atValue.equals("FIELD"))
                        && (kind.equals("Inject") || kind.equals("ModifyVariable"))   // a local set there (since 1.46)
                        // a field's store, shift = BEFORE (since 1.42): the value stored, the instruction before it (Sodium's VertexSortingMixin)
                        || beforeStore) {
                    // some instructions off the call: the point RGCT names there
                    Call shifted = call(atValue, atTarget, opcode, args);
                    if (shifted == null || shifted.kind().equals("element")) {
                        continue;                           // the reader said why
                    }
                    if (tm == null) {
                        problem(m, what + ": shift = BY needs the game's method, to count its instructions");
                        continue;
                    }
                    int by = beforeStore ? -1 : at == null ? 0 : Dig.intValue(Dig.element(at, "by"), 0);
                    points = new ArrayList<>();
                    for (int i : Frames.calls(tm, shifted.kind(), shifted.owner(), shifted.name(), shifted.desc(), ordinal)) {
                        Expressions.Point p = Expressions.shifted(tm, i, by);
                        if (p == null) {
                            problem(m, what + ": " + by + " instructions off " + shifted.name() + " in the game's " + s.name()
                                    + " is nothing RGCT names (a call, a field, a constant, a store or a load)");
                            points = null;
                            break;
                        }
                        points.add(p);
                    }
                    if (points == null) {
                        continue;
                    }
                    if (points.isEmpty()) {
                        if (require > 0) {
                            problem(m, what + ": the game's " + dots(t) + "." + s.name() + " has no " + shifted.name()
                                    + (ordinal >= 0 ? " #" + ordinal : ""));
                        }
                        continue;
                    }
                } else if (atValue.equals("INVOKE_ASSIGN") && (kind.equals("Inject") || kind.equals("ModifyVariable"))) {
                    // after the call's result is stored to a local: a store RGCT names, else the call
                    Call invoked = call("INVOKE", atTarget, opcode, args);
                    if (invoked == null || !invoked.kind().equals("call")) {
                        continue;                           // the reader said why
                    }
                    if (tm == null) {
                        problem(m, what + ": INVOKE_ASSIGN needs the game's method, to find the store");
                        continue;
                    }
                    points = new ArrayList<>();
                    for (int i : Frames.calls(tm, "call", invoked.owner(), invoked.name(), invoked.desc(), ordinal)) {
                        Expressions.Point p = Expressions.afterAssign(tm, i);
                        if (p != null) {
                            points.add(p);
                        }
                    }
                    if (points.isEmpty()) {
                        if (require > 0) {
                            problem(m, what + ": the game's " + dots(t) + "." + s.name() + " has no " + invoked.name()
                                    + (ordinal >= 0 ? " #" + ordinal : "") + " whose result is kept");
                        }
                        continue;
                    }
                }
                for (Expressions.Point pt : points) {
                int atNth = pt != null ? pt.nth() : ordinal;
                switch (kind) {
                    case "Inject", "ModifyVariable" -> {
                        boolean inject = kind.equals("Inject");
                        Call call = null;
                        String where = switch (atValue) {
                            case "HEAD" -> "head";
                            case "RETURN", "TAIL" -> "return";
                            case "INVOKE", "FIELD" -> {
                                if (pt != null) {                   // shift = BY: the point it comes to
                                    call = asCall(pt);
                                    yield pt.after() ? "aftercall" : "call";
                                }
                                call = call(atValue, atTarget, opcode, args);
                                yield call == null || call.kind().equals("element") ? null
                                        : shift.isEmpty() || shift.equals("BEFORE") ? "call" : shift.equals("AFTER") ? "aftercall" : null;
                            }
                            case "NEW" -> {
                                // before the new's constructor call (its arguments made), or after it (the object made)
                                call = call(atValue, atTarget, opcode, args);
                                if (!inject && shift.equals("BY")) {
                                    yield null;                 // the reader said why
                                }
                                if (call != null && call.desc().equals("?")) {
                                    call = newMade(m, what, tm, call);
                                }
                                if (!inject && call != null) {
                                    // a local changed at the new's NEW, before its arguments are made of it (Mixin's
                                    // point); right after the NEW (shift AFTER) it's the same, for a local
                                    call = new Call("allocate", call.owner(), "<init>", call.desc(), call.values(), false);
                                    yield "call";
                                }
                                yield call == null ? null
                                        : shift.isEmpty() || shift.equals("BEFORE") ? "call" : shift.equals("AFTER") ? "aftercall" : null;
                            }
                            case "MIXINEXTRAS:EXPRESSION", "INVOKE_ASSIGN", "STORE", "LOAD" -> {
                                call = asCall(pt);
                                yield pt.after() ? "aftercall" : "call";
                            }
                            case "CTOR_HEAD" -> {
                                // Mixin's ConstructorHead (since 1.43): a method's head, a constructor's after its super(...) or this(...)
                                if (!inject || !s.name().equals("<init>")) {
                                    yield inject ? "head" : null;       // the reader said why, of a local
                                }
                                if (pt != null) {                       // enforce=PRE_BODY: the point the body starts at
                                    call = asCall(pt);
                                    yield pt.after() ? "aftercall" : "call";
                                }
                                Init made = ctorHead(m, what, t, tm, args, require);
                                if (made == null) {
                                    yield null;
                                }
                                call = made.call();
                                atNth = made.nth();
                                yield "aftercall";
                            }
                            default -> null;
                        };
                        if (where == null) {
                            continue;                       // the reader said why
                        }
                        if (pt == null && call != null && call.kind().equals("call") && call.name().equals("<init>")) {
                            Init init = init(m, what, tm, call, ordinal);
                            if (init == null) {
                                continue;
                            }
                            call = init.call();
                            atNth = init.nth();
                            if (call.kind().equals("delegate") && where.equals("call") && inject
                                    && !Dig.boolValue(Dig.element(at, "unsafe"))) {
                                problem(m, what + ": before the constructor's " + dots(call.owner()) + " this(...) or super(...),"
                                        + " which Mixin refuses too (an @Inject in a constructor goes after it, unless unsafe)");
                                continue;
                            }
                        }
                        if (pt == null) {
                            call = asMade(tm, call, opcode);
                        }
                        List<Integer> spots = pt != null ? List.of(pt.index() + (pt.after() && pt.kind().equals("store") ? 1 : 0))
                                : spots(tm, where, call, atNth);
                        if (spots != null && spots.isEmpty()) {
                            if (require > 0) {
                                problem(m, what + ": the game's " + dots(t) + "." + s.name() + " has no "
                                        + (call == null ? "return" : call.name() + (ordinal >= 0 ? " #" + ordinal : "")));
                            }
                            continue;
                        }
                        int taken;
                        String var = "-";
                        int captured = 0;
                        if (inject) {
                            int ci = -1;
                            for (int i = 0; i < params && ci < 0; i++) {
                                String d = h.parameterType(i).descriptorString();
                                if (d.equals("L" + CI + ";") || d.equals("L" + CIR + ";")) {
                                    ci = i;
                                }
                            }
                            if (ci < 0 || ci != params - 1 && !capture) {
                                problem(m, what + ": its last parameter isn't a CallbackInfo");
                                continue;
                            }
                            taken = ci;
                            captured = params - ci - 1;
                        } else {
                            if (where.equals("return")) {
                                problem(m, what + ": a local changed at a return, where it's about to vanish");
                                continue;
                            }
                            if (params < 1 || !h.returnType().equals(h.parameterType(0))) {
                                problem(m, what + ": takes and returns the value it changes, and doesn't");
                                continue;
                            }
                            Frames.Ask ask = new Frames.Ask(h.parameterType(0).descriptorString(), Dig.intValue(Dig.element(a, "ordinal"), -1),
                                    Dig.intValue(Dig.element(a, "index"), -1), Dig.strings(Dig.element(a, "name")),
                                    Dig.boolValue(Dig.element(a, "argsOnly")));
                            var = resolve(m, what, tm, spots, List.of(new Sugar("v", ask, -1)));
                            if (var == null) {
                                continue;
                            }
                            taken = params - 1;
                        }
                        if (taken != 0 && taken != targetParams) {
                            problem(m, what + ": takes " + taken + " of the method's " + targetParams + " arguments");
                            continue;
                        }
                        List<Sugar> all = new ArrayList<>();
                        for (int k = 0; k < captured; k++) {
                            all.add(new Sugar("v", new Frames.Ask(h.parameterType(params - captured + k).descriptorString(), -1, -1, List.of(), false), k));
                        }
                        all.addAll(sugar);
                        String locals = resolve(m, what, tm, spots, all);
                        if (locals == null) {
                            continue;
                        }
                        lines.add(String.join("\t", inject ? "inject" : "variable", s.name(), s.desc(), where, owner, hname, hdesc, self,
                                inject ? (cancellable ? "1" : "0") : var, String.valueOf(require),
                                call == null ? "-" : call.kind(), call == null ? "-" : dots(call.owner()), call == null ? "-" : call.name(),
                                call == null ? "-" : call.desc(), String.valueOf(atNth), locals));
                    }
                    case "ModifyReturnValue" -> {
                        // the value returned, then the method's first arguments if it takes them (Mixin's
                        // Injector.validateParams: captureTargetArgs, a prefix of the target's)
                        if (params < 1 || params - 1 > targetParams) {
                            problem(m, what + ": takes " + params + " values, not the one returned and some of the method's "
                                    + targetParams + " arguments");
                            continue;
                        }
                        String locals = resolve(m, what, tm, spots(tm, "return", null, -1), sugar);
                        if (locals == null) {
                            continue;
                        }
                        lines.add(String.join("\t", "wrap", s.name(), s.desc(), "returnvalue", "-", "-", "-", "-", "-1", "0", "0", "-1",
                                owner, hname, hdesc, self, locals));
                    }
                    case "ModifyConstant" -> {
                        if (!sugar.isEmpty()) {
                            continue;                       // the reader said why: @Local at a constant, not yet
                        }
                        for (AnnotationValue v : Dig.values(Dig.element(a, "constant"))) {
                            Annotation cc = v instanceof AnnotationValue.OfAnnotation an ? an.annotation() : null;
                            String cls = cc == null ? null : Dig.classValue(cc);
                            if (cls != null) {
                                classConstant(m, what, t, s, tm, cls, Dig.intValue(Dig.element(cc, "ordinal"), -1), h, params,
                                        targetParams, require, owner, hname, hdesc, self, lines);
                                continue;
                            }
                            String[] k = cc == null ? null : Dig.constant(cc);
                            if (k == null) {
                                continue;                   // the reader said why
                            }
                            if (params < 1 || !h.parameterType(0).descriptorString().equals(k[0])
                                    || !h.returnType().descriptorString().equals(k[0])) {
                                problem(m, what + ": takes and returns the constant's " + ClassDesc.ofDescriptor(k[0]).displayName()
                                        + ", and doesn't");
                                continue;
                            }
                            if (params - 1 > targetParams) {
                                problem(m, what + ": takes " + params + " values, which doesn't fit the constant and the method's "
                                        + targetParams);
                                continue;
                            }
                            int ord = Dig.intValue(Dig.element(cc, "ordinal"), -1);
                            lines.add(String.join("\t", "wrap", s.name(), s.desc(), "expression", "constant", "-", k[1], k[0],
                                    String.valueOf(ord), "0", "0", "-1", owner, hname, hdesc, self, "-"));
                        }
                    }
                    case "WrapMethod" -> {
                        if (s.desc().equals("*")) {
                            problem(m, what + ": which " + s.name() + "? The game's classes tell, and they aren't here");
                            continue;
                        }
                        MethodTypeDesc td = MethodTypeDesc.ofDescriptor(s.desc());
                        if (params != td.parameterCount() + 1
                                || !h.parameterType(params - 1).descriptorString().equals("L" + OPERATION + ";")) {
                            problem(m, what + ": takes the method's " + td.parameterCount() + " arguments and an Operation, and doesn't");
                            continue;
                        }
                        if (sugar.stream().anyMatch(x -> x.share() == null)) {
                            // MixinExtras' WrapMethodInjector takes @Share alone: "has an excess parameter"
                            problem(m, what + ": a @Local in a @WrapMethod, which MixinExtras refuses too (InvalidInjectionException:"
                                    + " an excess parameter); a @Share it takes");
                            continue;
                        }
                        boolean isStatic = tm != null ? tm.flags().has(AccessFlag.STATIC) : self.equals("0");
                        int n = td.parameterCount() + (isStatic ? 0 : 1);
                        // @Shares (since 1.44): the wrapper makes them, for the handlers inside it too
                        String shares = resolve(m, what, tm, null, sugar);
                        lines.add(String.join("\t", "wrap", s.name(), s.desc(), "method", "-", "-", "-", "-", "-1", String.valueOf(n),
                                td.returnType().equals(ConstantDescs.CD_void) ? "1" : "0", isStatic ? "0" : "1",
                                owner, hname, hdesc, self, shares));
                    }
                    case "Redirect", "WrapOperation", "WrapWithCondition", "ModifyArg", "ModifyArgs", "ModifyExpressionValue", "ModifyReceiver" -> {
                        Call call = pt != null ? asCall(pt) : call(atValue, atTarget, opcode, args);
                        if (call == null) {
                            continue;                       // the reader said why
                        }
                        if (pt == null && call.kind().equals("call") && call.name().equals("<init>")) {
                            Init init = init(m, what, tm, call, ordinal);
                            if (init == null) {
                                continue;
                            }
                            call = init.call();
                            atNth = init.nth();
                        }
                        if (pt == null) {
                            call = asMade(tm, call, opcode);
                        }
                        if (call.kind().equals("store") || call.kind().equals("lambda") && !kind.equals("ModifyExpressionValue")) {
                            problem(m, what + ": the expression comes to " + (call.kind().equals("store") ? "a store to a local"
                                    : "a lambda made") + ", which a @" + kind + " can't change: not yet");
                            continue;
                        }
                        String k = switch (kind) {
                            case "Redirect" -> "redirect";
                            case "WrapOperation" -> "operation";
                            case "WrapWithCondition" -> "condition";
                            case "ModifyArg" -> "modifyarg";
                            case "ModifyArgs" -> "args";
                            case "ModifyReceiver" -> "receiver";
                            default -> "expression";
                        };
                        if (call.kind().equals("delegate") && !k.equals("modifyarg")) {
                            problem(m, what + ": at the constructor's " + dots(call.owner()) + " this(...) or super(...), which makes"
                                    + " the object: a @ModifyArg changes its arguments; a @" + kind + ": not yet");
                            continue;
                        }
                        if (call.kind().equals("delegate") && self.equals("1")) {
                            // Mixin's Injector.checkTargetForNode: "%s handler before %s() invocation must be static"
                            problem(m, what + ": before the constructor's " + dots(call.owner()) + " this(...) or super(...) the object"
                                    + " isn't made yet, so the handler must be static, as Mixin says too (InvalidInjectionException)");
                            continue;
                        }
                        if (call.kind().equals("new")) {
                            if (k.equals("condition")) {
                                problem(m, what + ": at a new: not yet");
                                continue;
                            }
                            if (k.equals("args") && call.desc().equals("?")) {
                                // a @ModifyArgs at a new (since 1.55.1: Leawind's Third Person's at new Vec2(...)) goes as a
                                // wrap of it, the Args its arguments; its Args don't say which constructor
                                problem(m, what + ": which of " + dots(call.owner()) + "'s constructors? The handler's Args don't say");
                                continue;
                            }
                            if (call.desc().equals("?")) {
                                call = constructor(call.owner(), h, k.equals("operation") ? 1 : 0, k.equals("expression"), targetParams);
                                if (call == null) {
                                    problem(m, what + ": which of " + dots(Dig.newTarget(atTarget, args)[0]) + "'s constructors? The handler doesn't say");
                                    continue;
                                }
                            }
                        }
                        if (call.kind().equals("load") && !k.equals("expression")) {
                            problem(m, what + ": the expression comes to a local, which only a @ModifyExpressionValue changes: not yet");
                            continue;
                        }
                        if (call.kind().equals("compare") && !k.equals("expression") && !k.equals("operation")) {
                            problem(m, what + ": a comparison takes @ModifyExpressionValue and @WrapOperation; a @" + kind + ": not yet");
                            continue;
                        }
                        if (call.kind().equals("constant") && (k.equals("redirect") || k.equals("modifyarg") || k.equals("args"))) {
                            problem(m, what + ": a constant can't be redirected: not yet");
                            continue;
                        }
                        int n = call.values();
                        if (k.equals("receiver") && (call.kind().equals("call") || call.kind().startsWith("harvest") || call.kind().equals("sow"))
                                && n == (call.kind().equals("call") ? MethodTypeDesc.ofDescriptor(call.desc()).parameterCount() : call.kind().equals("sow") ? 1 : 0)) {
                            problem(m, what + ": a static " + (call.kind().equals("call") ? "call" : "field") + " has no receiver to change");
                            continue;
                        }
                        if (k.equals("receiver") && !(call.kind().equals("call") || call.kind().equals("harvest") || call.kind().equals("sow"))) {
                            problem(m, what + ": a receiver of a " + call.kind() + ": not yet");
                            continue;
                        }
                        int extra = switch (k) {
                            case "redirect", "condition", "receiver" -> params - n;
                            case "operation" -> params - n - 1;
                            default -> params - 1;
                        };
                        if (extra < 0 || extra > targetParams) {
                            problem(m, what + ": takes " + params + " values, which doesn't fit the call's " + n + " and the method's "
                                    + targetParams);
                            continue;
                        }
                        int index = -1;
                        if (k.equals("args")) {
                            if (!h.parameterType(0).descriptorString().equals("Lorg/spongepowered/asm/mixin/injection/invoke/arg/Args;")
                                    || !h.returnType().equals(ConstantDescs.CD_void)) {
                                problem(m, what + ": takes the call's Args first and returns nothing, and doesn't");
                                continue;
                            }
                            index = n - MethodTypeDesc.ofDescriptor(call.desc()).parameterCount();   // the receiver, or none
                        }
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
                        String locals = "-";
                        if (!sugar.isEmpty()) {
                            if (call.kind().equals("element")) {
                                problem(m, what + ": @Local at an array's element: not yet");
                                continue;
                            }
                            locals = resolve(m, what, tm, pt != null ? List.of(pt.index()) : spots(tm, "call", call, atNth), sugar);
                            if (locals == null) {
                                continue;
                            }
                            if (!locals.equals("-")) {
                                for (String tok : locals.split(",")) {
                                    if (!tok.startsWith("v:") && tok.startsWith("a", tok.indexOf(':') + 1)) {
                                        problem(m, what + ": a LocalRef to one of the method's arguments, which a wrap can't set");
                                        locals = null;
                                        break;
                                    }
                                }
                                if (locals == null) {
                                    continue;
                                }
                            }
                        }
                        lines.add(String.join("\t", "wrap", s.name(), s.desc(), k, call.kind(), dots(call.owner()), call.name(), call.desc(),
                                String.valueOf(atNth), String.valueOf(n), call.isVoid() ? "1" : "0", String.valueOf(index),
                                owner, hname, hdesc, self, locals));
                    }
                    default -> {
                        // the reader said why
                    }
                }
                }
        
            }
        }
    }

    /**
     * An injection into methods a mixin adds (since 1.40): Mixin merges them into the class before
     * it injects, so they're there for it. Here they're default methods of a graft, so the hook goes
     * on the graft's method ({@code onto} the graft, then back): an {@code @Inject} at the head or
     * the returns, as the method's own code isn't the game's to read for anything finer.
     */
    private void intoAdded(String m, String what, String kind, String atValue, List<Added> into, MethodTypeDesc h, int params,
                           List<Sugar> sugar, boolean capture, boolean cancellable, int require, String owner, String hname,
                           String hdesc, String self, List<String> lines) {
        String where = switch (atValue) {
            case "HEAD" -> "head";
            case "RETURN", "TAIL" -> "return";
            default -> null;
        };
        if (!kind.equals("Inject") || where == null || !sugar.isEmpty() || capture) {
            return;                             // the reader said why: only an @Inject at the head or the returns, yet
        }
        int ci = params - 1;
        String last = params < 1 ? "" : h.parameterType(ci).descriptorString();
        if (!last.equals("L" + CI + ";") && !last.equals("L" + CIR + ";")) {
            problem(m, what + ": its last parameter isn't a CallbackInfo");
            return;
        }
        for (Added a : into) {
            int targetParams = MethodTypeDesc.ofDescriptor(a.desc()).parameterCount();
            if (ci != 0 && ci != targetParams) {
                problem(m, what + ": takes " + ci + " of the method's " + targetParams + " arguments");
                continue;
            }
            lines.add(String.join("\t", "onto", a.graft()));
            lines.add(String.join("\t", "inject", a.name(), a.desc(), where, owner, hname, hdesc, self, cancellable ? "1" : "0",
                    String.valueOf(require), "-", "-", "-", "-", "-1", "-"));
            lines.add(String.join("\t", "onto", "-"));
        }
    }

    /**
     * A class as {@code @ModifyConstant}'s constant (since 1.40), as Mixin takes it: its
     * {@code ordinal} counts the class's literals, casts and {@code instanceof}s in the code's order.
     * An {@code instanceof} goes to the handler, {@code (Object, Class)} giving the outcome (a
     * {@code boolean}, or a class the object is then tested against); a literal is changed by it,
     * {@code (Class)} giving a {@code Class}; a cast Mixin refuses, and so does this.
     */
    private void classConstant(String m, String what, String t, Sel s, MethodModel tm, String cls, int ordinal, MethodTypeDesc h,
                               int params, int targetParams, int require, String owner, String hname, String hdesc, String self,
                               List<String> lines) {
        if (tm == null) {
            problem(m, what + ": a class constant needs the game's method, to tell an instanceof from a class literal");
            return;
        }
        List<String> sites = Dig.classSites(tm, cls);
        List<Integer> picked = new ArrayList<>();
        for (int i = 0; i < sites.size(); i++) {
            if (ordinal < 0 || i == ordinal) {
                picked.add(i);
            }
        }
        if (picked.isEmpty()) {
            return;                             // the reader said so, when it's required
        }
        String object = ConstantDescs.CD_Object.descriptorString();
        String klass = ConstantDescs.CD_Class.descriptorString();
        for (int i : picked) {
            String site = sites.get(i);
            int encore = (int) sites.subList(0, i).stream().filter(site::equals).count();    // among its own kind, as RGCT counts
            if (site.equals("checkcast")) {
                return;                         // the reader said so: Mixin refuses a cast (InvalidInjectionException)
            }
            if (site.equals("instanceof")) {
                String r = h.returnType().descriptorString();
                if (params < 2 || !h.parameterType(0).descriptorString().equals(object) || !h.parameterType(1).descriptorString().equals(klass)
                        || !r.equals("Z") && !r.equals(klass)) {
                    problem(m, what + ": at an instanceof, takes the object and the class (Object, Class) and gives a boolean"
                            + " or a Class, and doesn't");
                    return;
                }
                if (params - 2 > targetParams) {
                    problem(m, what + ": takes " + (params - 2) + " of the method's " + targetParams + " arguments");
                    return;
                }
                lines.add(String.join("\t", "wrap", s.name(), s.desc(), "instanceof", "instanceof", dots(cls), "-",
                        "(Ljava/lang/Object;)Z", String.valueOf(encore), "1", "0", r.equals("Z") ? "0" : "1", owner, hname, hdesc, self, "-"));
            } else {
                if (params < 1 || !h.parameterType(0).descriptorString().equals(klass) || !h.returnType().descriptorString().equals(klass)) {
                    problem(m, what + ": at a class literal, takes and returns the Class, and doesn't");
                    return;
                }
                if (params - 1 > targetParams) {
                    problem(m, what + ": takes " + (params - 1) + " of the method's " + targetParams + " arguments");
                    return;
                }
                lines.add(String.join("\t", "wrap", s.name(), s.desc(), "expression", "constant", "-", cls, klass,
                        String.valueOf(encore), "0", "0", "-1", owner, hname, hdesc, self, "-"));
            }
        }
    }

    /** An expression's point as the plan's call. */
    private static Call asCall(Expressions.Point p) {
        return new Call(p.kind(), p.owner(), p.name(), p.desc(), p.values(), p.isVoid());
    }

    // --- locals: @Local, @ModifyVariable, old-style capture -------------------------------------------------

    /**
     * A handler parameter Mixin fills from the method's locals: {@code kind} is {@code v} for the
     * value itself, else the {@code LocalRef} it comes in; {@code ask} says which, or
     * {@code captured} is its place among the body's locals (old-style capture), or {@code share}
     * names the value its handlers share ({@code @Share}).
     */
    private record Sugar(String kind, Frames.Ask ask, int captured, String share) {
        Sugar(String kind, Frames.Ask ask, int captured) {
            this(kind, ask, captured, null);
        }
    }

    private static final String REF = "Lcom/llamalad7/mixinextras/sugar/ref/";

    /** The handler's trailing {@code @Local} (and {@code @Share}) parameters; null (and a problem) when one can't be read. */
    private List<Sugar> sugar(String m, String what, MethodModel mm) {
        List<List<Annotation>> pa = new ArrayList<>();
        MethodTypeDesc type = mm.methodTypeSymbol();
        for (int i = 0; i < type.parameterCount(); i++) {
            pa.add(new ArrayList<>());
        }
        mm.findAttribute(Attributes.runtimeInvisibleParameterAnnotations()).ifPresent(x -> add(pa, x.parameterAnnotations()));
        mm.findAttribute(Attributes.runtimeVisibleParameterAnnotations()).ifPresent(x -> add(pa, x.parameterAnnotations()));
        List<Sugar> out = new ArrayList<>();
        for (int i = 0; i < type.parameterCount(); i++) {
            Annotation local = Dig.find(pa.get(i), Dig.EXTRAS + "sugar/Local;");
            Annotation share = Dig.find(pa.get(i), Dig.EXTRAS + "sugar/Share;");
            if (Dig.find(pa.get(i), Dig.EXTRAS + "sugar/Cancellable;") != null) {
                problem(m, what + ": @Cancellable, the CallbackInfo of a wrap: not yet");
                return null;
            }
            if (share != null) {
                String d = type.parameterType(i).descriptorString();
                if (!d.startsWith(REF)) {
                    problem(m, what + ": @Share on a " + ClassDesc.ofDescriptor(d).displayName() + ", not a LocalRef");
                    return null;
                }
                String kind = d.substring(REF.length(), d.length() - 1);
                String ns = Dig.strings(Dig.element(share, "namespace")).stream().findFirst().orElse(dots(m));
                String name = Dig.strings(Dig.element(share, "value")).stream().findFirst().orElse("");
                out.add(new Sugar(kind, null, -1, ns + "/" + name));
                continue;
            }
            if (local == null) {
                if (!out.isEmpty()) {
                    problem(m, what + ": a parameter after its @Locals that isn't one");
                    return null;
                }
                continue;
            }
            String d = type.parameterType(i).descriptorString();
            String kind = "v";
            if (d.startsWith(REF)) {
                kind = d.substring(REF.length(), d.length() - 1);
                d = switch (kind) {
                    case "LocalBooleanRef" -> "Z";
                    case "LocalByteRef" -> "B";
                    case "LocalCharRef" -> "C";
                    case "LocalShortRef" -> "S";
                    case "LocalIntRef" -> "I";
                    case "LocalLongRef" -> "J";
                    case "LocalFloatRef" -> "F";
                    case "LocalDoubleRef" -> "D";
                    case "LocalRef" -> refType(mm, i);
                    default -> null;
                };
                if (d == null) {
                    problem(m, what + ": a " + kind + " whose type OPWGB can't tell");
                    return null;
                }
            }
            out.add(new Sugar(kind, new Frames.Ask(d, Dig.intValue(Dig.element(local, "ordinal"), -1),
                    Dig.intValue(Dig.element(local, "index"), -1), Dig.strings(Dig.element(local, "name")),
                    Dig.boolValue(Dig.element(local, "argsOnly"))), -1));
        }
        return out;
    }

    private static void add(List<List<Annotation>> to, List<List<Annotation>> from) {
        // the attribute may stop at the last parameter it annotates
        for (int i = 0; i < from.size() && i < to.size(); i++) {
            to.get(i).addAll(from.get(i));
        }
    }

    /** {@code LocalRef<T>}'s {@code T}, erased, from the handler's generic signature; null if it can't be told. */
    private static String refType(MethodModel mm, int param) {
        return mm.findAttribute(Attributes.signature()).map(sa -> {
            var sig = sa.asMethodSignature();
            if (param >= sig.arguments().size() || !(sig.arguments().get(param) instanceof java.lang.classfile.Signature.ClassTypeSig ref)
                    || ref.typeArgs().size() != 1 || !(ref.typeArgs().getFirst() instanceof java.lang.classfile.Signature.TypeArg.Bounded b)) {
                return null;
            }
            return switch (b.boundType()) {
                case java.lang.classfile.Signature.ClassTypeSig ct -> ct.classDesc().descriptorString();
                case java.lang.classfile.Signature.ArrayTypeSig at -> erase(at.signatureString());
                default -> null;
            };
        }).orElse(null);
    }

    /** A signature without its type arguments: a descriptor, unless it names a type variable. */
    private static String erase(String sig) {
        StringBuilder sb = new StringBuilder();
        int depth = 0;
        for (char ch : sig.toCharArray()) {
            if (ch == '<') {
                depth++;
            } else if (ch == '>') {
                depth--;
            } else if (depth == 0) {
                sb.append(ch);
            }
        }
        String out = sb.toString();
        return out.contains("T") && out.replaceAll("L[^;]*;", "").contains("T") ? null : out;
    }

    /**
     * The constructor a bare {@code @At("NEW")} of an injection means: the one of its class the target
     * method calls (Mixin takes every one; RGCT names one). Null, said, when it can't tell.
     */
    private Call newMade(String m, String what, MethodModel tm, Call call) {
        if (tm == null) {
            problem(m, what + ": which of " + dots(call.owner()) + "'s constructors? The game's method tells, and it isn't here");
            return null;
        }
        java.util.Set<String> descs = new java.util.LinkedHashSet<>();
        List<CodeElement> code = tm.code().orElseThrow().elementList();
        for (int i : Frames.calls(tm, "new", call.owner(), "<init>", "?", -1)) {
            descs.add(((InvokeInstruction) code.get(i)).type().stringValue());
        }
        if (descs.size() != 1) {
            problem(m, what + ": " + (descs.isEmpty() ? "the game's method makes no " + dots(call.owner())
                    : "the game's method makes " + dots(call.owner()) + " with " + descs.size() + " constructors: not yet"));
            return null;
        }
        String d = descs.iterator().next();
        return new Call("new", call.owner(), "<init>", d, MethodTypeDesc.ofDescriptor(d).parameterCount(), false);
    }

    /** A constructor's call as RGCT names it: a new's ({@code new}) or the constructor's own ({@code delegate}), and its nth among those. */
    private record Init(Call call, int nth) {
    }

    /**
     * An {@code @At("INVOKE")} of a constructor ({@code <init>}) as RGCT names it (since 1.40).
     * Mixin's INVOKE takes every {@code invokespecial} of it alike, a new's constructor call and
     * the constructor's own this(...) or super(...), its ordinal counting both. RGCT names them
     * apart: a new (Rgct.construct) or the constructor's own call (Rgct.constructorCall), each
     * counted among its kind. Null, said, when it can't tell, or the injection takes both.
     */
    private Init init(String m, String what, MethodModel tm, Call call, int ordinal) {
        if (tm == null || tm.code().isEmpty()) {
            problem(m, what + ": a call of " + dots(call.owner()) + "'s constructor: is it a new or this(...)/super(...)?"
                    + " The game's method tells, and it isn't here");
            return null;
        }
        List<Integer> news = Frames.calls(tm, "new", call.owner(), "<init>", call.desc(), -1);
        List<Integer> own = Frames.calls(tm, "delegate", call.owner(), "<init>", call.desc(), -1);
        List<Integer> all = new ArrayList<>(news);
        all.addAll(own);
        java.util.Collections.sort(all);
        int params = MethodTypeDesc.ofDescriptor(call.desc()).parameterCount();
        if (ordinal >= 0 && ordinal < all.size() || ordinal < 0 && (news.isEmpty() || own.isEmpty())) {
            boolean isNew = ordinal >= 0 ? news.contains(all.get(ordinal)) : !news.isEmpty() || own.isEmpty();
            List<Integer> kind = isNew ? news : own;
            int nth = ordinal < 0 ? -1 : kind.indexOf(all.get(ordinal));
            return new Init(new Call(isNew ? "new" : "delegate", call.owner(), "<init>", call.desc(), params, !isNew), nth);
        }
        if (ordinal >= 0) {
            return new Init(new Call("new", call.owner(), "<init>", call.desc(), params, false), ordinal);   // none: said where it's missed
        }
        problem(m, what + ": the game's method calls " + dots(call.owner()) + "'s constructor both for a new and as its own"
                + " this(...) or super(...), and the injection takes every one: not yet");
        return null;
    }

    /**
     * Where Mixin's {@code @At("CTOR_HEAD")} lands in a constructor (since 1.43), as its
     * ConstructorHead finds it: {@code enforce=POST_DELEGATE}, right after the constructor's own
     * super(...) or this(...); the default, right after the last constructor call of the class or
     * its superclass in the constructor (Mixin's initialiser point: that's super(...) or this(...)
     * unless the body makes one of them with a new), else after super(...)/this(...), else the head.
     * Mixin's further step, after the stores to fields a mixin initialises, is moot here: such
     * fields are eggs, hatched at their first read. {@code enforce=PRE_BODY}: {@link #preBody}.
     * Null, said, when it can't tell.
     */
    private Init ctorHead(String m, String what, String t, MethodModel tm, List<String> args, int require) {
        String enforce = enforce(args);
        if (!List.of("DEFAULT", "POST_DELEGATE").contains(enforce)) {
            problem(m, what + ": @At(\"CTOR_HEAD\") with enforce=" + enforce);
            return null;
        }
        if (tm == null || tm.code().isEmpty()) {
            problem(m, what + ": CTOR_HEAD needs the game's constructor, to find its super(...) or this(...)");
            return null;
        }
        String up = game.superOf(t);
        List<CodeElement> code = tm.code().orElseThrow().elementList();
        java.util.ArrayDeque<String> made = new java.util.ArrayDeque<>();
        int delegate = -1;
        int last = -1;
        boolean lastOfNew = false;
        for (int i = 0; i < code.size(); i++) {
            CodeElement e = code.get(i);
            if (e instanceof java.lang.classfile.instruction.NewObjectInstruction n) {
                made.push(n.className().asInternalName());
            } else if (e instanceof InvokeInstruction ii && ii.opcode() == java.lang.classfile.Opcode.INVOKESPECIAL
                    && ii.name().equalsString("<init>")) {
                String o = ii.owner().asInternalName();
                boolean ofNew = !made.isEmpty() && made.peek().equals(o);
                if (ofNew) {
                    made.pop();
                } else if (delegate < 0) {
                    delegate = i;
                }
                if (o.equals(t) || o.equals(up)) {
                    last = i;
                    lastOfNew = ofNew;
                }
            }
        }
        if (enforce.equals("POST_DELEGATE") || last < 0) {
            if (delegate < 0) {
                if (enforce.equals("POST_DELEGATE") && require > 0) {
                    problem(m, what + ": the game's " + dots(t) + " constructor calls no super(...) or this(...)");
                }
                return null;        // DEFAULT without one: the head, which a constructor of a class file never is without one
            }
            last = delegate;
            lastOfNew = false;
        }
        InvokeInstruction at = (InvokeInstruction) code.get(last);
        String o = at.owner().asInternalName();
        String d = at.type().stringValue();
        String kind = lastOfNew ? "new" : "delegate";
        int nth = Frames.calls(tm, kind, o, "<init>", d, -1).indexOf(last);
        return new Init(new Call(kind, o, "<init>", d, MethodTypeDesc.ofDescriptor(d).parameterCount(), !lastOfNew), nth);
    }

    /** A CTOR_HEAD's {@code enforce} (Mixin's InjectionPointData: the last {@code enforce=} of its args), DEFAULT without one. */
    private static String enforce(List<String> args) {
        String enforce = "DEFAULT";
        for (String arg : args) {
            if (arg.startsWith("enforce=")) {
                enforce = arg.substring("enforce=".length());
            }
        }
        return enforce;
    }

    /** Where a method that writes the field an {@code @At("FIELD")} names reads or writes it, in order; empty when it never writes it. */
    private List<Integer> accesses(MethodModel tm, String atTarget, List<String> args) {
        Call read = call("FIELD", atTarget, 0xb4, args);
        if (read == null || !read.kind().equals("harvest") || tm.code().isEmpty()) {
            return List.of();
        }
        List<Integer> writes = Frames.calls(tm, "sow", read.owner(), read.name(), read.desc(), -1);
        if (writes.isEmpty()) {
            return List.of();                   // read only: the reads by themselves, as before
        }
        return java.util.stream.Stream.concat(Frames.calls(tm, "harvest", read.owner(), read.name(), read.desc(), -1).stream(),
                writes.stream()).sorted().toList();
    }

    /**
     * Where Mixin's {@code @At(value = "CTOR_HEAD", args = "enforce=PRE_BODY")} lands in a
     * constructor (since 1.44): its {@code Constructor.findFirstBodyInsn}, by line numbers. Mixin's
     * {@code getRange} takes the line of the first {@code invokespecial <init>} (the start), and the
     * line of the last {@code return} (the end; a {@code return} after a field's store with no line
     * of its own gets the start's); its {@code InsnRange.apply}, from that call on, takes the first
     * instruction of a line from the start to the end, a line ending the range only with its
     * {@code return} right after it. So the field initialisers, on their own lines above, are passed
     * over, and the body's first statement is where it lands. Without a valid range (no line numbers),
     * right after that first constructor call. Here it's the point RGCT names right there: before
     * that instruction (a call, a field, a constant, a load), or right after the one before it.
     * Null, said, when there's none: Mixin fails there too, or RGCT can't name it.
     */
    private Expressions.Point preBody(String m, String what, MethodModel tm) {
        List<CodeElement> code = tm.code().orElseThrow().elementList();
        // Constructor.getRange
        boolean lineValid = false;
        int line = 0;
        int start = 0;
        int end = 0;
        int marker = -1;
        int endReturn = -1;             // a return whose line Mixin makes the start's
        for (int i = 0; i < code.size(); i++) {
            CodeElement e = code.get(i);
            if (e instanceof LineNumber ln) {
                line = ln.line();
                lineValid = true;
            } else if (e instanceof InvokeInstruction ii) {
                if (ii.opcode() == Opcode.INVOKESPECIAL && ii.name().equalsString("<init>") && marker == -1) {
                    marker = i;
                    start = line;
                }
            } else if (e instanceof Instruction in && in.opcode() == Opcode.PUTFIELD) {
                lineValid = false;
            } else if (e instanceof Instruction in && in.opcode() == Opcode.RETURN) {
                if (lineValid) {
                    end = line;
                } else {
                    end = start;
                    endReturn = i;
                }
            }
        }
        if (marker < 0) {
            problem(m, what + ": the game's constructor calls no constructor, so it has no body to find");
            return null;
        }
        int body = -1;
        if (start != 0 && end != 0 && end >= start) {
            // InsnRange.apply(insns, true), from the marker: the first node gathered
            boolean gather = false;
            for (int i = marker; i < code.size() && body < 0; i++) {
                CodeElement e = code.get(i);
                Integer at = e instanceof LineNumber ln ? Integer.valueOf(ln.line()) : null;
                if (at == null && i == endReturn) {
                    gather = true;      // the line Mixin put before that return: the start's, in the range, the return next
                }
                if (at != null) {
                    int next = i + 1;
                    while (next < code.size() && !(code.get(next) instanceof Instruction)) {
                        next++;         // ASM's next node after a line number: the instruction (labels come before it)
                    }
                    boolean nextReturn = next < code.size() && next != endReturn && ((Instruction) code.get(next)).opcode() == Opcode.RETURN;
                    gather = !(at == end && !nextReturn) && at >= start && at <= end;
                } else if (gather && e instanceof Instruction) {
                    body = i;
                }
            }
            if (body < 0) {
                problem(m, what + ": the game's constructor has no body after its field initialisers, by its line numbers,"
                        + " where Mixin fails too");
                return null;
            }
        } else {
            body = marker + 1;          // no range: right after that first constructor call
        }
        while (body < code.size() && !(code.get(body) instanceof Instruction)) {
            body++;
        }
        Expressions.Point p = body < code.size() ? Expressions.shifted(tm, body, 0) : null;
        if (p == null) {
            // right after the constructor call before it: the constructor's own super(...) or this(...), or a new's
            int prev = body - 1;
            while (prev >= 0 && !(code.get(prev) instanceof Instruction)) {
                prev--;
            }
            if (prev >= 0 && code.get(prev) instanceof InvokeInstruction ii && ii.opcode() == Opcode.INVOKESPECIAL
                    && ii.name().equalsString("<init>")) {
                String o = ii.owner().asInternalName();
                String d = ii.type().stringValue();
                for (String kind : List.of("delegate", "new")) {
                    int nth = Frames.calls(tm, kind, o, "<init>", d, -1).indexOf(prev);
                    if (nth >= 0) {
                        return new Expressions.Point(kind, o, "<init>", d, MethodTypeDesc.ofDescriptor(d).parameterCount(),
                                kind.equals("delegate"), nth, true, prev);
                    }
                }
            }
            problem(m, what + ": where the game's constructor's body starts is nothing RGCT names (a call, a field, a constant,"
                    + " a store or a load)");
        }
        return p;
    }

    /** Where an injection lands in {@code tm}: indexes of its code elements. Null without the game. */
    private static List<Integer> spots(MethodModel tm, String where, Call call, int ordinal) {
        if (tm == null || tm.code().isEmpty()) {
            return null;
        }
        return switch (where) {
            case "head" -> Frames.head();
            case "return" -> Frames.returns(tm);
            default -> Frames.calls(tm, call.kind(), call.owner(), call.name(), call.desc(), ordinal);
        };
    }

    /**
     * The plan's word for {@code wants}: one {@code kind:token} each, comma-separated, or {@code -};
     * the same at every spot, or it's a problem (and null).
     */
    private String resolve(String m, String what, MethodModel tm, List<Integer> spots, List<Sugar> wants) {
        if (wants.isEmpty()) {
            return "-";
        }
        if (wants.stream().allMatch(w -> w.share() != null)) {
            spots = List.of(0);         // shares need no frame: any spot says the same
        } else if (spots == null) {
            problem(m, what + ": @Local needs the game's method, to see its locals");
            return null;
        }
        String agreed = null;
        for (int spot : spots) {
            List<Frames.Var> frame = wants.stream().allMatch(w -> w.share() != null) ? List.of() : Frames.at(tm, spot);
            if (frame == null) {
                problem(m, what + ": the game's method has no local variable table, so its locals have no names");
                return null;
            }
            List<String> toks = new ArrayList<>();
            for (Sugar w : wants) {
                Frames.Var v;
                if (w.share() != null) {
                    toks.add(w.kind() + ":s" + w.share());
                    continue;
                }
                if (w.captured() >= 0) {
                    List<Frames.Var> body = Frames.bodyLocals(frame);
                    v = w.captured() < body.size() ? body.get(w.captured()) : null;
                    if (v != null && !v.desc().equals(w.ask().desc())) {
                        problem(m, what + ": captures local " + w.captured() + " as " + ClassDesc.ofDescriptor(w.ask().desc()).displayName()
                                + ", where the game has " + v.name() + ": " + ClassDesc.ofDescriptor(v.desc()).displayName());
                        return null;
                    }
                } else {
                    v = Frames.pick(frame, w.ask());
                }
                if (v == null) {
                    problem(m, what + ": " + (w.captured() >= 0 ? "local " + w.captured() : "@Local " + w.ask().label())
                            + ": not one such there. In scope: " + String.join(", ", frame.stream()
                            .map(x -> x.name() + ": " + ClassDesc.ofDescriptor(x.desc()).displayName()).toList()));
                    return null;
                }
                toks.add(w.kind() + ":" + v.token());
            }
            String here = String.join(",", toks);
            if (agreed == null) {
                agreed = here;
            } else if (!agreed.equals(here)) {
                problem(m, what + ": its locals are " + agreed + " at one spot and " + here + " at another");
                return null;
            }
        }
        return agreed == null ? "-" : agreed;
    }

    /**
     * The call as the game's method makes it. One it makes only as a {@code super} call (an
     * {@code invokespecial} that isn't a constructor): Mixin's {@code @At("INVOKE")} takes any
     * opcode, RGCT names a super call apart ({@code Rgct.superCall}), so it's that kind; one made
     * both ways stays a plain call. And a field read with no opcode said, only written there: a write.
     */
    private static Call asMade(MethodModel tm, Call call, int opcode) {
        if (call == null || tm == null || tm.code().isEmpty()) {
            return call;
        }
        if (call.kind().equals("harvest") && opcode < 0) {
            // @At("FIELD") without an opcode is any access (Mixin's BeforeFieldAccess): a field the
            // method only writes is a write there
            boolean reads = false;
            boolean writes = false;
            for (CodeElement e : tm.code().get()) {
                if (e instanceof FieldInstruction fi && fi.owner().asInternalName().equals(call.owner())
                        && fi.name().equalsString(call.name())) {
                    if (fi.opcode() == Opcode.GETFIELD || fi.opcode() == Opcode.GETSTATIC) {
                        reads = true;
                    } else {
                        writes = true;
                    }
                }
            }
            return writes && !reads ? new Call("sow", call.owner(), call.name(), call.desc(), call.values() + 1, true) : call;
        }
        if (!call.kind().equals("call") || call.name().equals("<init>")) {
            return call;
        }
        boolean special = false;
        boolean other = false;
        for (CodeElement e : tm.code().get()) {
            if (e instanceof InvokeInstruction ii && ii.owner().asInternalName().equals(call.owner())
                    && ii.name().equalsString(call.name()) && ii.type().equalsString(call.desc())) {
                if (ii.opcode() == Opcode.INVOKESPECIAL) {
                    special = true;
                } else {
                    other = true;
                }
            }
        }
        return special && !other ? new Call("super", call.owner(), call.name(), call.desc(), call.values(), call.isVoid()) : call;
    }

    /** A call (or field access) as an injection's {@code @At} names it. */
    private record Call(String kind, String owner, String name, String desc, int values, boolean isVoid) {
    }

    /**
     * The constructor of {@code owner} a handler at a bare {@code @At("NEW")} means: the first whose
     * arguments the handler's start with ({@code operation}: then an Operation; for a changed result,
     * the object itself), the rest no more than the target method's.
     */
    private Call constructor(String owner, MethodTypeDesc h, int operation, boolean result, int targetParams) {
        if (!game.known()) {
            return null;
        }
        for (MethodModel c : game.get(owner).map(ClassModel::methods).orElse(List.of())) {
            if (!c.methodName().equalsString("<init>")) {
                continue;
            }
            MethodTypeDesc t = c.methodTypeSymbol();
            int n = result ? 1 : t.parameterCount();
            if (h.parameterCount() < n + operation || h.parameterCount() - n - operation > targetParams) {
                continue;
            }
            boolean fits = true;
            for (int i = 0; i < t.parameterCount() && !result; i++) {
                fits &= h.parameterType(i).equals(t.parameterType(i));
            }
            if (result && !h.parameterType(0).descriptorString().equals("L" + owner + ";")) {
                fits = false;
            }
            if (fits) {
                return new Call("new", owner, "<init>", t.descriptorString(), t.parameterCount(), false);
            }
        }
        return null;
    }

    private Call call(String atValue, String atTarget, int opcode, List<String> args) {
        if (atValue.equals("CONSTANT")) {
            String[] c = Dig.constantArgs(args);
            return c == null ? null : new Call("constant", "-", c[1], c[0], 0, false);
        }
        if (atValue.equals("NEW")) {
            String[] n = Dig.newTarget(atTarget, args);
            if (n == null) {
                return null;
            }
            // without the constructor's descriptor, the injection's case picks it by the handler
            return new Call("new", n[0], "<init>", n[1] == null ? "?" : n[1],
                    n[1] == null ? -1 : MethodTypeDesc.ofDescriptor(n[1]).parameterCount(), false);
        }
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
        String outer = self.contains("$") ? self.substring(0, self.lastIndexOf('$')) : null;
        if (outer != null && gone.containsKey(outer) && !classes.containsKey(entry) && !isMixin(cm)) {
            inner(entry, cm, outer);
            if (classes.containsKey(entry)) {
                return;             // what it reached of the mixin's it reaches through the graft now (its old pool stays)
            }
        }
        for (PoolEntry pe : cm.constantPool()) {
            if (pe instanceof MemberRefEntry ref && gone.containsKey(ref.owner().asInternalName())) {
                Set<String> members = gone.get(ref.owner().asInternalName());
                String key = ref instanceof FieldRefEntry ? ref.name().stringValue() + ":" : ref.name().stringValue() + ref.type().stringValue();
                if (members.contains(key)) {
                    String text = dots(self) + " reaches " + dots(ref.owner().asInternalName()) + "'s instance member " + ref.name()
                            + ", which became the graft's: not yet";
                    problems.add(text);
                    located.add(new Problem(null, text));
                }
            }
        }
    }

    private static boolean isMixin(ClassModel cm) {
        return Dig.find(Dig.annotations(cm.findAttribute(Attributes.runtimeInvisibleAnnotations()),
                cm.findAttribute(Attributes.runtimeVisibleAnnotations())), MIXIN + "Mixin;") != null;
    }

    /**
     * An inner class of a class mixin (an anonymous iterator, say), since 1.40: its outer object is the
     * game's object now, the graft's type, as Mixin retargets a mixin's inner classes to its target. So
     * where it names the mixin's type, it names the graft's; the graft's code makes it with itself. What
     * it reaches of the mixin's instance members (its {@code this$0}'s fields or methods) it reaches
     * through the graft (since 1.46): a field by its limb or its accessors, a method by the graft's.
     * A write of a {@code @Shadow} field the mixin itself never writes isn't done yet (no setter limb).
     */
    private void inner(String entry, ClassModel cm, String m) {
        String l = "L" + m + ";";
        boolean names = cm.methods().stream().anyMatch(x -> x.methodType().stringValue().contains(l))
                || cm.fields().stream().anyMatch(x -> x.fieldType().stringValue().contains(l));
        if (!names) {
            return;
        }
        String self = cm.thisClass().asInternalName();
        String g = soleGraft.get(m);
        if (g == null) {
            String text = dots(self) + ", an inner class of " + dots(m) + ", takes the mixin's object, and the mixin has several targets: not yet";
            problems.add(text);
            located.add(new Problem(m, text));
            return;
        }
        String gl = "L" + g + ";";
        ClassDesc gd = ClassDesc.ofInternalName(g);
        Map<String, String[]> members = graftMembers.getOrDefault(m, Map.of());
        java.util.function.UnaryOperator<String> d = x -> x.replace(l, gl);
        List<String> wrong = new ArrayList<>();
        byte[] out = cf.transformClass(cm, (cb, e) -> {
            switch (e) {
                case MethodModel mm -> cb.withMethod(mm.methodName().stringValue(), MethodTypeDesc.ofDescriptor(d.apply(mm.methodType().stringValue())),
                        mm.flags().flagsMask(), mb -> mm.forEach(me -> {
                            if (me instanceof CodeModel code) {
                                mb.transformCode(code, (b, ce) -> {
                                    // the mixin's instance members, through its outer object: the graft's (since 1.46), as
                                    // Mixin's copy of the inner class reaches the target's merged members
                                    String[] to = switch (ce) {
                                        case InvokeInstruction ii when ii.owner().asInternalName().equals(m) && ii.opcode() != Opcode.INVOKESTATIC
                                                && !ii.name().equalsString("<init>") -> members.get("call:" + ii.name() + ii.type());
                                        case FieldInstruction fi when fi.owner().asInternalName().equals(m) && fi.opcode() == Opcode.GETFIELD ->
                                                members.get("get:" + fi.name());
                                        case FieldInstruction fi when fi.owner().asInternalName().equals(m) && fi.opcode() == Opcode.PUTFIELD ->
                                                members.get("put:" + fi.name());
                                        default -> null;
                                    };
                                    if (to != null) {
                                        b.invokeinterface(gd, to[0], MethodTypeDesc.ofDescriptor(to[1]));
                                        return;
                                    }
                                    switch (ce) {
                                        case InvokeInstruction ii when ii.owner().asInternalName().equals(m) && ii.opcode() != Opcode.INVOKESTATIC ->
                                                wrong.add(dots(self) + ", an inner class of " + dots(m) + ", calls the mixin's " + ii.name() + ": not yet");
                                        case FieldInstruction fi when fi.owner().asInternalName().equals(m)
                                                && fi.opcode() != Opcode.GETSTATIC && fi.opcode() != Opcode.PUTSTATIC ->
                                                wrong.add(dots(self) + ", an inner class of " + dots(m) + ", reaches the mixin's " + fi.name() + ": not yet");
                                        default -> { }
                                    }
                                    switch (ce) {
                                        case InvokeInstruction ii when ii.type().stringValue().contains(l) ->
                                                b.invoke(ii.opcode(), ii.owner().asSymbol(), ii.name().stringValue(),
                                                        MethodTypeDesc.ofDescriptor(d.apply(ii.type().stringValue())), ii.isInterface());
                                        case FieldInstruction fi when fi.type().stringValue().contains(l) ->
                                                b.fieldAccess(fi.opcode(), fi.owner().asSymbol(), fi.name().stringValue(),
                                                        ClassDesc.ofDescriptor(d.apply(fi.type().stringValue())));
                                        case TypeCheckInstruction tc when tc.type().asInternalName().equals(m) ->
                                                b.with(TypeCheckInstruction.of(tc.opcode(), ClassDesc.ofInternalName(g)));
                                        case LocalVariable lv when lv.type().stringValue().contains(l) ->
                                                b.localVariable(lv.slot(), lv.name().stringValue(), ClassDesc.ofDescriptor(d.apply(lv.type().stringValue())),
                                                        lv.startScope(), lv.endScope());
                                        case LocalVariableType lvt -> { }
                                        default -> b.with(ce);
                                    }
                                });
                            } else if (!(me instanceof SignatureAttribute)) {
                                mb.with(me);
                            }
                        }));
                case FieldModel f when f.fieldType().stringValue().contains(l) ->
                        cb.withField(f.fieldName().stringValue(), ClassDesc.ofDescriptor(d.apply(f.fieldType().stringValue())), f.flags().flagsMask());
                default -> cb.with(e);
            }
        });
        if (!wrong.isEmpty()) {
            wrong.stream().distinct().forEach(w -> {
                problems.add(w);
                located.add(new Problem(m, w));
            });
            return;
        }
        classes.put(entry, out);
    }
}
