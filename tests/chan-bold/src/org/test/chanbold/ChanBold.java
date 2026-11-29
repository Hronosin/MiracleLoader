package org.test.chanbold;

import io.github.hronosin.miracle.api.MiracleMod;
import org.test.chan.Lamp;

public final class ChanBold implements MiracleMod {
    @Override
    public void onLaunch() {
        System.out.println("[chan-bold] " + Lamp.flicker());
    }
}
