package io.github.hronosin.miracle.embroidery.bobbin;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.lookup.v1.item.ItemApiLookup;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributeHandler;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.BlankVariantView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.ExtractionOnlyStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.InsertionOnlyStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;

/**
 * Fluids in items, as Fabric API keeps them: buckets, water bottles and potions; the combined
 * item providers; the vanilla fluids' attributes. The game's fluid API differs between versions
 * (26.4 names a bucket by its key, and a still fluid by its state): asked by reflection, once.
 */
public final class Vessels {

    private Vessels() {
    }

    /** Where the game keeps what differs, found once. */
    private static final class Inside {
        static final Method GET_BUCKET = method(Fluid.class, "getBucket");
        static final Method GET_SOURCE = method(FlowingFluid.class, "getSource");
        static final Field CONTENT = field();

        static Method method(Class<?> c, String name) {
            try {
                return c.getMethod(name);
            } catch (NoSuchMethodException e) {
                throw new IllegalStateException("Embroidery: " + c.getSimpleName() + " has no " + name, e);
            }
        }

        static Field field() {
            try {
                Field f = BucketItem.class.getDeclaredField("content");
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException e) {
                throw new IllegalStateException("Embroidery: a bucket has no content", e);
            }
        }
    }

    /** The still fluid of a flowing one. */
    public static Fluid stillOf(FlowingFluid flowing) {
        Object source = call(Inside.GET_SOURCE, flowing);
        return source instanceof FluidState state ? state.getType() : (Fluid) source;
    }

    /** The bucket item of a fluid (air if none). */
    public static Item bucketOf(Fluid fluid) {
        Object bucket = call(Inside.GET_BUCKET, fluid);
        if (bucket instanceof ResourceKey<?> key) {
            return BuiltInRegistries.ITEM.getValueOrThrow(key.cast(net.minecraft.core.registries.Registries.ITEM).orElseThrow());
        }
        return (Item) bucket;
    }

    /** The fluid a bucket item holds, or null. */
    public static Fluid contentOf(BucketItem bucket) {
        try {
            return (Fluid) Inside.CONTENT.get(bucket);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object call(Method m, Object on) {
        try {
            return m.invoke(on);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Embroidery: " + m.getName() + " failed", e);
        }
    }

    /** An event of combined providers: what they find, as one storage; for an item, the general ones after its own. */
    public static Event<FluidStorage.CombinedItemApiProvider> combinedEvent(boolean appendGeneral) {
        return EventFactory.createArrayBacked(FluidStorage.CombinedItemApiProvider.class, providers -> context -> {
            List<Storage<FluidVariant>> found = new ArrayList<>();
            for (FluidStorage.CombinedItemApiProvider provider : providers) {
                Storage<FluidVariant> storage = provider.find(context);
                if (storage != null) {
                    found.add(storage);
                }
            }
            if (!found.isEmpty() && appendGeneral) {
                Storage<FluidVariant> general = FluidStorage.GENERAL_COMBINED_PROVIDER.invoker().find(context);
                if (general != null) {
                    found.add(general);
                }
            }
            return found.isEmpty() ? null : new CombinedStorage<>(found);
        });
    }

    /** The item's combined providers, registered for it the first time; refused if it has another provider. */
    public static Event<FluidStorage.CombinedItemApiProvider> combinedFor(Item item) {
        if (FluidStorage.ITEM.getProvider(item) == null) {
            FluidStorage.ITEM.registerForItems(new Combined(), item);
        }
        if (FluidStorage.ITEM.getProvider(item) instanceof Combined combined) {
            return combined.event;
        }
        throw new IllegalStateException(String.format("An incompatible provider was already registered for item %s. Provider: %s.",
                item, FluidStorage.ITEM.getProvider(item)));
    }

    /** The provider of an item with combined providers. */
    private static final class Combined implements ItemApiLookup.ItemApiProvider<Storage<FluidVariant>, ContainerItemContext> {
        final Event<FluidStorage.CombinedItemApiProvider> event = combinedEvent(true);

        @Override
        public Storage<FluidVariant> find(ItemStack stack, ContainerItemContext context) {
            if (!context.getItemVariant().matches(stack)) {
                throw new IllegalArgumentException(String.format("Query stack %s and ContainerItemContext variant %s don't match.",
                        stack, context.getItemVariant()));
            }
            return event.invoker().find(context);
        }
    }

    /** A full bucket of the game's: its fluid, a bucket of it, leaving the empty bucket. */
    static Storage<FluidVariant> fullBucket(ContainerItemContext context) {
        if (context.getItemVariant().getItem() instanceof BucketItem bucket) {
            Fluid fluid = contentOf(bucket);
            if (fluid != null && bucketOf(fluid) == bucket) {
                return new net.fabricmc.fabric.api.transfer.v1.fluid.base.FullItemFluidStorage(context, Items.BUCKET, FluidVariant.of(fluid),
                        FluidConstants.BUCKET);
            }
        }
        return null;
    }

    /** A water bottle made of an empty one. */
    static ItemVariant waterBottle(ItemVariant empty) {
        ItemStack stack = empty.toStack();
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.WATER));
        return ItemVariant.of(Items.POTION, stack.getComponentsPatch());
    }

