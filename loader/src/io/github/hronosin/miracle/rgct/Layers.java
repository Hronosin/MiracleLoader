package io.github.hronosin.miracle.rgct;

import io.github.hronosin.miracle.rgct.HookContext.Effect;
import io.github.hronosin.miracle.rgct.HookContext.Op;
import io.github.hronosin.miracle.api.Ties;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Merges the effects every hook on a method asked for into one result. The rules are fixed, so the
 * result doesn't depend on the order hooks ran in. See {@link HookContext} for the rules.
 */
final class Layers {

    private Layers() {
    }

    /** Head: returns {@link HookDispatch#PROCEED}, or the value to return if the method was cancelled. */
    static Object head(HookContext ctx, Object[] args) {
        // Kept tiny, so the JIT inlines it into the patched method and the context never exists.
        if (!ctx.hasEffects()) {
            return HookDispatch.PROCEED; // the common case: every hook only looked
        }
        return ctx.onlyLanes() ? headLanes(ctx, args) : headFull(ctx, args);
    }

    /** The next most common: one cancel, or one set, and additions and factors for one argument. */
    private static Object headLanes(HookContext ctx, Object[] args) {
        Op d = ctx.decision();
        if (d == Op.CANCEL) {
            return ctx.returnKind() == 'V' ? null : ctx.decisionValue();
        }
        int lane = ctx.laneSlot();
        if (d == Op.SET) {
            int i = ctx.decisionSlot();
            args[i] = lane == i ? numeric(ctx, ctx.argKinds().charAt(i), ctx.decisionValue(), i) : ctx.decisionValue();
        }
        if (lane != HookContext.NO_SLOT && !(d == Op.SET && ctx.decisionSlot() == lane)) {
            args[lane] = numeric(ctx, ctx.argKinds().charAt(lane), args[lane], lane);
        }
        return HookDispatch.PROCEED;
    }

    private static Object headFull(HookContext ctx, Object[] args) {
        List<Effect> cancels = new ArrayList<>();
        long touched = 0; // argument slots some effect is about (bit i = argument i, up to 64)
        boolean many = false;
        if (ctx.laneSlot() != HookContext.NO_SLOT) {
            if (ctx.laneSlot() < 64) {
                touched |= 1L << ctx.laneSlot();
            } else {
                many = true;
            }
        }
        for (Effect e : ctx.effects()) {
            if (e.op() == Op.CANCEL) {
                cancels.add(e);
            } else if (e.slot() < 64) {
                touched |= 1L << e.slot();
            } else {
                many = true;
            }
        }
        if (!cancels.isEmpty()) {
            if (ctx.returnKind() == 'V') {
                return null; // any value but PROCEED; the patched code pops it and returns
            }
            return pick(lastPerHook(cancels), ctx.methodLabel(), "cancel value", "cancels with");
        }
        Object[] merged = args.clone();
        int count = ctx.argKinds().length();     // the locals after them are read only
        for (int i = 0; i < count; i++) {
            if (many || (i < 64 && (touched & (1L << i)) != 0)) {
                merged[i] = slot(ctx, i, ctx.argKinds().charAt(i), args[i], "argument " + i);
            }
        }
        System.arraycopy(merged, 0, args, 0, count);
        return HookDispatch.PROCEED;
    }

    /** Return: the value the method finally returns. */
    static Object ret(HookContext ctx, Object original) {
        char kind = ctx.returnKind();
        if (kind == 'V') {
            return null;
        }
        if (!ctx.hasEffects()) {
            return original;
        }
        return ctx.onlyLanes() ? retLanes(ctx, kind, original)
                : slot(ctx, HookContext.RETURN, kind, original, "return value");
    }

    private static Object retLanes(HookContext ctx, char kind, Object original) {
        Object base = ctx.decision() == Op.SET ? ctx.decisionValue() : original;
        return ctx.laneSlot() == HookContext.RETURN ? numeric(ctx, kind, base, HookContext.RETURN) : base;
    }

    /** The lane alone: (base + additions) * factors, in the slot's own type. */
    private static Object numeric(HookContext ctx, char kind, Object base, int slot) {
        if (!(base instanceof Number n)) {
            throw new IllegalStateException(ctx.methodLabel() + ": " + (slot == HookContext.RETURN ? "return value"
                    : "argument " + slot) + " is " + base + ", cannot add to or multiply it");
        }
        return convert(kind, (n.doubleValue() + ctx.laneAdd()) * ctx.laneMul());
    }

