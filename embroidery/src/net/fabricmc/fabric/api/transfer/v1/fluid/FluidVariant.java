package net.fabricmc.fabric.api.transfer.v1.fluid;

import com.mojang.serialization.Codec;
import io.github.hronosin.miracle.embroidery.bobbin.FluidSwatch;
import io.github.hronosin.miracle.embroidery.bobbin.Swatches;
import net.fabricmc.fabric.api.transfer.v1.storage.TransferVariant;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a still fluid with its component changes;
 * unchanging, equal by value. The blank one is the empty fluid.
 */
public interface FluidVariant extends TransferVariant<Fluid> {

    Codec<FluidVariant> CODEC = Swatches.FLUID_CODEC;

    StreamCodec<RegistryFriendlyByteBuf, FluidVariant> PACKET_CODEC = Swatches.FLUID_PACKET_CODEC;

    static FluidVariant blank() {
        return of(Fluids.EMPTY);
    }

    static FluidVariant of(Fluid fluid) {
        return of(fluid, DataComponentPatch.EMPTY);
    }

    /** A flowing fluid is taken as its still one. */
    static FluidVariant of(Fluid fluid, DataComponentPatch components) {
        return FluidSwatch.of(fluid, components);
    }

    default Fluid getFluid() {
        return getObject();
    }

    @Override
    @SuppressWarnings("deprecation") // as Fabric's: the registry's own holder
    default Holder<Fluid> typeHolder() {
        return getFluid().builtInRegistryHolder();
    }

    @Override
    FluidVariant withComponents(DataComponentPatch changes);
}
