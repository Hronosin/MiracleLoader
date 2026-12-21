package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.rgct.Rgct;

/**
 * What a version's created fluids need from the game beyond being made, on both sides: hooks,
 * put in at transform time. Nothing here; 26.4, where a fluid has no flowing half of its own, has
 * a fallback.
 *
 * <p>A class of its own, with no game types in it: it's loaded during the transform phase, and
 * Java, checking a class's code as it loads it, would load the game classes {@link Spring}'s
 * code names (Block, BlockGetter...) too early for other mods to patch them.
 */
final class Baptistery {

    private Baptistery() {
    }

    static void install(Rgct rgct) {
    }
}
