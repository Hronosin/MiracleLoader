package test.macro3;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.Rgct;

/** A macro over the JDK itself: those classes never pass through RGCT, so it's refused. */
public final class MacroJdk implements MiracleMod {

    @Override
    public void transform(Rgct rgct) {
        rgct.everywhere("java.util.").redirect(String::toUpperCase, (String s) -> s);
    }
}
