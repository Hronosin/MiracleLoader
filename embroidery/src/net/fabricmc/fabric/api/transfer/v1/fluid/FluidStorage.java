package net.fabricmc.fabric.api.transfer.v1.fluid;

import io.github.hronosin.miracle.embroidery.bobbin.Bobbin;
import io.github.hronosin.miracle.embroidery.bobbin.Vessels;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup;
import net.fabricmc.fabric.api.lookup.v1.item.ItemApiLookup;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

/**
 * Miracle Embroidery's stand-in for Fabric API's: where fluids are kept, in the world by side
 * (cauldrons answer) and in items (buckets, water bottles and potions answer), the item providers
 * combinable, as Fabric's are.
 */
public final class FluidStorage {

    public static final BlockApiLookup<Storage<FluidVariant>, Direction> SIDED =
            BlockApiLookup.get(Identifier.fromNamespaceAndPath("fabric", "sided_fluid_storage"), Storage.asClass(), Direction.class);

    public static final ItemApiLookup<Storage<FluidVariant>, ContainerItemContext> ITEM =
            ItemApiLookup.get(Identifier.fromNamespaceAndPath("fabric", "fluid_storage"), Storage.asClass(), ContainerItemContext.class);

    /** Asked for any item, after the item's own combined providers (and for those with none). */
    public static final Event<CombinedItemApiProvider> GENERAL_COMBINED_PROVIDER = Vessels.combinedEvent(false);

    static {
        Bobbin.wind();
    }

    private FluidStorage() {
    }

    /** The item's combined providers: what all of them find, taken as one storage. */
    public static Event<CombinedItemApiProvider> combinedItemApiProvider(Item item) {
        return Vessels.combinedFor(item);
    }

    @FunctionalInterface
    public interface CombinedItemApiProvider {
        /** The storage of the context's item, or null. */
        Storage<FluidVariant> find(ContainerItemContext context);
    }
}
