package test.nest;

import net.minecraft.world.entity.player.Player;

/** In this version's types: the abstract method replaced, not a second one beside it. */
interface Perch {
    String on(Player p);

    default String twice(Player p) {
        return on(p) + on(p);
    }
}
