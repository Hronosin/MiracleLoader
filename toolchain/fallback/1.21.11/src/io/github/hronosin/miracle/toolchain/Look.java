package io.github.hronosin.miracle.toolchain;

import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

import java.util.function.Function;
import java.util.function.Supplier;

/** 1.21.11: the game's default for models is entityCutoutNoCull (26.x renamed it entityCutout). */
final class Look {

    private Look() {
    }

    static Function<Identifier, RenderType> of(Being<?> being) {
        Supplier<Function<Identifier, ?>> look = being.look;
        if (look == null) {
            return RenderTypes::entityCutoutNoCull;
        }
        Function<Identifier, ?> types = look.get();
        return texture -> (RenderType) types.apply(texture);
    }
}
