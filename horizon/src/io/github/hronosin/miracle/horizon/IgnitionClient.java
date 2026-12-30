package io.github.hronosin.miracle.horizon;

import net.minecraft.client.Minecraft;

/**
 * The client's clock, and what ends when the client leaves a world: the client's tasks, the
 * nebulae following entities of that world, the post effects put on its screen. A class of its
 * own: only a client has a {@code Minecraft} to ask.
 */
final class IgnitionClient {

    /** The level the last tick saw: from one to none is leaving. */
    private static Object last;

    private IgnitionClient() {
    }

    static void tick() {
        Object level = Minecraft.getInstance().level;
        if (last != null && level == null) {
            left();
        }
        last = level;
        Redshift.client().tick();
    }

    /** The client left a world (to the title screen, or on to another server). */
    static void left() {
        Redshift.client().reset();
        NebulaClient.left();
        LensingClient.left();
    }
}
