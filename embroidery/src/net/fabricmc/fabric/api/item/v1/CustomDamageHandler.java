package net.fabricmc.fabric.api.item.v1;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Miracle Embroidery's stand-in for Fabric API's: how an item made with
 * {@code customDamage} takes damage. Answers the damage the game still applies; calling
 * {@code breakCallback} breaks the stack, and then the game applies nothing.
 */
@FunctionalInterface
public interface CustomDamageHandler {
    int hurtAndBreak(ItemStack stack, int amount, LivingEntity entity, EquipmentSlot slot, Runnable breakCallback);
}
