package test.nest;

import net.minecraft.world.entity.Wings;

/** An interface whose abstract method takes a type the obfuscated game hasn't (since 1.49: Fabric's ResourceCondition in 26.4). */
interface Perch {
    String on(Wings w);

    default String twice(Wings w) {
        return on(w) + on(w);
    }
}
