package net.fabricmc.fabric.api.transfer.v1.client.fluid;

import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Blocks;

import java.util.List;

/** Miracle Embroidery's stand-in for Fabric API's: how a fluid's variants are drawn and described (client only). */
public interface FluidVariantRenderHandler {

    /** Lines after the name in a tooltip; none by default. */
    default void appendTooltip(FluidVariant fluidVariant, List<Component> tooltip, TooltipFlag tooltipFlag) {
    }

    /** The fluid's tint, as its model gives it (in the world if a place is given); -1 for none. */
    default int getColor(FluidVariant fluidVariant, BlockAndTintGetter view, BlockPos pos) {
        FluidModel model = Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(fluidVariant.getFluid().defaultFluidState());
        BlockTintSource tint = model.tintSource();
        if (tint == null) {
            return -1;
        }
        if (view != null && pos != null) {
            return tint.colorInWorld(Blocks.AIR.defaultBlockState(), view, pos);
        }
        return tint.color(Blocks.AIR.defaultBlockState());
    }
}
