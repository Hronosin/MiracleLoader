package net.fabricmc.fabric.api.client.item.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** Miracle Embroidery's stand-in for Fabric API's: a stack's tooltip lines, once the game has made them, to change. */
@FunctionalInterface
public interface ItemTooltipCallback {

    Event<ItemTooltipCallback> EVENT = EventFactory.create(ItemTooltipCallback.class);

    void getTooltip(ItemStack stack, Item.TooltipContext tooltipContext, TooltipFlag tooltipType, List<Component> lines);
}
