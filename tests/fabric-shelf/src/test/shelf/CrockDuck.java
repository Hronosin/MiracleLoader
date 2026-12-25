package test.shelf;

import net.minecraft.world.level.Crock;

/**
 * A duck interface a class mixin answers with its abstract @Accessor and @Invoker methods
 * (Lithium's InventoryAccessors and LithiumInventory): the target's own field and method.
 */
public interface CrockDuck {
    String shelfmod$seen();

    void shelfmod$setSeen(String seen);

    Crock shelfmod$copy();
}
