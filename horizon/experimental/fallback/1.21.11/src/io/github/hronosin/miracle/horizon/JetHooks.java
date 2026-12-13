package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.rgct.Redirect;

/** 1.21.11: no cardinal lighting (faces are shaded by the level, see JetLooks). */
final class JetHooks {

    private JetHooks() {
    }

    // the main class's, for JetLooks to call
    static native void begin(Object pos, Object fluid);

    static native void end();

    static native boolean jet();

    static native boolean mirroring();

    static native Object vertical(Object pos, Redirect.Call1<Object, Object> original, boolean above);

    static native void corner(Object renderer, Object consumer, Object[] rest);

    static Object light(Object lighting, Redirect.Call1<Object, Object> original, boolean up) {
        return original.call(lighting);
    }
}
