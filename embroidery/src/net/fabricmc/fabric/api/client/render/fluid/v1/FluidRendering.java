package net.fabricmc.fabric.api.client.render.fluid.v1;

import io.github.hronosin.miracle.embroidery.Dyes;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/** Miracle Embroidery's stand-in for Fabric API's: a fluid drawn by its handler, with another default renderer. */
public final class FluidRendering {

    private FluidRendering() {
    }

    /**
     * Has {@code handler} draw the fluid, its default ({@link FluidRenderHandler#renderFluid}'s)
     * being {@code defaultRenderer} for as long as it draws (a mod's renderer, as Sodium's, hands
     * its own over).
     */
    public static void render(FluidRenderer fluidRenderer, FluidRenderHandler handler, BlockAndTintGetter level, BlockPos pos,
                              FluidRenderer.Output output, BlockState blockState, FluidState fluidState, DefaultRenderer defaultRenderer) {
        Dyes.render(fluidRenderer, handler, level, pos, output, blockState, fluidState, defaultRenderer);
    }

    /** What draws a fluid when its handler asks for the default: by default, the game's own renderer. */
    public interface DefaultRenderer {

        default void render(FluidRenderer fluidRenderer, FluidRenderHandler handler, BlockAndTintGetter level, BlockPos pos,
                            FluidRenderer.Output output, BlockState blockState, FluidState fluidState) {
            Dyes.renderVanillaDefault(fluidRenderer, level, pos, output, blockState, fluidState);
        }
    }
}
