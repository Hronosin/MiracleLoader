package net.fabricmc.fabric.api.transfer.v1.item;

import io.github.hronosin.miracle.embroidery.bobbin.Bobbin;
import net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup;
import net.fabricmc.fabric.api.lookup.v1.item.ItemApiLookup;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;

/**
 * Miracle Embroidery's stand-in for Fabric API's: where items are kept, in the world by side and
 * in items. Containers (double chests whole, a worldly container by its faces), composters, shulker
 * boxes and bundles answer as Fabric's do.
 */
public final class ItemStorage {

    public static final BlockApiLookup<Storage<ItemVariant>, Direction> SIDED =
            BlockApiLookup.get(Identifier.fromNamespaceAndPath("fabric", "sided_item_storage"), Storage.asClass(), Direction.class);

    public static final ItemApiLookup<Storage<ItemVariant>, ContainerItemContext> ITEM =
            ItemApiLookup.get(Identifier.fromNamespaceAndPath("fabric", "item_storage"), Storage.asClass(), ContainerItemContext.class);

    static {
        Bobbin.wind();
    }

    private ItemStorage() {
    }
}
