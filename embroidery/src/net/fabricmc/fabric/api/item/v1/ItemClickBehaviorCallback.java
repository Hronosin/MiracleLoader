package net.fabricmc.fabric.api.item.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.util.EventResult;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a stack clicked onto another in a menu (a
 * bundle's way), before the items' own say. The first listener not answering {@code PASS}
 * decides: {@code ALLOW} the click is handled, {@code DENY} the game goes on as usual.
 */
@FunctionalInterface
public interface ItemClickBehaviorCallback {

    Event<ItemClickBehaviorCallback> EVENT = EventFactory.createArrayBacked(ItemClickBehaviorCallback.class,
            EventFactory.invokerUntil(ItemClickBehaviorCallback.class, EventResult.PASS, EventFactory.ExceptionHandling.PROPAGATE));

    EventResult onItemClickBehavior(ItemStack slotStack, Slot slot, ItemStack carriedStack, SlotAccess carriedSlotAccess,
            ClickAction clickAction, Player player);
}
