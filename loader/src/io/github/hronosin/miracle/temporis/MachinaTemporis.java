package io.github.hronosin.miracle.temporis;

import io.github.hronosin.miracle.Log;
import io.github.hronosin.miracle.rgct.Rgct;
import io.github.hronosin.miracle.rgct.TransformRegistry;

import java.util.ArrayList;
import java.util.List;

/**
 * Machina Temporis (alias TimeMachine): old calls, written out with what Java has now. The
 * framework is RGCT's {@link Rgct#everywhere} macros, which any mod can use for its own
 * backports; this class installs the loader's own anachronisms, before the mods' transforms, under
 * the name {@code machina-temporis}.
 *
 * <p>Today, one: {@code sun.misc.Unsafe}'s memory access, when this Java denies it. LWJGL gets
 * macros ({@link UnsafeMemory}); Netty is asked to do without ({@code io.netty.noUnsafe}, its own
 * switch). {@code -Dmiracle.temporis.unsafe=on} turns it on anyway (on a Java that
 * only warns, the warnings go); {@code off} never.
 */
@io.github.hronosin.miracle.api.Internal
public final class MachinaTemporis {

    public static final String ID = "machina-temporis";
    private static final String UNSAFE = "sun.misc.Unsafe";

    private MachinaTemporis() {
    }

    /** Called once, before the mods' {@code transform()}. Throws IllegalArgumentException, with what to do, when it can't. */
    public static void install(TransformRegistry registry) {
        String mode = System.getProperty("miracle.temporis.unsafe", "auto");
        boolean denied = "deny".equals(System.getProperty("sun.misc.unsafe.memory.access"));
        if (mode.equals("off") || mode.equals("auto") && !denied) {
            return;
        }
        if (!mode.equals("on") && !mode.equals("auto")) {
            throw new IllegalArgumentException("miracle.temporis.unsafe is auto, on or off, not '" + mode + "'");
        }
        List<String> missing = missingFlags();
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("Machina Temporis needs " + String.join(" ", missing) + " to stand in for"
                    + " sun.misc.Unsafe here. Resurrection (MiracleLoader's main class) adds them by itself;"
                    + " started some other way, add them to the JVM arguments.");
        }
        Rgct rgct = registry.viewFor(ID);
        Rgct.Everywhere lwjgl = rgct.everywhere("org.lwjgl.");
        try {
            for (int i = 0; i < UnsafeMemory.CALLS.length; i++) {
                String[] c = UnsafeMemory.CALLS[i];
                lwjgl.redirect(Rgct.call(UNSAFE, c[0], c[1]), UnsafeMemory.handle(i));
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Machina Temporis: an anachronism doesn't match its own table", e);
        }
        // Netty has a way of its own to do without Unsafe: asking it is better than a macro.
        if (System.getProperty("io.netty.noUnsafe") == null) {
            System.setProperty("io.netty.noUnsafe", "true");
        }
        Log.info("Machina Temporis: sun.misc.Unsafe's memory access is " + (denied ? "denied by this Java" : "turned off")
                + ": LWJGL reaches memory through java.lang.foreign instead (" + UnsafeMemory.CALLS.length + " calls).");
    }

    /** The JVM flags the Unsafe anachronism needs, and this JVM lacks. */
    static List<String> missingFlags() {
        List<String> out = new ArrayList<>();
        Module self = MachinaTemporis.class.getModule();
        if (!self.isNativeAccessEnabled()) {
            out.add("--enable-native-access=ALL-UNNAMED");
        }
        if (!Object.class.getModule().isOpen("java.nio", self)) {
            out.add("--add-opens=java.base/java.nio=ALL-UNNAMED");
        }
        return out;
    }
}
