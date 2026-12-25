package io.github.hronosin.miracle.rgct;

import java.lang.classfile.Attributes;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.Label;
import java.lang.classfile.MethodModel;
import java.lang.classfile.TypeKind;
import java.lang.classfile.attribute.StackMapFrameInfo;
import java.lang.classfile.instruction.IncrementInstruction;
import java.lang.classfile.instruction.LabelTarget;
import java.lang.classfile.instruction.LocalVariable;
import java.lang.classfile.instruction.StoreInstruction;
import java.lang.constant.ClassDesc;
import java.lang.reflect.AccessFlag;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The locals a method's local variable table doesn't name: what javac keeps without a name (a
 * for-each loop's iterator, a switch's selector), known from the method's stack map frames. Named
 * {@code #slot} ({@code #5}), which no Java name can be: a hook or a wrap reads and sets them by
 * that name, as Mixin's local capture and {@code @Local} see them (its locals fall back on a table
 * worked out from the frames, for a slot the method's own table doesn't name). Since 1.40. OPWGB's
 * translator has its own copy (it runs apart from the loader): keep the two in step.
 *
 * <p>Where one is: from a frame that has it (a branch target) up to the next frame, or a store to
 * its slot. Code reaching a spot between two frames comes only from the first of them, straight on:
 * what that frame says of a slot holds there, until something stores into it. Scopes are indexes
 * into the method's code elements, as RGCT counts them.
 */
public final class Unnamed {

    /** One: in scope from {@code from} up to, not including, {@code to}. */
    public record Local(int from, int to, int slot, String name, String desc) {
    }

    private Unnamed() {
    }

    /** The method's unnamed locals, after its arguments: none without a local variable table (nothing's named then). */
    public static List<Local> of(MethodModel mm) {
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
        List<Local> out = new ArrayList<>();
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
    private static void kill(List<Local> out, Map<Integer, String> live, Map<Integer, Integer> since, int at, int slot, int size,
                             List<LocalVariable> named, Map<Label, Integer> where) {
        for (int s : new ArrayList<>(live.keySet())) {
            int end = s + (live.get(s).equals("J") || live.get(s).equals("D") ? 2 : 1);
            if (s < slot + size && slot < end) {
                emit(out, s, live.remove(s), since.remove(s), at, named, where);
            }
        }
    }

    private static void close(List<Local> out, Map<Integer, String> live, Map<Integer, Integer> since, int at,
                              List<LocalVariable> named, Map<Label, Integer> where) {
        for (int s : new ArrayList<>(live.keySet())) {
            emit(out, s, live.remove(s), since.remove(s), at, named, where);
        }
    }

    /** The stretch {@code from..to} of a slot, less where the table names it: the rest, unnamed. */
    private static void emit(List<Local> out, int slot, String desc, int from, int to, List<LocalVariable> named, Map<Label, Integer> where) {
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
                out.add(new Local(from + start, from + i, slot, "#" + slot, desc));
                start = -1;
            }
        }
    }
}
