package net.fabricmc.fabric.api.item.v1;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Miracle Embroidery's stand-in for Fabric API's: which slot an item made with {@code equipmentSlot} goes to. */
@FunctionalInterface
public interface EquipmentSlotProvider {
    EquipmentSlot getEquipmentSlotForItem(LivingEntity entity, ItemStack stack);
}
