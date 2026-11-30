package test.graft;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.Rgct;

/** Grafts Jumps onto the game's Entity and uses it from a hook on Player, a subclass. */
public final class GraftMod implements MiracleMod {

    @Override
    public void transform(Rgct rgct) {
        rgct.target("net.minecraft.world.entity.Entity").graft(Jumps.class);
        rgct.target("net.minecraft.world.entity.player.Player")
                .method("jumpFromGround")
                .atReturn(self -> {
                    Jumps j = (Jumps) self;
                    if (j.graft_mod$tag() == null) {
                        j.graft_mod$tag("hero");
                    }
                    j.graft_mod$jump();
                    j.graft_mod$jump();
                    j.graft_mod$far(1L << 40);
                    j.graft_mod$height(1.25);
                    System.out.println("[graft-mod] jumps=" + j.graft_mod$jumps() + " tag=" + j.graft_mod$tag()
                            + " far=" + j.graft_mod$far() + " height=" + j.graft_mod$height() + " seen=" + j.graft_mod$seen()
                            + " entity=" + (self instanceof Jumps) + " via " + self.getClass().getSuperclass().getSimpleName());
                });
    }
}
