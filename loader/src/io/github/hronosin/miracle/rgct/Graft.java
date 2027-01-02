package io.github.hronosin.miracle.rgct;

import io.github.hronosin.miracle.Log;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.AccessFlags;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attributes;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.FieldModel;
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
 * <p>A method marked {@link Limb} (since 1.15) makes no field: it reaches for a field or a method
 * the class already has, private ones included. One the class doesn't have is a dead limb: warned
 * about when the class loads, and it throws if called.
 *
 * <p>Read from the interface's bytes, not by reflection: reflection would load the game classes
 * its methods name, and in {@code transform()} that's too early.
 */
final class Graft {

    /**
     * One field: its name (the accessors' name), its type, and which of the two accessors there are.
     * A limb's field is the class's own {@code member} of {@code owner} (dotted); a limb's method
     * has {@code method} set and its whole descriptor as {@code descriptor}.
     */
    record Slot(String name, String descriptor, boolean getter, boolean setter, String owner, String member,
                boolean method, String egg, boolean henshin, String nomen, boolean up) {
        Slot(String name, String descriptor, boolean getter, boolean setter) {
            this(name, descriptor, getter, setter, null, null, false, null, false, null, false);
        }

        Slot(String name, String descriptor, boolean getter, boolean setter, String owner, String member, boolean method) {
            this(name, descriptor, getter, setter, owner, member, method, null, false, null, false);
        }

        /** A super limb ({@link Limb#superMethod}): the superclasses' method, past the class's own. */
        Slot withUp() {
            return new Slot(name, descriptor, getter, setter, owner, member, method, egg, henshin, nomen, true);
        }

        /** Where it starts ({@link AbOvo}): the default method's name, else null. */
        Slot withEgg(String egg) {
            return new Slot(name, descriptor, getter, setter, owner, member, method, egg, henshin, nomen, up);
        }

        /** A limb's setter of a final field that transforms ({@link Henshin}). */
        Slot withHenshin() {
            return new Slot(name, descriptor, getter, setter, owner, member, method, egg, true, nomen, up);
        }

        /** The field's own name in the class ({@link Nomen}), else null: it's named as its accessors. */
        Slot withNomen(String nomen) {
            return new Slot(name, descriptor, getter, setter, owner, member, method, egg, henshin, nomen, up);
        }

        boolean isLimb() {
            return member != null;
        }

        @Override
        public String toString() {
            if (method) {
                return (up ? "super limb " : "limb ") + member + descriptor;
            }
            String type = ClassDesc.ofDescriptor(descriptor).displayName();
            return isLimb() ? "limb " + member + " " + type + (henshin ? " (henshin!)" : "")
                    : name.substring(name.indexOf('$') + 1) + " " + type + (egg != null ? " (ab ovo)" : "")
                    + (nomen != null ? " (nomen " + nomen + ")" : "");
        }
    }

    /**
     * A graft as registered: whose, which interface, its fields, and its default methods (name +
     * descriptor). {@code required}: abstract methods of the interfaces the graft extends, which its
     * defaults or the class implement (only as it is, for translators: {@link #read(String, Class, boolean)}).
     * {@code owned}: the defaults marked {@link Own}, which the class makes its own methods (as it is only).
     */
    record Patch(String modId, String iface, List<Slot> slots, Set<String> defaults, Set<String> required, Set<String> owned) {
        Patch(String modId, String iface, List<Slot> slots, Set<String> defaults) {
            this(modId, iface, slots, defaults, Set.of(), Set.of());
        }

        String simpleName() {
            return iface.substring(iface.lastIndexOf('/') + 1).replace('$', '.');
        }

        String what() {
            List<String> parts = new ArrayList<>(slots.stream().map(Slot::toString).toList());
            owned.stream().sorted().forEach(o -> parts.add("own " + o));
            return simpleName() + (parts.isEmpty() ? "" : ": " + String.join(", ", parts));
        }

        long fields() {
            return slots.stream().filter(x -> !x.isLimb()).count();
        }

        long limbs() {
            return slots.stream().filter(Slot::isLimb).count();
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
        return read(modId, iface, true);
    }

    /**
     * {@code strict}: every abstract method named after the mod, and no other interfaces extended.
     * Not strict, for a translated mod (OPWGB): its names are its own, and the mod's code calls them
     * by those; it may extend interfaces whose abstract methods its defaults or the class implement.
     */
    static Patch read(String modId, Class<?> iface, boolean strict) {
        if (iface == null) {
            throw new IllegalArgumentException("graft: the interface is null");
        }
        return read(modId, iface.getName(), iface.getClassLoader(), strict);
    }

