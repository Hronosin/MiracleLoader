package net.fabricmc.fabric.api.transfer.v1.item;

import com.mojang.serialization.Codec;
import io.github.hronosin.miracle.embroidery.bobbin.ItemSwatch;
import io.github.hronosin.miracle.embroidery.bobbin.Swatches;
import net.fabricmc.fabric.api.transfer.v1.storage.TransferVariant;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;

import java.util.Objects;

/**
 * Miracle Embroidery's stand-in for Fabric API's: an item with its component changes, without a
 * count; unchanging, equal by value. The blank one is air.
 */
public interface ItemVariant extends TransferVariant<Item> {

    Codec<ItemVariant> CODEC = Swatches.ITEM_CODEC;

    StreamCodec<RegistryFriendlyByteBuf, ItemVariant> PACKET_CODEC = Swatches.ITEM_PACKET_CODEC;

    static ItemVariant blank() {
        return of(Items.AIR);
    }

    /** The stack's item and component changes; its count left out. */
    static ItemVariant of(ItemStack stack) {
        return of(stack.getItem(), stack.getComponentsPatch());
    }

    static ItemVariant of(ItemLike item) {
        return of(item, DataComponentPatch.EMPTY);
    }

    static ItemVariant of(ItemLike item, DataComponentPatch components) {
        return ItemSwatch.of(item.asItem(), components);
    }

    /** Whether the stack is of this item, with these component changes. */
    default boolean matches(ItemStack stack) {
        return isOf(stack.getItem()) && Objects.equals(stack.getComponentsPatch(), getComponentsPatch());
    }

    default Item getItem() {
        return getObject();
    }

    @Override
    @SuppressWarnings("deprecation") // as Fabric's: the registry's own holder
    default Holder<Item> typeHolder() {
        return getItem().builtInRegistryHolder();
    }

    default ItemStack toStack() {
        return toStack(1);
    }

    /** A new stack of {@code count}; the empty one if this is blank. */
    default ItemStack toStack(int count) {
        if (isBlank()) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(typeHolder(), count, getComponentsPatch());
    }

    @Override
    ItemVariant withComponents(DataComponentPatch changes);
}
