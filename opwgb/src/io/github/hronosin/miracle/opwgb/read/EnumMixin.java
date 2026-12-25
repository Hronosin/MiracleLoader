package io.github.hronosin.miracle.opwgb.read;

import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.FieldModel;
import java.lang.classfile.Instruction;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.PseudoInstruction;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.instruction.BranchInstruction;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LookupSwitchInstruction;
import java.lang.classfile.instruction.NewObjectInstruction;
import java.lang.classfile.instruction.TableSwitchInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import java.lang.reflect.AccessFlag;
import java.util.ArrayList;
import java.util.List;

/**
 * An enum mixin read (since OPWGB 1.11): Mixin's way of adding constants to a game enum. The
 * mixin is an enum itself, its constants made in its static initializer with a {@code @Shadow}
 * constructor of the target's; Mixin splices that code into the target's initializer before its
 * {@code $VALUES} is stored, the ordinals counting on from the target's own (its
 * {@code MixinApplicatorEnum}), and Fabric's class tweaker ({@code extend-enum}) gives the field
 * to compile against. What's read here is what RGCT's {@code enumConstant} needs: each constant's
 * name, the target constructor that makes it, and the code that makes the rest of its arguments.
 */
public final class EnumMixin {

    private EnumMixin() {
    }

    /** One constant: its name, the constructor's descriptor ({@code (Ljava/lang/String;I...)V}) and the code making its other arguments. */
    public record Constant(String name, String constructor, List<Instruction> arguments) {
    }

    /** The constants, in the order they're made; or why they can't be read. */
    public record Result(List<Constant> constants, String problem) {
    }

    /** Whether the mixin is an enum (an enum mixin), not a class or interface mixin. */
    public static boolean is(ClassModel cm) {
        return cm.flags().has(AccessFlag.ENUM)
                && cm.superclass().map(ClassEntry::asInternalName).orElse("").equals("java/lang/Enum");
    }

    public static Result read(ClassModel cm) {
        String self = cm.thisClass().asInternalName();
        String selfDesc = "L" + self + ";";
        List<String> declared = new ArrayList<>();
        for (FieldModel f : cm.fields()) {
            String n = f.fieldName().stringValue();
            if (f.flags().has(AccessFlag.ENUM) && f.fieldType().equalsString(selfDesc)) {
                declared.add(n);
            } else if (!(f.flags().has(AccessFlag.STATIC) && f.flags().has(AccessFlag.SYNTHETIC)
                    && f.fieldType().equalsString("[" + selfDesc))) {
                return problem("a field of its own (" + n + ") beside its constants: not yet");
            }
        }
        MethodModel clinit = null;
        for (MethodModel m : cm.methods()) {
            String n = m.methodName().stringValue();
            String d = m.methodType().stringValue();
            boolean javacs = n.equals("values") && d.equals("()[" + selfDesc) || n.equals("valueOf") && d.equals("(Ljava/lang/String;)" + selfDesc)
                    || n.equals("$values") && m.flags().has(AccessFlag.SYNTHETIC) || n.equals("<init>");
            if (n.equals("<clinit>")) {
                clinit = m;
            } else if (!javacs) {
                return problem("a method of its own (" + n + ") beside its constants: not yet");
            }
        }
        if (declared.isEmpty()) {
            return new Result(List.of(), null);
        }
        if (clinit == null || clinit.code().isEmpty()) {
            return problem("constants, but no static initializer making them");
        }
        List<Instruction> code = new ArrayList<>();
        for (CodeElement e : clinit.code().get()) {
            if (e instanceof Instruction i) {
                code.add(i);
            } else if (!(e instanceof PseudoInstruction)) {
                return problem("its static initializer has what it can't read");
            }
        }
        List<Constant> out = new ArrayList<>();
        int i = 0;
        while (i < code.size() && code.get(i) instanceof NewObjectInstruction n && n.className().asInternalName().equals(self)) {
            // new M; dup; ldc "NAME"; <ordinal>; <arguments>; invokespecial M.<init>; putstatic M.NAME
            if (i + 3 >= code.size() || code.get(i + 1).opcode() != Opcode.DUP
                    || !(code.get(i + 2) instanceof ConstantInstruction name && name.constantValue() instanceof String s)
                    || !(code.get(i + 3) instanceof ConstantInstruction ord && ord.constantValue() instanceof Integer)) {
                return problem("its static initializer makes a constant in a way it can't read");
            }
            int j = i + 4;
            List<Instruction> args = new ArrayList<>();
            while (j < code.size() && !(code.get(j) instanceof InvokeInstruction ii && ii.opcode() == Opcode.INVOKESPECIAL
                    && ii.owner().asInternalName().equals(self) && ii.name().equalsString("<init>"))) {
                Instruction a = code.get(j);
                if (a instanceof BranchInstruction || a instanceof TableSwitchInstruction || a instanceof LookupSwitchInstruction) {
                    return problem("constant " + s + "'s arguments branch: not yet");
                }
                if (names(a, self)) {
                    return problem("constant " + s + "'s arguments name the mixin itself: not yet");
                }
                args.add(a);
                j++;
            }
            if (j + 1 >= code.size() || !(code.get(j + 1) instanceof FieldInstruction put && put.opcode() == Opcode.PUTSTATIC
                    && put.owner().asInternalName().equals(self) && put.name().equalsString(s))) {
                return problem("constant " + s + " isn't stored where it's made");
            }
            String ctor = ((InvokeInstruction) code.get(j)).type().stringValue();
            if (ctor.contains(selfDesc)) {
                return problem("constant " + s + "'s constructor takes the mixin itself: not yet");
            }
            out.add(new Constant(s, ctor, List.copyOf(args)));
            i = j + 2;
        }
        // invokestatic M.$values; putstatic M.$VALUES; return: nothing more
        if (i + 2 != code.size() - 1 || !(code.get(i) instanceof InvokeInstruction v && v.opcode() == Opcode.INVOKESTATIC
                && v.owner().asInternalName().equals(self)) || code.get(i + 1).opcode() != Opcode.PUTSTATIC
                || code.get(i + 2).opcode() != Opcode.RETURN) {
            return problem("its static initializer does more than make its constants: not yet");
        }
        if (out.size() != declared.size() || !out.stream().map(Constant::name).toList().containsAll(declared)) {
            return problem("its constants and those its static initializer makes aren't the same");
        }
        return new Result(List.copyOf(out), null);
    }

    /** Whether an instruction names the mixin's own class. */
    private static boolean names(Instruction a, String self) {
        return switch (a) {
            case FieldInstruction f -> f.owner().asInternalName().equals(self) || f.typeSymbol().descriptorString().contains(self);
            case InvokeInstruction ii -> ii.owner().asInternalName().equals(self) || ii.type().stringValue().contains(self);
            case NewObjectInstruction n -> n.className().asInternalName().equals(self);
            case TypeCheckInstruction t -> t.type().asInternalName().contains(self);
            case ConstantInstruction c -> String.valueOf(c.constantValue()).contains(self);
            default -> false;
        };
    }

    private static Result problem(String why) {
        return new Result(List.of(), why);
    }
}
