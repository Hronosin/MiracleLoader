package io.github.hronosin.miracle.rgct;

import io.github.hronosin.miracle.Log;

import java.lang.classfile.ClassElement;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Constants added to a game enum as it loads (since 1.43): what Fabric's class tweakers call
 * {@code extend-enum} (the field, from the class tweaker) together with Mixin's enum mixins (the
 * constant made in the enum's static initializer, its ordinal after the enum's own, and put in
 * {@code values()}). A constant without its arguments is the class tweaker's line alone: the field
 * is there, and stays null, as under Fabric until a mixin makes it.
 */
final class Enums {

    private Enums() {
    }

    /**
     * One constant: whose, its name, the enum constructor that makes it (without the name and
     * ordinal it's given first: {@code (Ljava/lang/String;I...)V} whole), and the id of what gives
     * its arguments ({@link HookDispatch#enumArguments}), or -1 for the field alone.
     */
    record Patch(String modId, String name, String constructor, int arguments) {
        String label() {
            return "constant " + name + (arguments < 0 ? " (the field alone)" : "");
        }
    }

    private static final ClassDesc DISPATCH = ClassDesc.of(HookDispatch.class.getName());
    private static final MethodTypeDesc ARGUMENTS = MethodTypeDesc.of(ConstantDescs.CD_Object.arrayType(), ConstantDescs.CD_int);
    private static final MethodTypeDesc CONCAT = MethodTypeDesc.of(ConstantDescs.CD_Object.arrayType(),
            ConstantDescs.CD_Object.arrayType(), ConstantDescs.CD_Object.arrayType());

    /**
     * The transform for {@code model}: each constant's field added (public static final, an enum
     * constant); those with arguments made in {@code <clinit>} right before its {@code $VALUES} is
     * stored, with ordinals counting on from the enum's own constants, and added to that array.
     * A name the enum already has, or an enum without its {@code $VALUES}, is warned about and left out.
     */
    static ClassTransform apply(String className, ClassModel model, List<Patch> patches) {
        String internal = className.replace('.', '/');
        ClassDesc self = ClassDesc.ofInternalName(internal);
        if (!model.flags().has(java.lang.reflect.AccessFlag.ENUM)) {
            for (Patch p : patches) {
                Log.warn("RGCT: mod '" + p.modId() + "' adds the " + p.label() + " to " + className
                        + ", which isn't an enum. Nothing added.");
            }
            return ClassTransform.ACCEPT_ALL;
        }
        Set<String> had = new java.util.HashSet<>();
        int constants = 0;
        String valuesField = null;
        for (FieldModel f : model.fields()) {
            had.add(f.fieldName().stringValue());
            if (f.flags().has(java.lang.reflect.AccessFlag.ENUM) && f.fieldType().equalsString(self.descriptorString())) {
                constants++;
            }
            if (f.flags().has(java.lang.reflect.AccessFlag.STATIC) && f.flags().has(java.lang.reflect.AccessFlag.SYNTHETIC)
                    && f.fieldType().equalsString(self.arrayType().descriptorString())) {
                valuesField = f.fieldName().stringValue();
            }
        }
        List<Patch> adding = new ArrayList<>();
        Set<String> names = new java.util.HashSet<>();
        for (Patch p : patches) {
            if (had.contains(p.name())) {
                Log.warn("RGCT: mod '" + p.modId() + "' adds the " + p.label() + " to " + className
                        + ", which has a field of that name already. Left out (Mixin refuses it too).");
            } else if (names.add(p.name())) {
                adding.add(p);
            } else if (p.arguments() >= 0) {
                // the class tweaker's field and the mixin's constant: one constant, made
                adding.replaceAll(o -> o.name().equals(p.name()) && o.arguments() < 0 ? p : o);
            }
        }
        List<Patch> made = adding.stream().filter(p -> p.arguments() >= 0).toList();
        if (!made.isEmpty() && valuesField == null) {
            for (Patch p : made) {
                Log.warn("RGCT: mod '" + p.modId() + "' adds the " + p.label() + " to " + className
                        + ", whose values() has no $VALUES array to put it in. The field stays null.");
            }
            made = List.of();
        }
        int first = constants;
        String values = valuesField;
        List<Patch> toMake = made;
        return new ClassTransform() {
            @Override
            public void accept(java.lang.classfile.ClassBuilder b, ClassElement e) {
                if (e instanceof MethodModel mm && mm.methodName().equalsString("<clinit>") && !toMake.isEmpty()) {
                    b.transformMethod(mm, java.lang.classfile.MethodTransform.transformingCode(clinit(self, values, first, toMake)));
                } else {
                    b.with(e);
                }
            }

            @Override
            public void atEnd(java.lang.classfile.ClassBuilder b) {
                for (Patch p : adding) {
                    b.withField(p.name(), self, ClassFile.ACC_PUBLIC | ClassFile.ACC_STATIC | ClassFile.ACC_FINAL | ClassFile.ACC_ENUM);
                }
            }
        };
    }

