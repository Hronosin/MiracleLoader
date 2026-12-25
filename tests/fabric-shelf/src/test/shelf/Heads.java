package test.shelf;

import java.util.ArrayList;
import java.util.List;

/** What CrockMixin's {@code @At("CTOR_HEAD")} handlers saw, in order (ImmediatelyFast's MixinFontTexture). */
public final class Heads {
    public static final List<String> SEEN = new ArrayList<>();

    private Heads() {
    }
}
