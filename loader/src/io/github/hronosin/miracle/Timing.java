package io.github.hronosin.miracle;

import io.github.hronosin.miracle.rgct.TransformRegistry;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code -Dmiracle.timing=true} (since 1.50): where the loader's own time goes, one line at the
 * hand-over (each step of {@link MiracleMain#prepare}, in milliseconds, and the time since the JVM
 * started), and one at exit (the classes RGCT saw, how many it patched, the time it took). Off,
 * it costs a {@code System.nanoTime()} a step.
 */
final class Timing {

    static final boolean ON = Boolean.getBoolean("miracle.timing");

    private static final List<String> steps = new ArrayList<>();
    private static long last = System.nanoTime();

    private Timing() {
    }

    /** The step just ended. */
    static synchronized void step(String name) {
        long now = System.nanoTime();
        if (ON) {
            steps.add(name + " " + (now - last) / 1_000_000);
        }
        last = now;
    }

    /** Restarts the clock: what came before isn't the next step's. */
    static synchronized void start() {
        last = System.nanoTime();
    }

    /** The steps so far, said, and the classes' line kept for the exit. */
    static synchronized void handOver(TransformRegistry rgct) {
        if (!ON) {
            return;
        }
        Log.info("Timing: " + String.join(" ms, ", steps) + " ms; " + sinceJvm() + " ms since the JVM started.");
        steps.clear();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> System.out.println("[Miracle] Timing: "
                + rgct.timing() + "; " + sinceJvm() + " ms since the JVM started."), "miracle-timing"));
    }

    private static long sinceJvm() {
        try {
            return System.currentTimeMillis() - ManagementFactory.getRuntimeMXBean().getStartTime();
        } catch (RuntimeException | LinkageError e) {
            return -1;
        }
    }
}
