package test.macro;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.Rgct;

/** Machina Temporis' macros: one call replaced in every class of some packages. */
public final class MacroMod implements MiracleMod {

    @Override
    public void transform(Rgct rgct) {
        // test.macro. covers this mod's own Helper too; Anachronisms, where the replacement lives, stays as it is.
        rgct.everywhere("org.fakelib.", "test.macro.")
                .redirect(String::toUpperCase, Anachronisms::upper);
    }

    @Override
    public void onLaunch() {
        System.out.println("[macro-mod] helper=" + Helper.shout("x"));
    }
}
