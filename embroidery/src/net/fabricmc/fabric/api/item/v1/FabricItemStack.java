package net.fabricmc.fabric.api.item.v1;

import io.github.hronosin.miracle.embroidery.Trims;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * Miracle Embroidery's stand-in for Fabric API's face of a stack ({@code ItemStack}, which
 * Embroidery makes implement it): its item's answers, for this stack.
 */
public interface FabricItemStack {

    default ItemStackTemplate getCraftingRemainder() {
        ItemStack self = (ItemStack) (Object) this;
        return Trims.Faces.remainder(self.getItem(), self);
    }

    /** {@link EnchantmentEvents#ALLOW_ENCHANTING} first; with no say there, the item's. */
    default boolean canBeEnchantedWith(Holder<Enchantment> enchantment, EnchantingContext context) {
        return Trims.Faces.stackEnchantable((ItemStack) (Object) this, enchantment, context);
    }

    default String getCreatorNamespace() {
        ItemStack self = (ItemStack) (Object) this;
        return Trims.Faces.creatorNamespace(self.getItem(), self);
    }
}
