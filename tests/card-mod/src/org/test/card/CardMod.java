package org.test.card;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.api.Mods;

/** Prints its own card, and a plain library's, as Mods hands them out. */
public final class CardMod implements MiracleMod {

    @Override
    public void onLaunch() {
        Mods.Mod me = Mods.of("card-mod");
        System.out.println("[card] description: " + me.description());
        System.out.println("[card] contributors: " + me.contributors() + " roles: "
                + me.contributors().stream().map(Mods.Contributor::role).toList());
        System.out.println("[card] license: " + me.license() + ", links: " + me.links());
        System.out.println("[card] icons: " + me.icons() + ", icon: " + me.icon());
        System.out.println("[card] icon(1)=" + me.icon(1) + " icon(16)=" + me.icon(16) + " icon(17)=" + me.icon(17)
                + " icon(4096)=" + me.icon(4096));
        System.out.println("[card] bytes: 16 -> " + len(me.iconBytes(16)) + ", 200 -> " + len(me.iconBytes(200))
                + ", plain -> " + len(me.iconBytes()) + ", banner " + me.banner() + " -> " + len(me.bannerBytes()));
        System.out.println("[card] color: " + me.color());
        if (Mods.isLoaded("dep-lib")) {
            Mods.Mod lib = Mods.of("dep-lib");
            System.out.println("[card] dep-lib: description='" + lib.description() + "' contributors=" + lib.contributors()
                    + " license=" + lib.license() + " links=" + lib.links() + " icons=" + lib.icons() + " banner="
                    + lib.banner() + " color=" + lib.color() + " icon(16)=" + lib.icon(16) + " -> " + len(lib.iconBytes(16)));
        }
        // the record as it was before 1.47.0 still makes one
        Mods.Mod old = new Mods.Mod("old", "Old", "1.0", null, null, true, null, null);
        System.out.println("[card] old record: description='" + old.description() + "' contributors=" + old.contributors()
                + " links=" + old.links() + " icon(16)=" + old.icon(16) + " bytes=" + old.iconBytes(16) + " banner=" + old.bannerBytes());
    }

    private static int len(byte[] b) {
        return b == null ? -1 : b.length;
    }
}