    /**
     * {@link #read(String, Class, boolean)} by name, from {@code cl}'s class files, loading no class
     * (since 1.29.1): a graft extending a game interface loads it with its class, and a game class
     * loaded while mods transform is one their patches miss.
     */
    static Patch read(String modId, String iface, ClassLoader cl, boolean strict) {
        String who = "mod '" + modId + "', graft " + iface;
        String res = iface.replace('.', '/') + ".class";
        byte[] bytes;
        try (InputStream in = cl == null ? null : cl.getResourceAsStream(res)) {
            if (in == null) {
                throw new IllegalArgumentException(who + ": can't read its class file");
            }
            bytes = in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalArgumentException(who + ": can't read its class file: " + e, e);
        }
        ClassModel m = ClassFile.of().parse(bytes);
        if (!m.flags().has(AccessFlag.INTERFACE) || m.flags().has(AccessFlag.ANNOTATION)) {
            throw new IllegalArgumentException(who + ": a graft is an interface, and this isn't one");
        }
        if (!m.flags().has(AccessFlag.PUBLIC)) {
            throw new IllegalArgumentException(who + ": a graft has to be public (the game's classes live in other packages)");
        }
        Set<String> required = new LinkedHashSet<>();
        if (!strict) {
            Set<String> inherited = new java.util.HashSet<>();
            required(m, cl, iface, required, inherited, new java.util.HashSet<>());
            // a default an interface on the way up gives (Architectury's InjectedBlockExtension.arch$holder, over
            // InjectedRegistryEntryExtension's abstract one): the object has it, nothing left to ask (since 1.55)
            required.removeAll(inherited);
        } else if (!m.interfaces().isEmpty()) {
            throw new IllegalArgumentException(who + ": a graft can't extend other interfaces (" + String.join(", ",
                    m.interfaces().stream().map(i -> i.asInternalName().replace('/', '.')).toList())
                    + "): their methods wouldn't be there. Put what you need in the graft itself.");
        }
        String prefix = prefix(modId);
        Map<String, String> getters = new LinkedHashMap<>();
        Map<String, String> setters = new LinkedHashMap<>();
        Map<String, String> limbFields = new LinkedHashMap<>();     // accessor name -> "Owner#field"
        List<Slot> limbMethods = new ArrayList<>();
        Set<String> defaults = new LinkedHashSet<>();
        Set<String> owned = new LinkedHashSet<>();                  // defaults that become the class's own (@Own)
        Map<String, String> eggs = new LinkedHashMap<>();           // field's accessor name -> the egg: "name()T"
        Set<String> henshin = new LinkedHashSet<>();                // accessor names whose setter transforms its field
        Map<String, String> nomina = new LinkedHashMap<>();         // accessor name -> the field's own name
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
                if (has(mm, OWN)) {
                    if (strict) {
                        throw new IllegalArgumentException(who + ": " + name + desc + " says @Own, which is for a translated mod's"
                                + " graft (graftAsIs): a mod's own graft's default methods are the interface's");
                    }
                    owned.add(name + desc);
                }
                String egg = value(mm, ABOVO, "value");
                if (egg != null) {
                    if (type.parameterCount() != 0 || type.returnType().equals(ConstantDescs.CD_void)) {
                        throw new IllegalArgumentException(who + ": " + name + desc + " is an egg (@AbOvo): it takes nothing"
                                + " and returns where the field starts");
                    }
                    if (eggs.put(egg, name + desc) != null) {
                        throw new IllegalArgumentException(who + ": " + egg + " has two eggs (@AbOvo): one field, one start");
                    }
                }
                continue;
            }
            if (has(mm, HENSHIN)) {
                henshin.add(name);
            }
            String nomen = value(mm, NOMEN, "value");
            if (nomen != null) {
                if (!nomen.matches("[\\p{L}_$][\\p{L}\\p{N}_$]*")) {
                    throw new IllegalArgumentException(who + ": " + name + desc + " names its field '" + nomen
                            + "' (@Nomen), which isn't a field's name");
                }
                if (strict && !nomen.startsWith(prefix)) {
                    throw new IllegalArgumentException(who + ": " + name + desc + " names its field " + nomen + " (@Nomen):"
                            + " it has to be named " + prefix + "<something> too, so it can't meet another mod's or the game's");
                }
                String before = nomina.put(name, nomen);
                if (before != null && !before.equals(nomen)) {
                    throw new IllegalArgumentException(who + ": " + name + "'s getter and setter name its field twice (@Nomen "
                            + before + ", " + nomen + "): one field, one name");
                }
            }
            if (strict && (!name.startsWith(prefix) || name.length() == prefix.length())) {
                throw new IllegalArgumentException(who + ": " + name + desc + " has to be named " + prefix
                        + "<something>, so it can't meet another mod's or the game's");
            }
            String[] limb = limb(mm, who + ": " + name + desc);
            if (limb != null && (limb[0].equals("method") || limb[0].equals("super"))) {
                int hash = limb[1].indexOf('#');
                Slot slot = new Slot(name, desc, false, false, limb[1].substring(0, hash), limb[1].substring(hash + 1), true);
                limbMethods.add(limb[0].equals("super") ? slot.withUp() : slot);
                continue;
            }
            if (limb != null) {
                String before = limbFields.put(name, limb[1]);
                if (before != null && !before.equals(limb[1])) {
                    throw new IllegalArgumentException(who + ": " + name + "'s getter and setter reach for two fields ("
                            + before + ", " + limb[1] + "): one name, one field");
                }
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
            String limb = limbFields.get(n);
            if (limb != null && !allLimbs(m, n)) {
                throw new IllegalArgumentException(who + ": " + n + " is a limb in one accessor and a field in the other");
            }
            int hash = limb == null ? -1 : limb.indexOf('#');
            slots.add(limb == null ? new Slot(n, g != null ? g : s, g != null, s != null)
                    : new Slot(n, g != null ? g : s, g != null, s != null, limb.substring(0, hash), limb.substring(hash + 1), false));
        }
        slots.addAll(limbMethods);
        for (Map.Entry<String, String> e : eggs.entrySet()) {
            int at = -1;
            for (int i = 0; i < slots.size(); i++) {
                if (slots.get(i).name().equals(e.getKey()) && !slots.get(i).method()) {
                    at = i;
                }
            }
            if (at < 0 || slots.get(at).isLimb()) {
                throw new IllegalArgumentException(who + ": the egg " + e.getValue() + " (@AbOvo) is for " + e.getKey()
                        + (at < 0 ? ", which isn't a field of the graft" : ", a limb: the class's own field already starts somewhere"));
            }
            Slot slot = slots.get(at);
            String egg = e.getValue();
            if (!egg.endsWith(")" + slot.descriptor())) {
                throw new IllegalArgumentException(who + ": the egg " + egg + " (@AbOvo) returns "
                        + ClassDesc.ofDescriptor(egg.substring(egg.indexOf(')') + 1)).displayName() + ", but " + e.getKey()
                        + " is " + ClassDesc.ofDescriptor(slot.descriptor()).displayName());
            }
            slots.set(at, slot.withEgg(egg.substring(0, egg.indexOf('('))));
        }
        for (Map.Entry<String, String> e : nomina.entrySet()) {
            for (int i = 0; i < slots.size(); i++) {
                Slot slot = slots.get(i);
                if (slot.name().equals(e.getKey()) && !slot.method()) {
                    if (slot.isLimb()) {
                        throw new IllegalArgumentException(who + ": " + e.getKey() + " is a limb, and names a field (@Nomen):"
                                + " a limb's field is the class's own, already named");
                    }
                    slots.set(i, slot.withNomen(e.getValue()));
                }
            }
        }
        for (String n : henshin) {
            int at = -1;
            for (int i = 0; i < slots.size(); i++) {
                if (slots.get(i).name().equals(n) && slots.get(i).isLimb() && !slots.get(i).method() && slots.get(i).setter()) {
                    at = i;
                }
            }
            if (at < 0) {
                throw new IllegalArgumentException(who + ": " + n + " says henshin (@Henshin), but only a limb's setter of a"
                        + " field can transform it");
            }
            slots.set(at, slots.get(at).withHenshin());
        }
        required.removeAll(defaults);
        required.removeAll(leftAbstract(m));        // the mixin left them to nobody: Mixin says nothing (since 1.44)
        return new Patch(modId, m.thisClass().asInternalName(), List.copyOf(slots), Set.copyOf(defaults), Set.copyOf(required),
                Set.copyOf(owned));
    }

