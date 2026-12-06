package test.fields;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.world.entity.player.Player;

/** Fields: harvest (reads) and sow (writes), with everything that takes a call; a scarecrow; errors. */
public final class FieldsMod implements MiracleMod {

    static final String PLAYER = "net.minecraft.world.entity.player.Player";

    @Override
    public void transform(Rgct rgct) {
        Rgct.Call health = Rgct.harvest(PLAYER, "health", "I");
        rgct.target(PLAYER)
                .method("hurt")
                .modifyResult(health, (Integer h) -> h + 1)                          // every read: +1
                .modifyArg(Rgct.sow(PLAYER, "health", "I"), 0, (Integer h) -> Math.max(h, 10))   // never below 10
                .atCall(health, 1, self -> System.out.println("[fields] about to harvest health the second time"))
                .interceptCall(Rgct.sow(PLAYER, "health", "I"), ctx -> System.out.println("[fields] sowing, locals "
                        + ctx.localNames()))
                .and()
                .method("title")
                .modifyResult(health, (Integer h) -> h);                             // never read here: warned
        if (Boolean.getBoolean("fields.scarecrow")) {
            rgct.target(PLAYER).method("jumpFromGround")
                    .wrapVoid(Rgct.sow(PLAYER, "ticks", "I"), (Integer t, Redirect.Do1<Integer> original) -> {
                        System.out.println("[fields] a scarecrow: ticks stays");   // original not called: nothing grows
                    });
        }
        if (Boolean.getBoolean("fields.redirect")) {
            rgct.target(PLAYER).method("getName")
                    .redirect(Rgct.harvest(PLAYER, "name", "Ljava/lang/String;"), (Player p) -> "Alex");
        }
        switch (System.getProperty("fields.bad", "")) {
            case "type" -> Rgct.harvest(PLAYER, "health", "V");
            case "void" -> rgct.target(PLAYER).method("hurt")
                    .wrap(Rgct.sow(PLAYER, "health", "I"), (Player p, Integer h, Redirect.Call2<Player, Integer, Object> o) -> null);
            default -> {
            }
        }
    }
}
