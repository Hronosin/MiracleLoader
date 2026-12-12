package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.resources.Identifier;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.reflect.AccessFlag;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The parts of Embroidery that need no running game: events and their phases, and its lists of
 * what Fabric API injects and opens. Run by test.sh with the game's classes on the class path:
 * {@code java -cp miracle-loader.jar:miracle-embroidery.jar:<26.3's> io.github.hronosin.miracle.embroidery.SelfTest}.
 * One line per check; exits 1 if any failed.
 */
final class SelfTest {

    private static int passed;
    private static int failed;

    private SelfTest() {
    }

    interface Ping {
        void ping(List<String> out);
    }

    private static Event<Ping> event(Identifier... phases) {
        return phases.length == 0
                ? EventFactory.createArrayBacked(Ping.class, all -> out -> {
                    for (Ping p : all) {
                        p.ping(out);
                    }
                })
                : EventFactory.createWithPhases(Ping.class, all -> out -> {
                    for (Ping p : all) {
                        p.ping(out);
                    }
                }, phases);
    }

    private static List<String> fire(Event<Ping> e) {
        List<String> out = new ArrayList<>();
        e.invoker().ping(out);
        return out;
    }

    public static void main(String[] args) throws IOException {
        Event<Ping> plain = event();
        check("an event with no listeners does nothing", fire(plain).isEmpty());
        plain.register(out -> out.add("a"));
        plain.register(out -> out.add("b"));
        check("listeners hear it in the order they came", fire(plain).equals(List.of("a", "b")));

        Identifier early = Identifier.fromNamespaceAndPath("test", "early");
        Identifier late = Identifier.fromNamespaceAndPath("test", "late");
        Event<Ping> phased = event(early, Event.DEFAULT_PHASE, late);
        phased.register(late, out -> out.add("late"));
        phased.register(out -> out.add("default"));
        phased.register(early, out -> out.add("early"));
        check("default phases go in the order given", fire(phased).equals(List.of("early", "default", "late")));

        Identifier last = Identifier.fromNamespaceAndPath("test", "last");
        phased.register(last, out -> out.add("last"));
        phased.addPhaseOrdering(late, last);
        Identifier first = Identifier.fromNamespaceAndPath("test", "first");
        phased.addPhaseOrdering(first, early);
        phased.register(first, out -> out.add("first"));
        check("phases ordered later fall in place", fire(phased).equals(List.of("first", "early", "default", "late", "last")));

        Event<Ping> cycle = event();
        Identifier x = Identifier.fromNamespaceAndPath("test", "x");
        Identifier y = Identifier.fromNamespaceAndPath("test", "y");
        cycle.addPhaseOrdering(x, y);
        cycle.addPhaseOrdering(y, x);
        cycle.register(x, out -> out.add("x"));
        cycle.register(y, out -> out.add("y"));
        cycle.register(out -> out.add("d"));
        List<String> heard = fire(cycle);
        check("a cycle of phases still has everyone heard", heard.size() == 3 && heard.containsAll(List.of("x", "y", "d")));
        check("a phase can't come before itself", throwsWith(() -> cycle.addPhaseOrdering(x, x), "can't come before itself"));

        // what Embroidery stands in for of Fabric API's injected interfaces: only what Fabric API has, as it has it
        String injects = resource(Injects.FILE);
        Set<String> members = new HashSet<>();
        Set<String> ifaces = new HashSet<>();
        for (String line : injects.lines().toList()) {
            String[] f = line.trim().split(" ");
            if (f[0].equals("member")) {
                members.add(f[1] + " " + f[2] + " " + f[3]);
            } else if (f[0].equals("inject")) {
                ifaces.add(f[2]);
            }
        }
        check("the injects list reads", ifaces.size() > 50 && members.size() > 100);
        List<String> strays = new ArrayList<>();
        int mine = 0;
        for (String iface : ifaces) {
            byte[] bytes = bytes(iface);
            if (bytes == null) {
                continue;
            }
            mine++;
            ClassModel cm = ClassFile.of().parse(bytes);
            for (MethodModel m : cm.methods()) {
                if (m.flags().has(AccessFlag.STATIC) || m.flags().has(AccessFlag.PRIVATE)) {
                    continue;
                }
                String key = iface + " " + m.methodName().stringValue() + " " + m.methodType().stringValue();
                if (!members.contains(key)) {
                    strays.add(key);
                }
            }
        }
        check("each injected interface stood in for has only Fabric API's methods" + (strays.isEmpty() ? "" : ": " + strays),
                mine > 0 && strays.isEmpty());
        boolean opens = resource("META-INF/embroidery/opens.txt").lines()
                .filter(l -> !l.isBlank() && !l.startsWith("#"))
                .allMatch(l -> l.matches("(accessible|extendable|mutable) (class \\S+|field \\S+ \\S+ \\S+|method \\S+ \\S+ \\S+)"));
        check("every line of the opens list reads", opens);

        System.out.println("Embroidery self-test: " + passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = SelfTest.class.getClassLoader().getResourceAsStream(name)) {
            if (in == null) {
                throw new IOException("no " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static byte[] bytes(String internal) throws IOException {
        try (InputStream in = SelfTest.class.getClassLoader().getResourceAsStream(internal + ".class")) {
            return in == null ? null : in.readAllBytes();
        }
    }

    private static boolean throwsWith(Runnable r, String part) {
        try {
            r.run();
            return false;
        } catch (RuntimeException e) {
            return String.valueOf(e.getMessage()).contains(part);
        }
    }

    private static void check(String what, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("ok    " + what);
        } else {
            failed++;
            System.out.println("FAIL  " + what);
        }
    }
}