    /**
     * The abstract methods ({@code name + descriptor}) of every interface {@code iface} extends, however far up,
     * into {@code out}; their default methods into {@code defaults}.
     */
    private static void required(ClassModel iface, ClassLoader cl, String name, Set<String> out, Set<String> defaults, Set<String> seen) {
        for (var e : iface.interfaces()) {
            String sup = e.asInternalName();
            if (!seen.add(sup)) {
                continue;
            }
            ClassLoader from = cl != null ? cl : ClassLoader.getPlatformClassLoader();
            try (InputStream in = from.getResourceAsStream(sup + ".class")) {
                if (in != null) {
                    ClassModel s = ClassFile.of().parse(in.readAllBytes());
                    for (MethodModel mm : s.methods()) {
                        if (mm.flags().has(AccessFlag.ABSTRACT)) {
                            out.add(mm.methodName().stringValue() + mm.methodType().stringValue());
                        } else if (!mm.flags().has(AccessFlag.STATIC) && !mm.flags().has(AccessFlag.PRIVATE)
                                && !mm.methodName().equalsString("<clinit>")) {
                            defaults.add(mm.methodName().stringValue() + mm.methodType().stringValue());
                        }
                    }
                    required(s, cl, name, out, defaults, seen);
                }
            } catch (IOException ex) {
                throw new IllegalArgumentException("graft " + name + ": can't read " + sup.replace('/', '.') + ": " + ex, ex);
            }
        }
    }

