package io.github.hronosin.miracle;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which mods change how the game plays, not only how it looks: those that change something
 * (not just look) in the game's own rules, {@code net.minecraft.world}, which a client runs for
 * its own player too. On a server that doesn't have them, the server sees a player jumping higher
 * or running faster than it should, and its anti-cheat calls that cheating. The loader says so at
 * startup; MiracleToolChain asks before Multiplayer.
 *
 * <p>Read from what the mods patch ({@code miracle.lock}'s lines), so it's a label from the
 * code, not a verdict: a mod that changes a rule only on the server (spawning, say) is listed
 * too, and one that hides its changes isn't.
 */
final class Gameplay {

    /** The first-party libraries: their own patches are machinery; what they do for a mod is listed under that mod. */
    static final Set<String> MACHINERY = Set.of("miracle-toolchain", "event-horizon");

    private Gameplay() {
    }

    /** Mod id to what it changes ({@code Class#method}), from {@code miracle.lock}'s lines; mods that change nothing left out. */
    static Map<String, List<String>> of(Map<String, List<String>> pins) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        pins.forEach((mod, lines) -> {
            if (MACHINERY.contains(mod)) {
                return;
            }
            List<String> changes = new ArrayList<>();
            for (String line : lines) {
                String what = changes(line);
                if (what != null && !changes.contains(what)) {
                    changes.add(what);
                }
            }
            if (!changes.isEmpty()) {
                out.put(mod, List.copyOf(changes));
            }
        });
        return out;
    }

    /** {@code Class#method} if this line changes a rule of the game, else null. */
    static String changes(String line) {
        if (!line.startsWith("net.minecraft.world.") || line.contains(" graft [") || line.contains(" sesame [")
                || line.contains(" enum [")) {
            return null;    // a graft adds a mod's own fields: nothing of the game's changes
        }
        int open = line.indexOf('[');
        String effects = open < 0 ? "" : line.substring(open + 1, line.indexOf(']', open));
        if (effects.equals("observes") || effects.equals("reads only") || effects.startsWith("observes,")
                || effects.startsWith("reads only,")) {
            return null;
        }
        String target = line.substring(0, line.indexOf(' '));
        int hash = target.indexOf('#');
        String cls = target.substring(0, hash < 0 ? target.length() : hash);
        String simple = cls.substring(cls.lastIndexOf('.') + 1);
        if (hash < 0) {
            return simple;
        }
        String method = target.substring(hash + 1);
        int paren = method.indexOf('(');
        return simple + "#" + (paren < 0 ? method : method.substring(0, paren));
    }

    /** The startup line, or null when nothing changes how the game plays. */
    static String warning(Map<String, List<String>> changes) {
        if (changes.isEmpty()) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        changes.forEach((mod, what) -> parts.add(mod + " (" + String.join(", ", what) + ")"));
        return "Gameplay: " + String.join(", ", parts) + " change" + (changes.size() == 1 ? "s" : "")
                + " how the game plays, not only how it looks. On a server without "
                + (changes.size() == 1 ? "it" : "them") + ", that's cheating in its eyes: anti-cheats may kick or ban,"
                + " and many servers' rules forbid it.";
    }
}