    /** {@code <clinit>}: before {@code $VALUES} is stored, each constant made, then the array grown by them. */
    private static CodeTransform clinit(ClassDesc self, String values, int first, List<Patch> made) {
        return new CodeTransform() {
            boolean done;

            @Override
            public void accept(CodeBuilder b, CodeElement e) {
                if (!done && e instanceof FieldInstruction fi && fi.opcode() == Opcode.PUTSTATIC
                        && fi.owner().asSymbol().equals(self) && fi.name().equalsString(values)) {
                    done = true;
                    // the enum's own array is on the stack: make ours, then put them after its constants
                    int ordinal = first;
                    for (Patch p : made) {
                        make(b, self, p, ordinal++);
                    }
                    b.loadConstant(made.size());
                    b.anewarray(self);
                    for (int i = 0; i < made.size(); i++) {
                        b.dup();
                        b.loadConstant(i);
                        b.getstatic(self, made.get(i).name(), self);
                        b.aastore();
                    }
                    b.invokestatic(DISPATCH, "concatEnum", CONCAT);
                    b.checkcast(self.arrayType());
                }
                b.with(e);
            }
        };
    }

    /** {@code NAME = new T("NAME", ordinal, arguments...)}, the arguments from the mod, each cast or unboxed. */
    private static void make(CodeBuilder b, ClassDesc self, Patch p, int ordinal) {
        MethodTypeDesc ctor = MethodTypeDesc.ofDescriptor(p.constructor());
        int args = b.allocateLocal(TypeKind.REFERENCE);
        b.loadConstant(p.arguments());
        b.invokestatic(DISPATCH, "enumArguments", ARGUMENTS);
        b.astore(args);
        b.new_(self);
        b.dup();
        b.loadConstant(p.name());
        b.loadConstant(ordinal);
        for (int i = 2; i < ctor.parameterCount(); i++) {
            b.aload(args);
            b.loadConstant(i - 2);
            b.aaload();
            unbox(b, ctor.parameterType(i));
        }
        b.invokespecial(self, ConstantDescs.INIT_NAME, ctor);
        b.putstatic(self, p.name(), self);
    }

    private static void unbox(CodeBuilder b, ClassDesc type) {
        if (!type.isPrimitive()) {
            if (!type.equals(ConstantDescs.CD_Object)) {
                b.checkcast(type);
            }
            return;
        }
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
        b.checkcast(box);
        String name = switch (type.descriptorString()) {
            case "Z" -> "booleanValue";
            case "C" -> "charValue";
            case "B" -> "byteValue";
            case "S" -> "shortValue";
            case "I" -> "intValue";
            case "J" -> "longValue";
            case "F" -> "floatValue";
            default -> "doubleValue";
        };
        b.invokevirtual(box, name, MethodTypeDesc.of(type));
    }

    /** Checks a constant's constructor descriptor: the name and ordinal first, returning nothing. */
    static void check(String modId, String className, String name, String constructor) {
        if (name == null || !name.matches("[\\p{L}_$][\\p{L}\\p{N}_$]*")) {
            throw new IllegalArgumentException("mod '" + modId + "': an enum constant of " + className + " named '" + name + "'");
        }
        if (constructor == null) {
            return;
        }
        MethodTypeDesc d;
        try {
            d = MethodTypeDesc.ofDescriptor(constructor);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("mod '" + modId + "': " + className + "." + name + "'s constructor '" + constructor
                    + "' isn't a method descriptor", e);
        }
        if (d.parameterCount() < 2 || !d.parameterType(0).equals(ConstantDescs.CD_String)
                || !d.parameterType(1).equals(ConstantDescs.CD_int) || !d.returnType().equals(ConstantDescs.CD_void)) {
            throw new IllegalArgumentException("mod '" + modId + "': " + className + "." + name + "'s constructor " + constructor
                    + " doesn't take the name and the ordinal first, (Ljava/lang/String;I...)V, as an enum's does");
        }
    }

    /** What gives a constant's arguments, kept for {@link HookDispatch#enumArguments}. */
    static int arguments(Supplier<Object[]> arguments) {
        return HookDispatch.registerEnumArguments(arguments);
    }
}