    /** {@code {"field"|"method", "Owner#member"}} for a method marked {@link Limb}, else null. */
    private static String[] limb(MethodModel mm, String who) {
        var attr = mm.findAttribute(Attributes.runtimeVisibleAnnotations());
        if (attr.isEmpty()) {
            return null;
        }
        for (Annotation a : attr.get().annotations()) {
            if (!a.className().equalsString(LIMB)) {
                continue;
            }
            String field = "";
            String method = "";
            String up = "";
            for (AnnotationElement e : a.elements()) {
                if (e.value() instanceof AnnotationValue.OfString v) {
                    if (e.name().equalsString("field")) {
                        field = v.stringValue();
                    } else if (e.name().equalsString("method")) {
                        method = v.stringValue();
                    } else if (e.name().equalsString("superMethod")) {
                        up = v.stringValue();
                    }
                }
            }
            if ((field.isEmpty() ? 0 : 1) + (method.isEmpty() ? 0 : 1) + (up.isEmpty() ? 0 : 1) != 1) {
                throw new IllegalArgumentException(who + ": a limb reaches for a field, a method or a super method: say which, once");
            }
            String what = !field.isEmpty() ? field : !method.isEmpty() ? method : up;
            int hash = what.indexOf('#');
            if (hash <= 0 || hash == what.length() - 1 || what.indexOf('#', hash + 1) >= 0 || what.contains("(")) {
                throw new IllegalArgumentException(who + ": a limb is \"<class>#<member>\", like"
                        + " \"net.minecraft.world.entity.LivingEntity#noJumpDelay\", not \"" + what + "\"");
            }
            return new String[] {!field.isEmpty() ? "field" : !method.isEmpty() ? "method" : "super", what};
        }
        return null;
    }

    /** Every accessor named {@code name} is marked a limb (a getter could be, and its setter not). */
    private static boolean allLimbs(ClassModel m, String name) {
        for (MethodModel mm : m.methods()) {
            if (mm.methodName().equalsString(name) && limb(mm, name) == null) {
                return false;
            }
        }
        return true;
    }

    private static final String LIMB = "L" + Limb.class.getName().replace('.', '/') + ";";
    private static final String ABOVO = "L" + AbOvo.class.getName().replace('.', '/') + ";";
    private static final String HENSHIN = "L" + Henshin.class.getName().replace('.', '/') + ";";
    private static final String NOMEN = "L" + Nomen.class.getName().replace('.', '/') + ";";
    private static final String OWN = "L" + Own.class.getName().replace('.', '/') + ";";

    private static final String LEFT_ABSTRACT = "L" + LeftAbstract.class.getName().replace('.', '/') + ";";

