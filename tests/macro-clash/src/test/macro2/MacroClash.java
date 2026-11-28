package test.macro2;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.Rgct;

/** The same call as macro-mod, in a package inside its packages: only one mod may. */
public final class MacroClash implements MiracleMod {

    @Override
    public void transform(Rgct rgct) {
        rgct.everywhere("org.fakelib.Legacy").redirect(String::toUpperCase, (String s) -> s);
    }
}
