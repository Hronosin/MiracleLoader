package net.fabricmc.fabric.api.client.render.fluid.v1;

import io.github.hronosin.miracle.embroidery.Dyes;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/**
 * Miracle Embroidery's stand-in for Fabric API's: how a fluid is drawn. The game's renderer asks
 * the one registered for the fluid ({@link FluidRenderingRegistry}) for every fluid block it draws.
 */
public interface FluidRenderHandler {

    /**
     * Draws the fluid at {@code pos} into {@code output}. By default: the renderer a mod's renderer
     * handed over ({@link FluidRendering#render}), else the game's own.
     */
    default void renderFluid(FluidRenderer fluidRenderer, BlockPos pos, BlockAndTintGetter level, FluidRenderer.Output output,
                             BlockState blockState, FluidState fluidState) {
        Dyes.renderDefault(fluidRenderer, this, level, pos, output, blockState, fluidState);
    }
}
