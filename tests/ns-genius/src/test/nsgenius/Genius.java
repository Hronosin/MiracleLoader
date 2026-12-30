package test.nsgenius;

import io.github.hronosin.miracle.api.MiracleMod;
import legacy.LegacyClient;

public final class Genius implements MiracleMod {
    @Override
    public void onLaunch() {
        System.out.println("[ns-genius] " + LegacyClient.open());
    }
}
