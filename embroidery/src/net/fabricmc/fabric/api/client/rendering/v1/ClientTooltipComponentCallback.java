package net.fabricmc.fabric.api.client.rendering.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

/**
 * Miracle Embroidery's stand-in for Fabric API's: what draws a tooltip component the game doesn't
 * know. Asked first thing in {@code ClientTooltipComponent.create(TooltipComponent)}; the first
 * listener answering non-null draws it, and the game's own code isn't run.
 */
@FunctionalInterface
public interface ClientTooltipComponentCallback {

    Event<ClientTooltipComponentCallback> EVENT = EventFactory.create(ClientTooltipComponentCallback.class,
            EventFactory.Behavior.FIRST_NON_NULL);

    /** What draws {@code data}, or null to leave it to the next listener (and then the game). */
    ClientTooltipComponent getClientComponent(TooltipComponent data);
}
