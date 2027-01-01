package test.margin;

import io.github.hronosin.miracle.api.Marginalia;
import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.api.TitleCorner;
import io.github.hronosin.miracle.rgct.Rgct;

/** Writes in the title screen's corner: a library's note, then its own over it, counted to show when it's asked. */
public class MarginMod implements MiracleMod {
    private static int asked;

    @Override
    public void transform(Rgct rgct) {
        TitleCorner.write(Marginalia.LIBRARY, () -> "a library's joke");
        if (Boolean.getBoolean("margin.libraryOnly")) {
            return;
        }
        Marginalia.write(() -> "note " + (++asked) + ": did you know that MiracleLoader began as an experiment,"
                + " and that picking a mod loader is a lot like picking a religion?");
        if (Boolean.getBoolean("margin.boom")) {
            Marginalia.write(5, () -> {
                throw new IllegalStateException("no ink");
            });
        }
        if (Boolean.getBoolean("margin.blank")) {
            Marginalia.write(5, () -> "   ");
        }
    }
}