    /** What a translated mod's graft says its mixin left abstract ({@link LeftAbstract}), name + descriptor. */
    private static Set<String> leftAbstract(ClassModel m) {
        Set<String> out = new LinkedHashSet<>();
        m.findAttribute(Attributes.runtimeVisibleAnnotations()).ifPresent(a -> a.annotations().stream()
                .filter(x -> x.className().equalsString(LEFT_ABSTRACT))
                .flatMap(x -> x.elements().stream())
                .filter(e -> e.name().equalsString("value") && e.value() instanceof AnnotationValue.OfArray)
                .flatMap(e -> ((AnnotationValue.OfArray) e.value()).values().stream())
                .filter(v -> v instanceof AnnotationValue.OfString)
                .forEach(v -> out.add(((AnnotationValue.OfString) v).stringValue())));
        return out;
    }

    private static java.util.Optional<Annotation> annotation(MethodModel mm, String type) {
        return mm.findAttribute(Attributes.runtimeVisibleAnnotations()).flatMap(a -> a.annotations().stream()
                .filter(x -> x.className().equalsString(type)).findFirst());
    }

    private static boolean has(MethodModel mm, String type) {
        return annotation(mm, type).isPresent();
    }

    /** A string element of an annotation, or null without the annotation. */
    private static String value(MethodModel mm, String type, String element) {
        return annotation(mm, type).map(a -> a.elements().stream()
                .filter(e -> e.name().equalsString(element) && e.value() instanceof AnnotationValue.OfString)
                .map(e -> ((AnnotationValue.OfString) e.value()).stringValue()).findFirst().orElse("")).orElse(null);
    }