    /** The empty bucket: takes a bucket of any fluid that has a bucket item. */
    static final class EmptyBucket implements InsertionOnlyStorage<FluidVariant> {
        private static final StorageView<FluidVariant> BLANK = new BlankVariantView<>(FluidVariant.blank(), FluidConstants.BUCKET);
        private final ContainerItemContext context;

        EmptyBucket(ContainerItemContext context) {
            this.context = context;
        }

        @Override
        public long insert(FluidVariant resource, long maxAmount, TransactionContext transaction) {
            StoragePreconditions.notBlankNotNegative(resource, maxAmount);
            if (!context.getItemVariant().isOf(Items.BUCKET)) {
                return 0;
            }
            Item full = bucketOf(resource.getFluid());
            if (full instanceof BucketItem bucket && resource.isOf(contentOf(bucket)) && maxAmount >= FluidConstants.BUCKET) {
                ItemVariant filled = ItemVariant.of(full, context.getItemVariant().getComponentsPatch());
                if (context.exchange(filled, 1, transaction) == 1) {
                    return FluidConstants.BUCKET;
                }
            }
            return 0;
        }

        @Override
        public Iterator<StorageView<FluidVariant>> iterator() {
            return Bobbin.once(BLANK);
        }

        @Override
        public String toString() {
            return "EmptyBucketStorage[" + context + "]";
        }
    }

    /** A water bottle: its water, all at once, leaving the glass bottle. */
    static final class WaterPotion implements ExtractionOnlyStorage<FluidVariant>, SingleSlotStorage<FluidVariant> {
        private static final FluidVariant WATER = FluidVariant.of(Fluids.WATER);
        private final ContainerItemContext context;

        private WaterPotion(ContainerItemContext context) {
            this.context = context;
        }

        static WaterPotion find(ContainerItemContext context) {
            return isWater(context.getItemVariant()) ? new WaterPotion(context) : null;
        }

        private static boolean isWater(ItemVariant variant) {
            if (!variant.isOf(Items.POTION)) {
                return false;
            }
            PotionContents contents = variant.getComponents().getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
            return contents.potion().orElse(null) == Potions.WATER;
        }

        private boolean isWater() {
            return isWater(context.getItemVariant());
        }

        private ItemVariant emptied() {
            ItemStack stack = context.getItemVariant().toStack();
            stack.set(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
            return ItemVariant.of(Items.GLASS_BOTTLE, stack.getComponentsPatch());
        }

        @Override
        public long extract(FluidVariant resource, long maxAmount, TransactionContext transaction) {
            StoragePreconditions.notBlankNotNegative(resource, maxAmount);
            if (!isWater()) {
                return 0;
            }
            if (resource.equals(WATER) && maxAmount >= FluidConstants.BOTTLE && context.exchange(emptied(), 1, transaction) == 1) {
                return FluidConstants.BOTTLE;
            }
            return 0;
        }

        @Override
        public boolean isResourceBlank() {
            return getResource().isBlank();
        }

        @Override
        public FluidVariant getResource() {
            return isWater() ? WATER : FluidVariant.blank();
        }

        @Override
        public long getAmount() {
            return isWater() ? FluidConstants.BOTTLE : 0;
        }

        @Override
        public long getCapacity() {
            return getAmount();
        }

        @Override
        public String toString() {
            return "WaterPotionStorage[" + context + "]";
        }
    }

    /** Water's attributes: blue, a bucket's empty sound. */
    static final class Water implements FluidVariantAttributeHandler {
        @Override
        public int getAssociatedColor(FluidVariant variant) {
            return TextColor.BLUE.getValue();
        }

        @Override
        public Optional<SoundEvent> getEmptySound(FluidVariant variant) {
            return Optional.of(SoundEvents.BUCKET_EMPTY);
        }
    }

    /** Lava's: red, its own sounds, hot, and thick (less so where it's fast). */
    static final class Lava implements FluidVariantAttributeHandler {
        @Override
        public int getAssociatedColor(FluidVariant variant) {
            return TextColor.RED.getValue();
        }

        @Override
        public Optional<SoundEvent> getFillSound(FluidVariant variant) {
            return Optional.of(SoundEvents.BUCKET_FILL_LAVA);
        }

        @Override
        public Optional<SoundEvent> getEmptySound(FluidVariant variant) {
            return Optional.of(SoundEvents.BUCKET_EMPTY_LAVA);
        }

        @Override
        public int getTemperature(FluidVariant variant) {
            return FluidConstants.LAVA_TEMPERATURE;
        }

        @Override
        public int getViscosity(FluidVariant variant, Level level) {
            if (level != null && level.environmentAttributes().getDimensionValue(EnvironmentAttributes.FAST_LAVA)) {
                return FluidConstants.LAVA_VISCOSITY_NETHER;
            }
            return FluidConstants.LAVA_VISCOSITY;
        }
    }
}
