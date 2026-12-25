package net.fabricmc.fabric.api.transfer.v1.fluid;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.Optional;

/** Miracle Embroidery's stand-in for Fabric API's: what a fluid is like, for its variants. */
public interface FluidVariantAttributeHandler {

    /** The fluid's block's name; for a fluid without a block, {@code block.<namespace>.<path>}. */
    default Component getName(FluidVariant fluidVariant) {
        Block block = fluidVariant.getFluid().defaultFluidState().createLegacyBlock().getBlock();
        if (!fluidVariant.isBlank() && block == Blocks.AIR) {
            return Component.translatable(Util.makeDescriptionId("block", BuiltInRegistries.FLUID.getKey(fluidVariant.getFluid())));
        }
        return block.getName();
    }

    default Component getColoredName(FluidVariant fluidVariant) {
        return getName(fluidVariant).copy().withColor(getAssociatedColor(fluidVariant));
    }

    /** An RGB color for the fluid's name, -1 for none. */
    default int getAssociatedColor(FluidVariant fluidVariant) {
        return -1;
    }

    default Optional<SoundEvent> getFillSound(FluidVariant variant) {
        return Optional.empty();
    }

    default Optional<SoundEvent> getEmptySound(FluidVariant variant) {
        return Optional.empty();
    }

    /** From 0 to 15. */
    default int getLightEmission(FluidVariant variant) {
        return variant.getFluid().defaultFluidState().createLegacyBlock().getLightEmission();
    }

    /** In kelvin, 0 or more. */
    default int getTemperature(FluidVariant variant) {
        return FluidConstants.WATER_TEMPERATURE;
    }

    /** More than 0; {@code level} may be null. */
    default int getViscosity(FluidVariant variant, Level level) {
        return FluidConstants.WATER_VISCOSITY;
    }

    default boolean isLighterThanAir(FluidVariant variant) {
        return false;
    }
}
