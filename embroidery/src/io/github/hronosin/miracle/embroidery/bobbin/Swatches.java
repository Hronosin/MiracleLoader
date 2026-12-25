package io.github.hronosin.miracle.embroidery.bobbin;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;

/**
 * The variants' codecs, as Fabric API writes them: {@code {"item": ..., "components": ...}} (the
 * components left out when there are none), an item's checked as a stack's would be; a fluid's
 * the same with {@code "fluid"}; over the network, the registry id and the component patch.
 */
public final class Swatches {

    public static final Codec<ItemVariant> ITEM_CODEC = RecordCodecBuilder.<ItemVariant>create(i -> i.group(
            BuiltInRegistries.ITEM.holderByNameCodec().fieldOf("item").forGetter(ItemVariant::typeHolder),
            DataComponentPatch.CODEC.optionalFieldOf("components", DataComponentPatch.EMPTY).forGetter(ItemVariant::getComponentsPatch)
    ).apply(i, (item, patch) -> ItemVariant.of(item.value(), patch))).validate(Swatches::checked);

    public static final StreamCodec<RegistryFriendlyByteBuf, ItemVariant> ITEM_PACKET_CODEC = StreamCodec.composite(
            ByteBufCodecs.holderRegistry(Registries.ITEM), ItemVariant::typeHolder,
            DataComponentPatch.STREAM_CODEC, ItemVariant::getComponentsPatch,
            (item, patch) -> ItemVariant.of(item.value(), patch));

    public static final Codec<FluidVariant> FLUID_CODEC = RecordCodecBuilder.create(i -> i.group(
            BuiltInRegistries.FLUID.holderByNameCodec().fieldOf("fluid").forGetter(FluidVariant::typeHolder),
            DataComponentPatch.CODEC.optionalFieldOf("components", DataComponentPatch.EMPTY).forGetter(FluidVariant::getComponentsPatch)
    ).apply(i, (fluid, patch) -> FluidVariant.of(fluid.value(), patch)));

    public static final StreamCodec<RegistryFriendlyByteBuf, FluidVariant> FLUID_PACKET_CODEC = StreamCodec.composite(
            ByteBufCodecs.holderRegistry(Registries.FLUID), FluidVariant::typeHolder,
            DataComponentPatch.STREAM_CODEC, FluidVariant::getComponentsPatch,
            (fluid, patch) -> FluidVariant.of(fluid.value(), patch));

    private static volatile Method validate;

    private Swatches() {
    }

    /** The variant, if its components would make a valid stack (the game's own check, kept to itself). */
    private static DataResult<ItemVariant> checked(ItemVariant variant) {
        DataComponentMap components = PatchedDataComponentMap.fromPatch(variant.getItem().components(), variant.getComponentsPatch());
        try {
            Method m = validate;
            if (m == null) {
                m = ItemStack.class.getDeclaredMethod("validateComponents", DataComponentMap.class);
                m.setAccessible(true);
                validate = m;
            }
            return ((DataResult<?>) m.invoke(null, components)).map(ok -> variant);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Embroidery: the game's check of an item's components can't be called", e);
        }
    }
}