    private static Object slot(HookContext ctx, int slot, char kind, Object original, String what) {
        List<Effect> sets = null;
        boolean inLane = ctx.laneSlot() == slot;
        double add = inLane ? ctx.laneAdd() : 0;
        double mul = inLane ? ctx.laneMul() : 1;
        double lo = Double.NEGATIVE_INFINITY;
        double hi = Double.POSITIVE_INFINITY;
        boolean clamped = false;
        boolean numeric = inLane;
        List<Effect> effects = ctx.effects();
        for (int i = 0; i < effects.size(); i++) {
            Effect e = effects.get(i);
            if (e.slot() != slot) {
                continue;
            }
            switch (e.op()) {
                case SET -> {
                    if (sets == null) {
                        sets = new ArrayList<>(2);
                    }
                    sets.add(e);
                }
                case ADD -> {
                    add += ((Number) e.a()).doubleValue();
                    numeric = true;
                }
                case MULTIPLY -> {
                    mul *= ((Number) e.a()).doubleValue();
                    numeric = true;
                }
                case CLAMP -> {
                    if (e.a() != null) {
                        lo = Math.max(lo, ((Number) e.a()).doubleValue());
                    }
                    if (e.b() != null) {
                        hi = Math.min(hi, ((Number) e.b()).doubleValue());
                    }
                    clamped = true;
                    numeric = true;
                }
                default -> {
                }
            }
        }
        Object base = sets == null ? original : pick(lastPerHook(sets), ctx.methodLabel(), what, "sets");
        if (!numeric) {
            return base;
        }
        if (!(base instanceof Number n)) {
            throw new IllegalStateException(ctx.methodLabel() + ": " + what + " is " + base
                    + ", cannot add to or multiply it");
        }
        if (clamped && lo > hi) {
            String who = effects.stream().filter(e -> e.slot() == slot && e.op() == Op.CLAMP)
                    .map(e -> "'" + e.modId() + "' [" + bound(e.a()) + ", " + bound(e.b()) + "]")
                    .collect(Collectors.joining(", "));
            throw new RgctConflictException("RGCT conflict at " + ctx.methodLabel() + ", " + what
                    + ": the clamp ranges don't overlap: " + who + ". There is no value that satisfies all of them.");
        }
        double v = (n.doubleValue() + add) * mul;
        if (clamped) {
            v = Math.min(Math.max(v, lo), hi);
        }
        return convert(kind, v);
    }

    /** A hook that calls set twice meant the second one; don't report it as disagreeing with itself. */
    private static Collection<Effect> lastPerHook(List<Effect> effects) {
        Map<Integer, Effect> byHook = new LinkedHashMap<>();
        for (Effect e : effects) {
            byHook.put(e.hookId(), e);
        }
        return byHook.values();
    }

    /**
     * Highest priority wins; at that priority everyone must agree, or the tie is settled by
     * {@link Ties}' rules (since 1.45). One that nothing settles is the conflict it always was,
     * and the message says where the player can pick.
     */
    private static Object pick(Collection<Effect> candidates, String label, String what, String verb) {
        if (candidates.size() == 1) {
            return candidates.iterator().next().a();
        }
        List<Ties.Candidate> words = new ArrayList<>(candidates.size());
        boolean plain = true;
        for (Effect e : candidates) {
            words.add(new Ties.Candidate(e.modId(), e.a(), e.priority(), e.strength(), e.merge(), java.util.Set.of()));
            plain &= e.strength() == Ties.Strength.SET && e.merge() == null;
        }
        if (plain) {      // the common case, as before 1.45: the top agrees, no tie to settle
            int top = candidates.stream().mapToInt(Effect::priority).max().orElseThrow();
            Object value = null;
            boolean first = true;
            boolean agree = true;
            for (Effect e : candidates) {
                if (e.priority() == top) {
                    if (first) {
                        value = e.a();
                        first = false;
                    } else if (!Objects.equals(e.a(), value)) {
                        agree = false;
                    }
                }
            }
            if (agree) {
                return value;
            }
        }
        Ties.Outcome o = Ties.settle(label + ", " + what, words, null);
        if (o.settled()) {
            return o.value();
        }
        int top = o.candidates().stream().mapToInt(Ties.Candidate::priority).max().orElseThrow();
        String who = o.candidates().stream()
                .map(x -> "'" + x.mod() + "' " + (x.strength() == Ties.Strength.INSIST ? "insists on"
                        : x.strength() == Ties.Strength.SUGGEST ? "suggests" : verb) + " " + show(x.value()))
                .collect(Collectors.joining(", "));
        throw new RgctConflictException("RGCT conflict at " + label + ", " + what
                + " (priority " + top + "): " + who + ". Mods that set the same value must agree, "
                + "or one of them needs a higher priority: .method(...).priority(10).intercept...(...). " + o.message());
    }

    private static Object convert(char kind, double v) {
        return switch (kind) {
            case 'I' -> (int) Math.round(v);
            case 'J' -> Math.round(v);
            case 'S' -> (short) Math.round(v);
            case 'B' -> (byte) Math.round(v);
            case 'F' -> (float) v;
            case 'D' -> v;
            default -> throw new IllegalStateException("not numeric: " + kind);
        };
    }

    private static String bound(Object b) {
        return b == null ? "-" : b.toString();
    }

    private static String show(Object v) {
        return v instanceof String s ? "\"" + s + "\"" : String.valueOf(v);
    }
}
