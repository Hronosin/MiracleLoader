package io.github.hronosin.miracle.toolchain;

/**
 * {@link Rosary}, for those who count without praying. Same class underneath:
 * {@code StateMachines.machine("mymod:door", Door.class, "closed", String.class)} is
 * {@code Rosary.machine(...)}, and makes a {@code Rosary.Machine}.
 */
public final class StateMachines extends Rosary {

    private StateMachines() {
        super();
    }
}
