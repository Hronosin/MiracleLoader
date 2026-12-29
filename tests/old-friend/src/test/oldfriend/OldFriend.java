package test.oldfriend;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.api.Mods;

/** Needs a mod by the id it had before it was renamed. */
public final class OldFriend implements MiracleMod {
    @Override
    public void onLaunch() {
        System.out.println("[old-friend] order: " + Mods.all().stream().map(Mods.Mod::id).toList());
        System.out.println("[old-friend] old-name is " + Mods.of("old-name").id() + ", dep-lib is " + Mods.of("dep-lib").id()
                + ", loaded " + Mods.isLoaded("old-name") + " " + Mods.isLoaded("nobody")
                + ", I need " + Mods.of("a-old-friend").depends());
    }
}
