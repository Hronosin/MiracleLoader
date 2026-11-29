package io.github.hronosin.miracle.horizon;

import java.util.function.BiConsumer;

/** The self-test's checks of Quasar: its arithmetic, with no game. */
final class QuasarTest {

    private QuasarTest() {
    }

    static void run(BiConsumer<String, Boolean> check) {
        QuasarMath.Glow torch = new QuasarMath.Glow(0.5, 0.5, 0.5, 14, 1);
        QuasarMath.Glow[] one = {torch};
        check.accept("quasar: a light is its level in its own block", QuasarMath.glow(one, 0, 0, 0) == 14);
        check.accept("quasar: one less per block away", QuasarMath.glow(one, 3, 0, 0) == 11);
        check.accept("quasar: by distance, not by steps", QuasarMath.glow(one, 3, 4, 0) == 9);
        check.accept("quasar: nothing past its reach", QuasarMath.glow(one, 14, 0, 0) == 0 && QuasarMath.glow(one, 40, 0, 0) == 0);
        check.accept("quasar: nothing without lights", QuasarMath.glow(new QuasarMath.Glow[0], 0, 0, 0) == 0);
        QuasarMath.Glow[] two = {torch, new QuasarMath.Glow(6.5, 0.5, 0.5, 8, 1)};
        check.accept("quasar: the brightest wins", QuasarMath.glow(two, 5, 0, 0) == 9 && QuasarMath.glow(two, 6, 0, 0) == 8);
        QuasarMath.Glow[] steep = {new QuasarMath.Glow(0.5, 0.5, 0.5, 14, 2)};
        check.accept("quasar: falloff 2 reaches half as far", QuasarMath.glow(steep, 3, 0, 0) == 8 && QuasarMath.glow(steep, 7, 0, 0) == 0);

        int packed = 5 << 4 | 15 << 20;
        check.accept("quasar: brighter block light, the sky's kept",
                QuasarMath.coords(packed, 9) == (9 << 4 | 15 << 20));
        check.accept("quasar: dimmer than the world's changes nothing",
                QuasarMath.coords(packed, 4) == packed && QuasarMath.coords(packed, 0) == packed);

        Quasar.Light plain = Quasar.light("selftest:plain", 12);
        check.accept("quasar: a plain light is its level", plain.levelAt(0, 1) == 12 && plain.levelAt(1000, 1) == 12);
        Quasar.Light pulse = Quasar.light("selftest:pulse", 10).pulse(40, 3);
        check.accept("quasar: a pulse swells and fades",
                near(pulse.levelAt(10, 1), 13) && near(pulse.levelAt(30, 1), 7) && near(pulse.levelAt(40, 1), 10));
        Quasar.Light blink = Quasar.light("selftest:blink", 12).blink(5, 5);
        check.accept("quasar: a blink is on, then off", blink.levelAt(3, 1) == 12 && blink.levelAt(7, 1) == 0 && blink.levelAt(12, 1) == 12);
        Quasar.Light flame = Quasar.light("selftest:flame", 12).flicker(1);
        boolean within = true;
        boolean moves = false;
        for (int t = 0; t < 200; t++) {
            double v = flame.levelAt(t, 7);
            within &= v >= 11 - 1e-9 && v <= 13 + 1e-9;
            moves |= Math.abs(v - flame.levelAt(0, 7)) > 0.3;
        }
        check.accept("quasar: a flicker stays within its levels", within);
        check.accept("quasar: a flicker wavers", moves);
        check.accept("quasar: a flicker is the same for the same light and tick", flame.levelAt(55, 7) == flame.levelAt(55, 7));
        Quasar.Light faded = Quasar.light("selftest:fade", 12).fade(20, 40);
        check.accept("quasar: fades in", near(faded.fadeAt(0, -1), 0) && near(faded.fadeAt(10, -1), 0.5) && near(faded.fadeAt(30, -1), 1));
        check.accept("quasar: fades out", near(faded.fadeAt(100, 20), 0.5) && near(faded.fadeAt(100, 40), 0));
        check.accept("quasar: without a fade it's gone at once", plain.fadeAt(5, -1) == 1 && plain.fadeAt(5, 1) == 0);
        Quasar.Light reach = Quasar.light("selftest:reach", 14).reach(7);
        check.accept("quasar: reach 7 at level 14 is falloff 2", near(reach.falloff, 2));
        Quasar.Light shine = Quasar.light("selftest:shine", 1).shine(s -> s * 2);
        check.accept("quasar: shine is the level over seconds", near(shine.levelAt(40, 1), 4));
        check.accept("quasar: an id like mymod:torch", throwsIae(() -> Quasar.light("torch", 4)));
        check.accept("quasar: one light per id", throwsIae(() -> Quasar.light("selftest:plain", 4)));
        check.accept("quasar: levels 0 to 15", throwsIae(() -> Quasar.light("selftest:sun", 16)));
        check.accept("quasar: held items by id", throwsIae(() -> plain.held("torch")));
        check.accept("quasar: found by id", Quasar.byId("selftest:pulse") == pulse);
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    private static boolean throwsIae(Runnable r) {
        try {
            r.run();
            return false;
        } catch (IllegalArgumentException expected) {
            return true;
        }
    }
}
