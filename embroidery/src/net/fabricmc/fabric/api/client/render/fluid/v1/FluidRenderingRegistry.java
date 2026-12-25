package net.fabricmc.fabric.api.client.render.fluid.v1;

import io.github.hronosin.miracle.embroidery.Dyes;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;

/**
 * Miracle Embroidery's stand-in for Fabric API's: each fluid's handler and model. A model
 * registered is baked with the game's fluids, each time resources load.
 */
public final class FluidRenderingRegistry {

    private FluidRenderingRegistry() {
    }

    /** The fluid's handler: the one registered, else the default (the game's own drawing). */
    public static FluidRenderHandler get(Fluid fluid) {
        return Dyes.handler(fluid);
    }

    /** The handler registered for the fluid, or null. */
    public static FluidRenderHandler getOverride(Fluid fluid) {
        return Dyes.override(fluid);
    }

    /** {@code fluid} drawn by {@code renderer}, with {@code model}. */
    public static void register(Fluid fluid, FluidModel.Unbaked model, FluidRenderHandler renderer) {
        Dyes.register(fluid, model, renderer);
    }

    /** {@code fluid} drawn with {@code model}, by its handler (the default unless one is registered). */
    public static void register(Fluid fluid, FluidModel.Unbaked model) {
        Dyes.register(fluid, model);
    }

    /** Whether a fluid shows its overlay texture against the block's side (by default glass-like blocks and leaves). */
    public static void setBlockTransparency(Block block, boolean transparent) {
        Dyes.setBlockTransparency(block, transparent);
    }

    /** Whether the block shows a fluid's overlay: as set, else whether it's glass-like or leaves. */
    public static boolean isBlockTransparent(Block block) {
        return Dyes.isBlockTransparent(block);
    }
}
