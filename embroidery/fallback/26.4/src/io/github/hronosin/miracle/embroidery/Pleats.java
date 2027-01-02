package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.rgct.Rgct;

/** 26.4: the game's registries are frozen by their builder (the client's registries have one too). */
final class Pleats {

    /** MODIFY at the return of the game's registry builder's freeze (not the client's: Batting tells them apart). */
    static void registriesFrozen(Rgct rgct) {
        rgct.target("net.minecraft.core.registries.BuiltinRegistryBuilder").method("freeze", "()V")
                .interceptReturn(ctx -> Batting.registriesMade(ctx.self()));
    }
}
