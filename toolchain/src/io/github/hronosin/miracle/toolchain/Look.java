package io.github.hronosin.miracle.toolchain;

import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

import java.util.function.Function;
import java.util.function.Supplier;

/** The render types a sculpted being is drawn with: its own (Lensing), or the game's default for models. */
final class Look {

    private Look() {
    }

    static Function<Identifier, RenderType> of(Being<?> being) {
        Supplier<Function<Identifier, ?>> look = being.look;
        if (look == null) {
            return RenderTypes::entityCutout;          // what EntityModel(ModelPart) uses in 26.x
        }
        Function<Identifier, ?> types = look.get();
        return texture -> (RenderType) types.apply(texture);
    }
}
