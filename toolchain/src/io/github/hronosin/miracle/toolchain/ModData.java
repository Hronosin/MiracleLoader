package io.github.hronosin.miracle.toolchain;

/**
 * {@link Sacristy}, for those who keep their valuables in a cupboard. Same class underneath:
 * {@code ModData.world().putInt("bosses_slain", 3)} is {@code Sacristy.world().putInt(...)}, and a
 * {@code ModData.Book} is a {@code Sacristy.Book}.
 */
public final class ModData extends Sacristy {

    private ModData() {
        super();
    }
}
