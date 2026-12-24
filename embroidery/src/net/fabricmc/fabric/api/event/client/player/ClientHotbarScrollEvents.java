package net.fabricmc.fabric.api.event.client.player;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.world.entity.player.Inventory;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the mouse wheel moving the hotbar's selected
 * slot, from {@code oldSlot} to {@code newSlot}; {@code horizontal} and {@code vertical}: the
 * scroll, as the game scaled it.
 */
public final class ClientHotbarScrollEvents {

    /** Any listener answering false (the others then not asked) keeps the slot where it is. */
    public static final Event<Allow> ALLOW = EventFactory.createArrayBacked(Allow.class,
            listeners -> (inventory, oldSlot, newSlot, horizontal, vertical) -> {
                for (Allow l : listeners) {
                    if (!l.allowScroll(inventory, oldSlot, newSlot, horizontal, vertical)) {
                        return false;
                    }
                }
                return true;
            });

    /** Allowed, about to move. */
    public static final Event<Before> BEFORE = EventFactory.createArrayBacked(Before.class,
            listeners -> (inventory, oldSlot, newSlot, horizontal, vertical) -> {
                for (Before l : listeners) {
                    l.beforeScroll(inventory, oldSlot, newSlot, horizontal, vertical);
                }
            });

    /** Moved. */
    public static final Event<After> AFTER = EventFactory.createArrayBacked(After.class,
            listeners -> (inventory, oldSlot, newSlot, horizontal, vertical) -> {
                for (After l : listeners) {
                    l.afterScroll(inventory, oldSlot, newSlot, horizontal, vertical);
                }
            });

    private ClientHotbarScrollEvents() {
    }

    @FunctionalInterface
    public interface Allow {
        boolean allowScroll(Inventory inventory, int oldSlot, int newSlot, double horizontal, double vertical);
    }

    @FunctionalInterface
    public interface Before {
        void beforeScroll(Inventory inventory, int oldSlot, int newSlot, double horizontal, double vertical);
    }

    @FunctionalInterface
    public interface After {
        void afterScroll(Inventory inventory, int oldSlot, int newSlot, double horizontal, double vertical);
    }
}
