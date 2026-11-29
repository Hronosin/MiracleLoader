package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.api.Internal;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Speaking in tongues: the library's Molang and JSON reader for Event Horizon, which reads
 * Bedrock's particle files with the same Molang animations use. Not API: it may change in any
 * release. Pure, no game classes.
 */
@Internal
public final class Glossolalia {

    private Glossolalia() {
    }

    /** Variable names to slots, shared by every expression of one thing (an effect). */
    public static final class Names {
        final Liturgy.Lexicon lex = new Liturgy.Lexicon();

        /** The slot of {@code v.name} / {@code variable.name} / {@code t.name} / {@code temp.name}. */
        public int slot(String name) {
            return lex.var(Liturgy.Parser.canonical(name.trim().toLowerCase(Locale.ROOT)));
        }

        /** How many slots there are so far. */
        public int count() {
            return lex.varCount();
        }

        /** Slots some expression read so far assigns to. */
        public Set<Integer> assigned() {
            return Set.copyOf(lex.assigned);
        }
    }

    /** The variables of one emitter or particle, by slot. */
    public static final class Frame {
        final Liturgy.Scene scene = new Liturgy.Scene();

        public Frame(int slots) {
            scene.vars = new double[Math.max(0, slots)];
        }

        public double get(int slot) {
            return scene.var(slot);
        }

        public void set(int slot, double value) {
            scene.set(slot, value);
        }
    }

    /** One Molang value: a number, a boolean or an expression (statements included). */
    public interface Expression {
        double eval(Frame frame);
    }

    /** {@code value} as read from JSON (number, boolean, string); what can't be read is noted and worth 0. */
    public static Expression parse(Object value, String where, List<String> notes, Names names) {
        Liturgy.Molang m = Liturgy.Molang.of(value, where, notes, names.lex);
        return f -> m.eval(f.scene);
    }

    public static Expression constant(double v) {
        return f -> v;
    }

    /** JSON as maps, lists, numbers (doubles), strings, booleans and null. Throws with a readable reason. */
    public static Object json(String text) {
        return Clay.Json.parse(text);
    }
}
