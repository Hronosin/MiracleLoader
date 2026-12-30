package test.nsfriend;

import io.github.hronosin.miracle.api.MiracleMod;
import legacy.LegacyClient;

/** Built on ns-mine, knowing nothing of any genius; compiled in test.sh. */
public final class Friend extends LegacyClient implements MiracleMod {
    @Override
    public void onLaunch() {
        LegacyClient[] one = {this};
        System.out.println("[ns-friend] " + one[0].get());
    }
}
