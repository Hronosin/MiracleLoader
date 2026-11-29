package org.test.chanuser;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.api.Mods;
import org.test.chan.Lamp;

public final class ChanUser implements MiracleMod {
    @Override
    public void onLaunch() {
        System.out.println("[chan-user] " + Lamp.shine() + ", experimental lamp: " + Mods.of("chan-lib").experimental()
                + ", me: " + Mods.of("chan-user").experimental());
    }
}
