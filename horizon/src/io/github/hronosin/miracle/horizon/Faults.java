package io.github.hronosin.miracle.horizon;

/**
 * What of a mod's code failing Event Horizon catches and carries on after: exceptions, and the
 * errors that are the mod's own (an {@code AssertionError}, a class it lacks, a stack it overflowed),
 * but not the machine's (out of memory, an internal error), which nothing can carry on after.
 */
final class Faults {

    private Faults() {
    }

    /** Whether to catch it: anything but a {@code VirtualMachineError} other than a stack overflow. */
    static boolean contained(Throwable t) {
        return !(t instanceof VirtualMachineError) || t instanceof StackOverflowError;
    }

    /** Rethrows what isn't {@link #contained}; returns it otherwise, to be logged. */
    static Throwable caught(Throwable t) {
        if (!contained(t)) {
            if (t instanceof Error e) {
                throw e;
            }
        }
        return t;
    }
}
