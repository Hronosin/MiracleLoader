package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.rgct.Rgct;

import java.util.function.BiConsumer;

/**
 * Where the experimental channel plugs in: nothing, in the stable one. The experimental channel
 * has its own copy of this file (horizon/experimental/src), which wires what only it has.
 */
final class Experiments {

    private Experiments() {
    }

    /** In transform(): hooks. */
    static void transform(Rgct rgct) {
    }

    /** In onLaunch(), once the game may be touched: ticks, channels. */
    static void wire() {
    }

    /** The self-test's checks of what only the experimental channel has. */
    static void selfTest(BiConsumer<String, Boolean> check) {
    }
}
