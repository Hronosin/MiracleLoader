package io.github.hronosin.miracle.opwgb.translate;

import java.lang.classfile.CodeElement;
import java.lang.classfile.Label;
import java.lang.classfile.MethodModel;
import java.lang.classfile.TypeKind;
import java.lang.classfile.instruction.FieldInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.LabelTarget;
import java.lang.classfile.instruction.LocalVariable;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.classfile.Opcode;
import java.lang.constant.ClassDesc;
import java.lang.reflect.AccessFlag;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * A game method's local variables at an injection's spots, worked out when translating: which one
 * a {@code @Local} (or {@code @ModifyVariable}, or old-style local capture) means, by Mixin's rules,
 * becomes its name (or the argument's number), which RGCT reads at run time. Counted as RGCT
 * counts: a spot is an index into the method's code elements, a local is in scope from its
 * table entry's start up to, not including, its end.
 */
final class Frames {

    /** A local in scope: {@code arg} is its argument number, or -1 for the method body's own. */
    record Var(int slot, String name, String desc, int arg) {
        /** How the plan names it: {@code a3}, or {@code lname}. */
        String token() {
            return arg >= 0 ? "a" + arg : "l" + name;
        }
    }

    /** What a {@code @Local} (or {@code @ModifyVariable}) asks for: Mixin's discriminator. */
    record Ask(String desc, int ordinal, int index, List<String> names, boolean argsOnly) {
        String label() {
            String type = ClassDesc.ofDescriptor(desc).displayName();
            return index >= 0 ? type + " at index " + index
                    : !names.isEmpty() ? type + " " + String.join("|", names)
                    : ordinal >= 0 ? type + " #" + ordinal
                    : type;
        }
    }

    private Frames() {
    }

    /** The head: before anything. */
    static List<Integer> head() {
        return List.of(0);
    }

    /** Each return. */
    static List<Integer> returns(MethodModel mm) {
        List<CodeElement> code = mm.code().orElseThrow().elementList();
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < code.size(); i++) {
            if (code.get(i) instanceof ReturnInstruction) {
                out.add(i);
            }
        }
        return out;
    }

    /**
     * Each call of {@code owner.name desc} (kind {@code call}), or each read ({@code harvest}) or
     * write ({@code sow}) of the field {@code owner.name}: the {@code nth} only, if it's 0 or more.
     */
    static List<Integer> calls(MethodModel mm, String kind, String owner, String name, String desc, int nth) {
        List<CodeElement> code = mm.code().orElseThrow().elementList();
        List<Integer> out = new ArrayList<>();
        int seen = 0;
        java.util.ArrayDeque<String> made = new java.util.ArrayDeque<>();     // news whose constructor isn't called yet
        for (int i = 0; i < code.size(); i++) {
            if (kind.equals("new")) {
                // a new: its constructor's call (not super(...) or this(...)), desc "?" for any of them
                boolean hit = false;
                if (code.get(i) instanceof java.lang.classfile.instruction.NewObjectInstruction n) {
                    made.push(n.className().asInternalName());
                } else if (code.get(i) instanceof InvokeInstruction ii && ii.opcode() == Opcode.INVOKESPECIAL
                        && ii.name().equalsString("<init>") && !made.isEmpty() && made.peek().equals(ii.owner().asInternalName())) {
                    made.pop();
                    hit = ii.owner().asInternalName().equals(owner) && (desc.equals("?") || ii.type().equalsString(desc));
                }
                if (hit && (nth < 0 || seen++ == nth)) {
                    out.add(i);
                }
                continue;
            }
            boolean hit = switch (code.get(i)) {
                case java.lang.classfile.instruction.ConstantInstruction ci when kind.equals("constant") ->
                        constant(ci, desc, name);
                case InvokeInstruction ii when kind.equals("call") -> ii.owner().asInternalName().equals(owner)
                        && ii.name().equalsString(name) && ii.type().equalsString(desc);
                case FieldInstruction fi when kind.equals("harvest") || kind.equals("sow") ->
                        fi.owner().asInternalName().equals(owner) && fi.name().equalsString(name)
                        && (kind.equals("harvest") == (fi.opcode() == Opcode.GETFIELD || fi.opcode() == Opcode.GETSTATIC));
                default -> false;
            };
            if (hit && (nth < 0 || seen++ == nth)) {
                out.add(i);
            }
        }
        return out;
    }

    /** Whether a constant load is this one: of this type ({@code I}, {@code J}, {@code F}, {@code D}, a String) and value. */
    static boolean constant(java.lang.classfile.instruction.ConstantInstruction ci, String type, String value) {
        Object v = ci.constantValue();
        boolean sameType = switch (type) {
            case "I" -> v instanceof Integer;
            case "J" -> v instanceof Long;
            case "F" -> v instanceof Float;
            case "D" -> v instanceof Double;
            default -> v instanceof String;
        };
        return sameType && String.valueOf(v).equals(value);
    }

    /** The locals in scope at {@code at}, {@code this} aside, by slot: the arguments first. Null without a local variable table. */
    static List<Var> at(MethodModel mm, int at) {
        List<CodeElement> code = mm.code().orElseThrow().elementList();
        Map<Label, Integer> where = new IdentityHashMap<>();
        List<LocalVariable> vars = new ArrayList<>();
        for (int i = 0; i < code.size(); i++) {
            if (code.get(i) instanceof LabelTarget t) {
                where.putIfAbsent(t.label(), i);
            } else if (code.get(i) instanceof LocalVariable v) {
                vars.add(v);
            }
        }
        if (vars.isEmpty()) {
            return null;
        }
        boolean isStatic = mm.flags().has(AccessFlag.STATIC);
        List<ClassDesc> params = mm.methodTypeSymbol().parameterList();
        int[] argSlots = new int[params.size()];
        int slot = isStatic ? 0 : 1;
        for (int i = 0; i < params.size(); i++) {
            argSlots[i] = slot;
            slot += TypeKind.from(params.get(i)).slotSize();
        }
        int firstLocal = slot;
        List<Var> out = new ArrayList<>();
        // the arguments are in scope everywhere: their names from the table, whatever its scopes say
        for (int i = 0; i < params.size(); i++) {
            String name = "$arg" + i;
            for (LocalVariable v : vars) {
                if (v.slot() == argSlots[i] && v.type().equalsString(params.get(i).descriptorString())) {
                    name = v.name().stringValue();
                    break;
                }
            }
            out.add(new Var(argSlots[i], name, params.get(i).descriptorString(), i));
        }
        for (LocalVariable v : vars) {
            Integer from = where.get(v.startScope());
            Integer to = where.get(v.endScope());
            if (v.slot() < firstLocal || from == null || to == null || !(from <= at && at < to)) {
                continue;
            }
            out.add(new Var(v.slot(), v.name().stringValue(), v.type().stringValue(), -1));
        }
        out.sort(Comparator.comparingInt(Var::slot));
        return out;
    }

    /**
     * The local {@code ask} means among {@code frame}, by Mixin's rules: by index, else by name,
     * else the nth of its type, else the only one of its type; arguments count unless
     * {@code argsOnly}. Null if none (or, implicitly, more than one) is.
     */
    static Var pick(List<Var> frame, Ask ask) {
        List<Var> from = ask.argsOnly() ? frame.stream().filter(v -> v.arg() >= 0).toList() : frame;
        if (ask.index() >= 0) {
            return from.stream().filter(v -> v.slot() == ask.index() && v.desc().equals(ask.desc())).findFirst().orElse(null);
        }
        if (!ask.names().isEmpty()) {
            return from.stream().filter(v -> ask.names().contains(v.name()) && v.desc().equals(ask.desc())).findFirst().orElse(null);
        }
        List<Var> typed = from.stream().filter(v -> v.desc().equals(ask.desc())).toList();
        if (ask.ordinal() >= 0) {
            return ask.ordinal() < typed.size() ? typed.get(ask.ordinal()) : null;
        }
        return typed.size() == 1 ? typed.getFirst() : null;
    }

    /** The method body's own locals in scope (old-style capture takes them in order, after the arguments). */
    static List<Var> bodyLocals(List<Var> frame) {
        return frame.stream().filter(v -> v.arg() < 0).toList();
    }
}
