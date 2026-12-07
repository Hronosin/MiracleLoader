package test.ovo;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.AbOvo;
import io.github.hronosin.miracle.rgct.Henshin;
import io.github.hronosin.miracle.rgct.Limb;
import io.github.hronosin.miracle.rgct.Rgct;

import java.util.ArrayList;
import java.util.List;

/** Ab ovo: where a graft's field starts; Henshin: a limb that sets a final field. */
public final class OvoMod implements MiracleMod {

    static final String PLAYER = "net.minecraft.world.entity.player.Player";

    public interface Nest {
        int ovo_mod$lives();

        void ovo_mod$lives(int lives);

        List<String> ovo_mod$log();

        int ovo_mod$plain();

        @AbOvo("ovo_mod$lives")
        default int ovo_mod$firstLives() {
            System.out.println("[ovo] the egg hatches");
            return 3;
        }

        @AbOvo("ovo_mod$log")
        default List<String> ovo_mod$newLog() {
            List<String> log = new ArrayList<>();
            log.add("hatched");
            return log;
        }

        @Limb(field = PLAYER + "#name")
        @Henshin
        void ovo_mod$rename(String name);
    }

    public interface BadType {
        int ovo_mod$x();

        @AbOvo("ovo_mod$x")
        default long ovo_mod$startX() {
            return 1L;
        }
    }

    public interface BadName {
        @AbOvo("ovo_mod$nothing")
        default int ovo_mod$start() {
            return 1;
        }
    }

    public interface BadHenshin {
        @Henshin
        void ovo_mod$y(int y);
    }

    @Override
    public void transform(Rgct rgct) {
        switch (System.getProperty("ovo.bad", "")) {
            case "type" -> rgct.target(PLAYER).graft(BadType.class);
            case "name" -> rgct.target(PLAYER).graft(BadName.class);
            case "henshin" -> rgct.target(PLAYER).graft(BadHenshin.class);
            default -> {
            }
        }
        rgct.target(PLAYER)
                .graft(Nest.class)
                .method("jumpFromGround")
                .atReturn(self -> {
                    Nest n = (Nest) self;
                    System.out.println("[ovo] lives=" + n.ovo_mod$lives() + " log=" + n.ovo_mod$log() + " plain=" + n.ovo_mod$plain());
                    n.ovo_mod$lives(n.ovo_mod$lives() - 1);
                    System.out.println("[ovo] lives now " + n.ovo_mod$lives());
                    n.ovo_mod$rename("Alex");
                });
    }
}
