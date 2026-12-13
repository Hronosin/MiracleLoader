package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.rgct.Rgct;
import io.github.hronosin.miracle.toolchain.Omens;

import java.util.function.BiConsumer;

/** What only the experimental channel has, plugged in: Quasar (lights), Dilation (local time), Jet's look (clients). */
final class Experiments {

    private Experiments() {
    }

    static void transform(Rgct rgct) {
        QuasarWiring.install(rgct);
        DilationWiring.install(rgct);
        if (io.github.hronosin.miracle.api.Mods.game().client()) {
            JetLooks.install(rgct);
        }
    }

    static void wire() {
        QuasarWire.wire();
        Omens.serverTick(QuasarWire::tick);
        Omens.serverStopping(server -> QuasarWire.reset());
        Omens.serverTick(server -> Dilation.tick());
        Omens.serverStopping(server -> Dilation.reset());
        Omens.playerLeft(QuasarWire::left);
        if (io.github.hronosin.miracle.api.Mods.game().client()) {
            Omens.clientTick(QuasarClient::tick);
        }
    }

    static void selfTest(BiConsumer<String, Boolean> check) {
        QuasarTest.run(check);
    }
}
