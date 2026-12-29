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
import java.lang.classfile.Attributes;
import java.lang.classfile.CodeModel;
import java.lang.classfile.attribute.StackMapFrameInfo;
import java.lang.classfile.instruction.IncrementInstruction;
import java.lang.classfile.instruction.StoreInstruction;
import java.lang.constant.ClassDesc;
import java.util.HashMap;
import java.util.TreeMap;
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
public final class Frames {

    /** A local in scope: {@code arg} is its argument number, or -1 for the method body's own. */
    public record Var(int slot, String name, String desc, int arg) {
        /** How the plan names it: {@code a3}, or {@code lname}. */
        String token() {
            return arg >= 0 ? "a" + arg : "l" + name;
        }
    }

    /** What a {@code @Local} (or {@code @ModifyVariable}) asks for: Mixin's discriminator. */
    public record Ask(String desc, int ordinal, int index, List<String> names, boolean argsOnly) {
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
     * Each call of {@code owner.name desc} (kind {@code call}; a constructor's, {@code new} for a new's
     * and {@code delegate} for a constructor's own super(...) or this(...)), or each read ({@code harvest}) or
     * write ({@code sow}) of the field {@code owner.name}: the {@code nth} only, if it's 0 or more.
     */
    static List<Integer> calls(MethodModel mm, String kind, String owner, String name, String desc, int nth) {
        List<CodeElement> code = mm.code().orElseThrow().elementList();
        List<Integer> out = new ArrayList<>();
        int seen = 0;
        java.util.ArrayDeque<String> made = new java.util.ArrayDeque<>();     // news whose constructor isn't called yet
        if (kind.equals("allocate")) {
            // a new's NEW (its constructor's call telling which new it is), in the order of the NEWs
            java.util.TreeSet<Integer> news = new java.util.TreeSet<>();
            java.util.ArrayDeque<Integer> open = new java.util.ArrayDeque<>();
            for (int i = 0; i < code.size(); i++) {
                if (code.get(i) instanceof java.lang.classfile.instruction.NewObjectInstruction n) {
                    made.push(n.className().asInternalName());
                    open.push(i);
                } else if (code.get(i) instanceof InvokeInstruction ii && ii.opcode() == Opcode.INVOKESPECIAL
                        && ii.name().equalsString("<init>") && !made.isEmpty() && made.peek().equals(ii.owner().asInternalName())) {
                    made.pop();
                    int at = open.pop();
                    if (ii.owner().asInternalName().equals(owner) && ii.type().equalsString(desc)) {
                        news.add(at);
                    }
                }
            }
            for (int at : news) {
                if (nth < 0 || seen++ == nth) {
                    out.add(at);
                }
            }
            return out;
        }
        for (int i = 0; i < code.size(); i++) {
            if (kind.equals("new") || kind.equals("delegate")) {
                // a new: its constructor's call (not super(...) or this(...)), desc "?" for any of them;
                // a delegate: the constructor's own super(...) or this(...), a constructor call of no new
                boolean hit = false;
                if (code.get(i) instanceof java.lang.classfile.instruction.NewObjectInstruction n) {
                    made.push(n.className().asInternalName());
                } else if (code.get(i) instanceof InvokeInstruction ii && ii.opcode() == Opcode.INVOKESPECIAL
                        && ii.name().equalsString("<init>")) {
                    boolean ofNew = !made.isEmpty() && made.peek().equals(ii.owner().asInternalName());
                    if (ofNew) {
                        made.pop();
                    }
                    hit = ofNew == kind.equals("new") && ii.owner().asInternalName().equals(owner)
                            && (desc.equals("?") || ii.type().equalsString(desc));
                }
                if (hit && (nth < 0 || seen++ == nth)) {
                    out.add(i);
                }
                continue;
            }
            boolean hit = switch (code.get(i)) {
                case java.lang.classfile.instruction.ConstantInstruction ci when kind.equals("constant") ->
                        constant(ci, desc, name);
                case InvokeInstruction ii when kind.equals("call") || kind.equals("super") -> ii.owner().asInternalName().equals(owner)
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
    public static List<Var> at(MethodModel mm, int at) {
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
        // and those the table doesn't name, from the frames, as Mixin sees them too (and RGCT, by #slot)
        for (Unnamed u : unnamed(mm)) {
            if (u.from() <= at && at < u.to()) {
                out.add(new Var(u.slot(), u.name(), u.desc(), -1));
            }
        }
        out.sort(Comparator.comparingInt(Var::slot));
        return out;
    }

    /**
     * The local {@code ask} means among {@code frame}, by Mixin's rules: by index, else by name,
     * else the nth of its type, else the only one of its type; arguments count unless
     * {@code argsOnly}. Null if none (or, implicitly, more than one) is.
     */
    public static Var pick(List<Var> frame, Ask ask) {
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

    /**
     * RGCT's {@code Unnamed}, the same (the translator runs apart from the loader, so it has its
     * own; keep the two in step): the locals the table doesn't name, {@code #slot}, from the frames.
     */
    record Unnamed(int from, int to, int slot, String name, String desc) {
    }

    /** The method's unnamed locals, after its arguments: none without a local variable table (nothing's named then). */
    static List<Unnamed> unnamed(MethodModel mm) {
        CodeModel cm = mm.code().orElse(null);
        if (cm == null) {
            return List.of();
        }
        List<CodeElement> code = cm.elementList();
        Map<Label, Integer> where = new IdentityHashMap<>();
        List<LocalVariable> named = new ArrayList<>();
        for (int i = 0; i < code.size(); i++) {
            if (code.get(i) instanceof LabelTarget t) {
                where.putIfAbsent(t.label(), i);
            } else if (code.get(i) instanceof LocalVariable v) {
                named.add(v);
            }
        }
        if (named.isEmpty()) {
            return List.of();
        }
        Map<Label, List<StackMapFrameInfo.VerificationTypeInfo>> frames = new IdentityHashMap<>();
        cm.findAttribute(Attributes.stackMapTable()).ifPresent(a -> a.entries().forEach(f -> frames.put(f.target(), f.locals())));
        if (frames.isEmpty()) {
            return List.of();
        }
        int first = mm.flags().has(AccessFlag.STATIC) ? 0 : 1;
        for (ClassDesc p : mm.methodTypeSymbol().parameterList()) {
            first += TypeKind.from(p).slotSize();
        }
        List<Unnamed> out = new ArrayList<>();
        Map<Integer, String> live = new TreeMap<>();            // slot -> type, from the latest frame
        Map<Integer, Integer> since = new HashMap<>();          // slot -> where it's been live from
        for (int i = 0; i < code.size(); i++) {
            CodeElement e = code.get(i);
            if (e instanceof LabelTarget t && frames.containsKey(t.label())) {
                close(out, live, since, i, named, where);
                int slot = 0;
                for (StackMapFrameInfo.VerificationTypeInfo v : frames.get(t.label())) {
                    String desc = desc(v);
                    if (desc != null && slot >= first) {
                        live.put(slot, desc);
                        since.put(slot, i);
                    }
                    slot += desc != null && (desc.equals("J") || desc.equals("D")) ? 2 : 1;
                }
            } else if (e instanceof StoreInstruction s) {
                kill(out, live, since, i, s.slot(), s.typeKind().slotSize(), named, where);
            } else if (e instanceof IncrementInstruction inc) {
                kill(out, live, since, i, inc.slot(), 1, named, where);
            }
        }
        close(out, live, since, code.size(), named, where);
        return out;
    }

    private static String desc(StackMapFrameInfo.VerificationTypeInfo v) {
        if (v instanceof StackMapFrameInfo.ObjectVerificationTypeInfo o) {
            return o.classSymbol().descriptorString();
        }
        if (v instanceof StackMapFrameInfo.SimpleVerificationTypeInfo s) {
            return switch (s) {
                case INTEGER -> "I";
                case FLOAT -> "F";
                case LONG -> "J";
                case DOUBLE -> "D";
                default -> null;        // top, null, an uninitialized this: nothing to read
            };
        }
        return null;                    // a new not yet made
    }

    /** A store into {@code slot} (of {@code size} slots): what was live there (or overlapping) ends. */
    private static void kill(List<Unnamed> out, Map<Integer, String> live, Map<Integer, Integer> since, int at, int slot, int size,
                             List<LocalVariable> named, Map<Label, Integer> where) {
        for (int s : new ArrayList<>(live.keySet())) {
            int end = s + (live.get(s).equals("J") || live.get(s).equals("D") ? 2 : 1);
            if (s < slot + size && slot < end) {
                emit(out, s, live.remove(s), since.remove(s), at, named, where);
            }
        }
    }

    private static void close(List<Unnamed> out, Map<Integer, String> live, Map<Integer, Integer> since, int at,
                              List<LocalVariable> named, Map<Label, Integer> where) {
        for (int s : new ArrayList<>(live.keySet())) {
            emit(out, s, live.remove(s), since.remove(s), at, named, where);
        }
    }

    /** The stretch {@code from..to} of a slot, less where the table names it: the rest, unnamed. */
    private static void emit(List<Unnamed> out, int slot, String desc, int from, int to, List<LocalVariable> named, Map<Label, Integer> where) {
        boolean[] covered = new boolean[to - from];
        for (LocalVariable v : named) {
            Integer a = where.get(v.startScope());
            Integer b = where.get(v.endScope());
            if (v.slot() != slot || a == null) {
                continue;
            }
            for (int i = Math.max(a, from); i < Math.min(b == null ? Integer.MAX_VALUE : b, to); i++) {
                covered[i - from] = true;
            }
        }
        int start = -1;
        for (int i = 0; i <= covered.length; i++) {
            boolean free = i < covered.length && !covered[i];
            if (free && start < 0) {
                start = i;
            } else if (!free && start >= 0) {
                out.add(new Unnamed(from + start, from + i, slot, "#" + slot, desc));
                start = -1;
            }
        }
    }
}
