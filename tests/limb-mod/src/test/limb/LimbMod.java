package test.limb;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.Limb;
import io.github.hronosin.miracle.rgct.Rgct;

/** Limbs: a static field, a final one, a private method; dead limbs; and limbs refused at registration. */
public final class LimbMod implements MiracleMod {

    static final String PLAYER = "net.minecraft.world.entity.player.Player";

    public interface Reach {
        @Limb(field = PLAYER + "#ticks")
        int limb_mod$ticks();

        @Limb(field = PLAYER + "#ticks")
        void limb_mod$ticks(int ticks);

        @Limb(field = PLAYER + "#name")
        String limb_mod$name();

        @Limb(field = PLAYER + "#name")
        void limb_mod$name(String name);          // final: a dead setter

        @Limb(method = PLAYER + "#whisper")
        String limb_mod$whisper(String s);

        @Limb(field = PLAYER + "#mana")
        int limb_mod$mana();                      // no such field: a dead limb

        @Limb(method = PLAYER + "#whisper")
        String limb_mod$shout(String s, int times);   // no such parameters

        default String limb_mod$both() {
            return limb_mod$name() + "/" + limb_mod$ticks();
        }
    }

    /** A super limb (since 1.24): Entity's describe, past Player's own. */
    public interface Ancestor {
        @Limb(superMethod = PLAYER + "#describe")
        String limb_mod$asEntity();
    }

    public interface Elsewhere {
        @Limb(field = PLAYER + "#ticks")
        int limb_mod$ticks2();
    }

    public interface Twice {
        @Limb(field = PLAYER + "#ticks", method = PLAYER + "#whisper")
        int limb_mod$what();
    }

    public interface Format {
        @Limb(field = "ticks")
        int limb_mod$what();
    }

    @Override
    public void transform(Rgct rgct) {
        switch (System.getProperty("limb.bad", "")) {
            case "elsewhere" -> rgct.target("net.minecraft.world.entity.Entity").graft(Elsewhere.class);
            case "twice" -> rgct.target(PLAYER).graft(Twice.class);
            case "format" -> rgct.target(PLAYER).graft(Format.class);
            default -> {
            }
        }
        rgct.target(PLAYER)
                .graft(Ancestor.class)
                .graft(Reach.class)
                .method("jumpFromGround")
                .atReturn(self -> {
                    Reach r = (Reach) self;
                    System.out.println("[limb] ticks=" + r.limb_mod$ticks() + " name=" + r.limb_mod$name()
                            + " whisper=" + r.limb_mod$whisper("hi") + " both=" + r.limb_mod$both());
                    System.out.println("[limb] describe=" + ((net.minecraft.world.entity.player.Player) self).describe()
                            + " as an entity=" + ((Ancestor) self).limb_mod$asEntity());
                    r.limb_mod$ticks(100);
                    System.out.println("[limb] ticks now " + r.limb_mod$ticks());
                    try {
                        r.limb_mod$name("Alex");
                    } catch (NoSuchFieldError e) {
                        System.out.println("[limb] " + e.getMessage());
                    }
                    try {
                        r.limb_mod$mana();
                    } catch (NoSuchFieldError e) {
                        System.out.println("[limb] " + e.getMessage());
                    }
                    try {
                        r.limb_mod$shout("hey", 3);
                    } catch (NoSuchMethodError e) {
                        System.out.println("[limb] " + e.getMessage());
                    }
                });
    }
}