    /** The class transform that grafts {@code grafts} onto {@code className}. */
    static ClassTransform apply(String className, List<Patch> grafts) {
        ClassDesc self = ClassDesc.of(className);
        return ClassTransform.ofStateful(() -> new ClassTransform() {
            boolean interfacesSeen;
            boolean checked;
            boolean onInterface;
            ClassDesc parent = ConstantDescs.CD_Object;   // the superclass: where a super limb's call starts
            final Map<String, AccessFlags> fields = new LinkedHashMap<>();    // "name:desc" -> flags, for limbs
            final Map<String, AccessFlags> methods = new LinkedHashMap<>();   // "name(desc)" -> flags
            final java.util.Set<String> answered = new java.util.HashSet<>();  // limbs the class already has, as itself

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
                if (element instanceof java.lang.classfile.Superclass sc) {
                    parent = sc.superclassEntry().asSymbol();
                }
                if (element instanceof AccessFlags flags && !checked) {
                    checked = true;
                    if (flags.has(AccessFlag.INTERFACE)) {
                        // onto an interface (since 1.29.1): one with default methods only, the graft its superinterface;
                        // and limbs to its methods (since 1.40), which an interface's default methods can call
                        onInterface = true;
                        for (Patch g : grafts) {
                            if (g.slots().stream().anyMatch(x -> !x.method() || x.up())) {
                                throw new IllegalStateException("RGCT: " + g.modId() + " grafts onto " + className
                                        + ", an interface: a graft onto an interface has default methods and limbs to its methods"
                                        + " only, no fields");
                            }
                        }
                    }
                }
                if (element instanceof FieldModel fm) {
                    String key = fm.fieldName().stringValue() + ":" + fm.fieldType().stringValue();
                    fields.put(key, fm.flags());
                    if (fm.flags().has(AccessFlag.FINAL) && transforms(key)) {
                        // Henshin: the same field, without final
                        builder.withField(fm.fieldName(), fm.fieldType(), fb -> {
                            for (var fe : fm) {
                                if (fe instanceof AccessFlags af) {
                                    fb.withFlags(af.flagsMask() & ~ClassFile.ACC_FINAL);
                                } else {
                                    fb.with(fe);
                                }
                            }
                        });
                        return;
                    }
                }
                if (element instanceof MethodModel mm) {
                    String sig = mm.methodName().stringValue() + mm.methodType().stringValue();
                    methods.put(sig, mm.flags());
                    boolean own = !mm.flags().has(AccessFlag.STATIC) && !mm.flags().has(AccessFlag.ABSTRACT);
                    for (Patch g : grafts) {
                        for (Slot s : g.slots()) {
                            if (s.method() ? sig.equals(s.name() + s.descriptor())
                                    : sig.equals(s.name() + "()" + s.descriptor()) || sig.equals(s.name() + "(" + s.descriptor() + ")V")) {
                                if (s.isLimb() && !s.method() && mm.flags().has(AccessFlag.PUBLIC) && own) {
                                    // a field's limb named like the class's own public method (an accessor getXSize,
                                    // and the class's getXSize): the class answers it itself, as under Mixin
                                    answered.add(sig);
                                    continue;
                                }
                                if (s.isLimb() && !s.method() && own) {
                                    // a field's limb named like the class's own method that isn't public (since 1.43): Mixin
                                    // merges its accessor over the method (MixinApplicatorStandard.mergeMethod); so does
                                    // the limb, the class's own left out
                                    return;
                                }
                                if (s.method() && !s.up() && own) {
                                    // a method's limb (an invoker) named like the class's own method, private (since
                                    // 1.44) or public (since 1.46): Mixin merges the invoker over the method, the class's
                                    // own left out (MixinApplicatorStandard.mergeMethod); what calls the method calls the limb
                                    Log.warn("RGCT: " + g.modId() + "'s graft " + g.simpleName() + " on " + className + " has a limb "
                                            + s.name() + s.descriptor() + " named like the class's own method: it takes its place, as"
                                            + " Mixin merges an invoker over it" + (s.member().equals(s.name())
                                            ? ", and calls itself (a StackOverflowError when called, as under Mixin)." : "."));
                                    return;
                                }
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
                for (Patch g : onInterface ? List.<Patch>of() : grafts) {
                    for (String r : g.required()) {
                        if (!methods.containsKey(r)) {
                            Log.warn("RGCT: " + g.modId() + "'s graft " + g.simpleName() + " on " + className + " needs " + r
                                    + " from an interface it extends, and neither it nor the class has it (unless inherited):"
                                    + " calling it would fail.");
                        }
                    }
                }
                if (!interfacesSeen) {
                    List<ClassDesc> all = new ArrayList<>();
                    for (Patch g : grafts) {
                        all.add(ClassDesc.ofInternalName(g.iface()));
                    }
                    builder.withInterfaceSymbols(all);
                }
                if (!onInterface) {
                    owned(builder);
                }
                // the names fields take: the class's own, then every graft field's accessors' name
                java.util.Set<String> taken = new java.util.HashSet<>();
                fields.keySet().forEach(k -> taken.add(k.substring(0, k.indexOf(':'))));
                for (Patch g : grafts) {
                    for (Slot s : g.slots()) {
                        if (!s.method() && !s.isLimb()) {
                            taken.add(s.name());
                        }
                    }
                }
                java.util.Set<Slot> limbs = new java.util.HashSet<>();     // one limb in two grafts: made once (since 1.40)
                for (Patch g : grafts) {
                    for (Slot s : g.slots()) {
                        if ((s.method() || s.isLimb()) && !limbs.add(s)) {
                            continue;
                        }
                        if (s.method()) {
                            limbMethod(builder, g, s);
                            continue;
                        }
                        if (s.isLimb()) {
                            limbField(builder, g, s);
                            continue;
                        }
                        ClassDesc type = ClassDesc.ofDescriptor(s.descriptor());
                        TypeKind kind = TypeKind.from(type);
                        String own = s.name();
                        if (s.nomen() != null && !s.nomen().equals(s.name())) {
                            if (taken.add(s.nomen()) && !taken.contains(s.nomen() + "$hatched")) {
                                own = s.nomen();
                            } else {
                                Log.warn("RGCT: " + g.modId() + "'s graft " + g.simpleName() + " names its field " + s.nomen()
                                        + " on " + className + ", which already has one of that name: it's " + s.name() + " instead.");
                            }
                        }
                        String field = own;
                        // a named field is there to be found by reflection, and reached: public, as a mod's mixin field mostly is
                        builder.withField(field, type, (field.equals(s.name()) ? ClassFile.ACC_PRIVATE : ClassFile.ACC_PUBLIC)
                                | ClassFile.ACC_SYNTHETIC);
                        String hatched = field + "$hatched";     // ab ovo: whether the egg has hatched, or the field was sown
                        if (s.egg() != null) {
                            builder.withField(hatched, ConstantDescs.CD_boolean, ClassFile.ACC_PRIVATE | ClassFile.ACC_SYNTHETIC);
                        }
                        ClassDesc iface = ClassDesc.ofInternalName(g.iface());
                        if (s.getter()) {
                            builder.withMethodBody(s.name(), MethodTypeDesc.of(type), ClassFile.ACC_PUBLIC, cb -> {
                                if (s.egg() != null) {
                                    java.lang.classfile.Label ready = cb.newLabel();
                                    cb.aload(0).getfield(self, hatched, ConstantDescs.CD_boolean).ifne(ready);
                                    cb.aload(0).iconst_1().putfield(self, hatched, ConstantDescs.CD_boolean);
                                    cb.aload(0).aload(0).invokeinterface(iface, s.egg(), MethodTypeDesc.of(type))
                                            .putfield(self, field, type);
                                    cb.labelBinding(ready);
                                }
                                cb.aload(0).getfield(self, field, type).return_(kind);
                            });
                        }
                        if (s.setter()) {
                            builder.withMethodBody(s.name(), MethodTypeDesc.of(ConstantDescs.CD_void, type), ClassFile.ACC_PUBLIC, cb -> {
                                if (s.egg() != null) {
                                    cb.aload(0).iconst_1().putfield(self, hatched, ConstantDescs.CD_boolean);
                                }
                                cb.aload(0).loadLocal(kind, 1).putfield(self, field, type).return_();
                            });
                        }
                    }
                }
            }

            /**
             * The defaults marked {@link Own}: each the class's own method, calling the graft's
             * ({@code Graft.super.name(...)}), as Mixin merges a mixin's method into the class. It
             * overrides a superclass's, and beats every interface's default of the name; a subclass's
             * still overrides it. The class's own declaration, if it has one, stays (it's the class's).
             */
            private void owned(ClassBuilder builder) {
                Map<String, Patch> whose = new LinkedHashMap<>();
                for (Patch g : grafts) {
                    for (String sig : g.owned()) {
                        if (methods.containsKey(sig)) {
                            continue;
                        }
                        Patch before = whose.put(sig, g);
                        if (before != null) {
                            Log.warn("RGCT: " + before.modId() + "'s graft " + before.simpleName() + " and " + g.modId() + "'s "
                                    + g.simpleName() + " both make " + sig + " " + className + "'s own: the later one's is,"
                                    + " as the later mixin's is under Mixin.");
                        }
                    }
                }
                whose.forEach((sig, g) -> {
                    String name = sig.substring(0, sig.indexOf('('));
                    MethodTypeDesc type = MethodTypeDesc.ofDescriptor(sig.substring(sig.indexOf('(')));
                    ClassDesc iface = ClassDesc.ofInternalName(g.iface());
                    builder.withMethodBody(name, type, ClassFile.ACC_PUBLIC, cb -> {
                        cb.aload(0);
                        int slot = 1;
                        for (ClassDesc p : type.parameterList()) {
                            TypeKind k = TypeKind.from(p);
                            cb.loadLocal(k, slot);
                            slot += k.slotSize();
                        }
                        cb.invokespecial(iface, name, type, true);
                        cb.return_(TypeKind.from(type.returnType()));
                    });
                });
            }

            /** Whether a limb's setter with {@link Henshin} reaches for this field ({@code name:desc}): it loses final. */
            private boolean transforms(String key) {
                for (Patch g : grafts) {
                    for (Slot s : g.slots()) {
                        if (s.henshin() && key.equals(s.member() + ":" + s.descriptor())) {
                            return true;
                        }
                    }
                }
                return false;
            }

            /** A limb's getter and setter: the class's own field, read and written. */
            private void limbField(ClassBuilder builder, Patch g, Slot s) {
                ClassDesc type = ClassDesc.ofDescriptor(s.descriptor());
                TypeKind kind = TypeKind.from(type);
                AccessFlags f = fields.get(s.member() + ":" + s.descriptor());
                String dead = null;
                if (f == null) {
                    String other = fields.keySet().stream().filter(k -> k.startsWith(s.member() + ":")).findFirst().orElse(null);
                    dead = other == null ? "the class has no such field"
                            : "the field is " + ClassDesc.ofDescriptor(other.substring(other.indexOf(':') + 1)).displayName()
                            + ", not " + type.displayName();
                }
                boolean isStatic = f != null && f.has(AccessFlag.STATIC);
                String why = dead;
                if (s.getter() && !answered.contains(s.name() + "()" + s.descriptor())) {
                    builder.withMethodBody(s.name(), MethodTypeDesc.of(type), ClassFile.ACC_PUBLIC, cb -> {
                        if (why != null) {
                            die(cb, NO_FIELD, g, s, why);
                        } else if (isStatic) {
                            cb.getstatic(self, s.member(), type).return_(kind);
                        } else {
                            cb.aload(0).getfield(self, s.member(), type).return_(kind);
                        }
                    });
                }
                if (s.setter() && !answered.contains(s.name() + "(" + s.descriptor() + ")V")) {
                    String setWhy = why != null ? why : f.has(AccessFlag.FINAL) && !s.henshin()
                            ? "the field is final: a limb reads it, not sets it (unless it says @Henshin)" : null;
                    if (setWhy != null && why == null) {
                        warn(g, s, setWhy, false);
                    }
                    builder.withMethodBody(s.name(), MethodTypeDesc.of(ConstantDescs.CD_void, type), ClassFile.ACC_PUBLIC, cb -> {
                        if (setWhy != null) {
                            die(cb, NO_FIELD, g, s, setWhy);
                        } else if (isStatic) {
                            cb.loadLocal(kind, 1).putstatic(self, s.member(), type).return_();
                        } else {
                            cb.aload(0).loadLocal(kind, 1).putfield(self, s.member(), type).return_();
                        }
                    });
                }
                if (why != null) {
                    warn(g, s, why, true);
                }
            }

            /** A limb's call: the class's own method, as the class would call it. */
            private void limbMethod(ClassBuilder builder, Patch g, Slot s) {
                if (answered.contains(s.name() + s.descriptor())) {
                    return;
                }
                MethodTypeDesc type = MethodTypeDesc.ofDescriptor(s.descriptor());
                if (s.up()) {
                    // super.member(...) as the class would write it: past its own override, from its superclass up
                    ClassDesc from = parent;
                    builder.withMethodBody(s.name(), type, ClassFile.ACC_PUBLIC, cb -> {
                        cb.aload(0);
                        int slot = 1;
                        for (ClassDesc p : type.parameterList()) {
                            TypeKind k = TypeKind.from(p);
                            cb.loadLocal(k, slot);
                            slot += k.slotSize();
                        }
                        cb.invokespecial(from, s.member(), type);
                        cb.return_(TypeKind.from(type.returnType()));
                    });
                    return;
                }
                AccessFlags f = methods.get(s.member() + s.descriptor());
                String why = f == null ? (methods.keySet().stream().anyMatch(k -> k.startsWith(s.member() + "("))
                        ? "its " + s.member() + " takes or returns something else"
                        : "the class has no such method") : null;
                if (why != null) {
                    warn(g, s, why, true);
                }
                builder.withMethodBody(s.name(), type, ClassFile.ACC_PUBLIC, cb -> {
                    if (why != null) {
                        die(cb, NO_METHOD, g, s, why);
                        return;
                    }
                    boolean isStatic = f.has(AccessFlag.STATIC);
                    if (!isStatic) {
                        cb.aload(0);
                    }
                    int slot = 1;
                    for (ClassDesc p : type.parameterList()) {
                        TypeKind k = TypeKind.from(p);
                        cb.loadLocal(k, slot);
                        slot += k.slotSize();
                    }
                    if (isStatic) {
                        cb.invoke(java.lang.classfile.Opcode.INVOKESTATIC, self, s.member(), type, onInterface);
                    } else if (onInterface) {
                        // the interface's own method, private ones too: from within it, an interface call
                        cb.invoke(java.lang.classfile.Opcode.INVOKEINTERFACE, self, s.member(), type, true);
                    } else if (f.has(AccessFlag.PRIVATE)) {
                        cb.invokespecial(self, s.member(), type);
                    } else {
                        cb.invokevirtual(self, s.member(), type);
                    }
                    cb.return_(TypeKind.from(type.returnType()));
                });
            }

            private void warn(Patch g, Slot s, String why, boolean version) {
                Log.warn("RGCT: " + g.modId() + "'s limb " + g.simpleName() + "." + s.name() + " reaches for "
                        + className + "#" + s.member() + (s.method() ? s.descriptor() : "") + ", but " + why
                        + ". A dead limb: it throws if pulled." + (version ? " Wrong game version?" : ""));
            }

            private void die(CodeBuilder cb, ClassDesc error, Patch g, Slot s, String why) {
                cb.new_(error).dup()
                        .loadConstant(g.modId() + "'s limb " + g.simpleName() + "." + s.name() + " is dead: " + className + "#"
                                + s.member() + (s.method() ? s.descriptor() : "") + ": " + why)
                        .invokespecial(error, "<init>", MethodTypeDesc.of(ConstantDescs.CD_void, ConstantDescs.CD_String))
                        .athrow();
            }
        });
    }

    private static final ClassDesc NO_FIELD = ClassDesc.of("java.lang.NoSuchFieldError");
    private static final ClassDesc NO_METHOD = ClassDesc.of("java.lang.NoSuchMethodError");
}
