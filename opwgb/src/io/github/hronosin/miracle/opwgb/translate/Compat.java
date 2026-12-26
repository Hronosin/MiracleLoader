package io.github.hronosin.miracle.opwgb.translate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Mixin's "compatibility level" of a Fabric mod, as Fabric Loader decorates its mixin configs with
 * it (its {@code FabricMixinBootstrap.getMixinCompat}): from the lowest Fabric Loader version the
 * mod's {@code depends} lets it run on, by {@code FabricMixinVersions}' table. Only the step that
 * matters to OPWGB is here: from 0.19.4 (Mixin's {@code COMPATIBILITY_0_17_4}) a required config's
 * mixin whose target isn't there fails, as {@code MixinInfo.handleTargetError} has it.
 */
public final class Compat {

    private Compat() {
    }

    /**
     * Whether the mod's {@code depends} (its JSON, or null) says Fabric Loader 0.19.4 or later:
     * the lowest version its {@code fabricloader} (or {@code fabric-loader}) range lets in. None
     * said, or a range with no lower bound: the oldest compatibility, so no.
     */
    public static boolean strictTargets(Object depends) {
        if (!(depends instanceof Map<?, ?> d)) {
            return false;
        }
        int[] min = null;
        boolean any = false;
        for (String key : List.of("fabricloader", "fabric-loader")) {
            Object v = d.get(key);
            if (v == null) {
                continue;
            }
            int[] m = lowest(v);
            if (m == null) {
                return false;                   // no lower bound
            }
            min = !any || compare(m, min) > 0 ? m : min;    // both said: both hold
            any = true;
        }
        return any && compare(min, new int[] {0, 19, 4, 0}) >= 0;
    }

    /** The lowest version a range (a string, or a list of them: any of them) lets in; null for none (no lower bound). */
    private static int[] lowest(Object range) {
        List<String> alternatives = new ArrayList<>();
        if (range instanceof List<?> l) {
            l.forEach(x -> alternatives.add(String.valueOf(x)));
        } else {
            alternatives.add(String.valueOf(range));
        }
        int[] low = null;
        for (String alt : alternatives) {
            int[] m = lowestOf(alt.trim());
            if (m == null) {
                return null;
            }
            low = low == null || compare(m, low) < 0 ? m : low;
        }
        return low;
    }

    /** One alternative: its terms (space-separated, all of them hold), each {@code >=v}, {@code >v}, {@code =v}, {@code v}, {@code ~v}, {@code ^v} a lower bound. */
    private static int[] lowestOf(String alt) {
        int[] low = null;
        for (String term : alt.split("\\s+")) {
            if (term.isEmpty() || term.equals("*")) {
                continue;
            }
            if (term.startsWith("<")) {
                continue;                       // an upper bound
            }
            String v = term.replaceFirst("^(>=|>|=|~|\\^)", "");
            int[] m = version(v);
            if (m != null && (low == null || compare(m, low) > 0)) {
                low = m;
            }
        }
        return low;
    }

    /** {@code 0.19.4}, {@code 0.16.x}, {@code 0.19.4-beta.1}: the numbers (x as 0), and a last one: 0 for a pre-release, 1 for none. */
    private static int[] version(String v) {
        int plus = v.indexOf('+');
        if (plus >= 0) {
            v = v.substring(0, plus);
        }
        int dash = v.indexOf('-');
        boolean pre = dash >= 0;
        String core = pre ? v.substring(0, dash) : v;
        String[] parts = core.split("\\.");
        int[] out = new int[] {0, 0, 0, pre ? 0 : 1};
        for (int i = 0; i < Math.min(3, parts.length); i++) {
            if (parts[i].matches("\\d+")) {
                out[i] = Integer.parseInt(parts[i]);
            } else if (parts[i].matches("[xX*]")) {
                out[3] = 0;
                break;
            } else {
                return null;
            }
        }
        return out;
    }

    private static int compare(int[] a, int[] b) {
        for (int i = 0; i < 4; i++) {
            if (a[i] != b[i]) {
                return Integer.compare(a[i], b[i]);
            }
        }
        return 0;
    }
}
