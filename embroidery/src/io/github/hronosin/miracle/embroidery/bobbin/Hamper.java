package io.github.hronosin.miracle.embroidery.bobbin;

import com.google.common.collect.MapMaker;
import com.mojang.serialization.DataResult;
import net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedSlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.ExtractionOnlyStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.InsertionOnlyStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.math.Fraction;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Items kept in blocks and items, as Fabric API keeps them: the composter (compost in from above,
 * bone meal out from below), shulker boxes' contents, bundles' contents.
 */
public final class Hamper {

    private Hamper() {
    }

    /** What the game keeps to itself, found once. */
    private static final class Inside {
        static final Field CONTAINER_ITEMS;
        static final Method BUNDLE_WEIGHT;

        static {
            try {
                CONTAINER_ITEMS = ItemContainerContents.class.getDeclaredField("items");
                CONTAINER_ITEMS.setAccessible(true);
                BUNDLE_WEIGHT = BundleContents.class.getDeclaredMethod("getWeight", ItemInstance.class);
                BUNDLE_WEIGHT.setAccessible(true);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Embroidery: the game's item contents can't be read", e);
            }
        }
    }

    // --- the composter

    private record Place(Level level, BlockPos pos) {
        BlockState state() {
            return level.getBlockState(pos);
        }

        void set(BlockState state) {
            level.setBlockAndUpdate(pos, state);
        }

        @Override
        public String toString() {
            return Hems.forGlobalPos(level, pos);
        }
    }

    private static final Map<Place, Composter> COMPOSTERS = new MapMaker().concurrencyLevel(1).weakValues().makeMap();

    /** The composter's top (from above) or bottom (from below); null from the sides. */
    public static Storage<ItemVariant> composter(Level level, BlockPos pos, Direction direction) {
        if (direction == null || !direction.getAxis().isVertical()) {
            return null;
        }
        Composter composter = COMPOSTERS.computeIfAbsent(new Place(level, pos.immutable()), Composter::new);
        return direction == Direction.UP ? composter.top : composter.bottom;
    }

    /** What a composter will do once the transaction commits: compost one item, or give its bone meal. */
    private record Pending(ResolvableInt compost, boolean boneMeal) {
        static final Pending NONE = new Pending(null, false);
        static final Pending BONE_MEAL = new Pending(null, true);
    }

    private static final class Composter extends SnapshotParticipant<Pending> {
        private final Place place;
        private Pending pending = Pending.NONE;
        final Top top = new Top();
        final Bottom bottom = new Bottom();

        Composter(Place place) {
            this.place = place;
        }

        @Override
        protected Pending createSnapshot() {
            return pending;
        }

        @Override
        protected void readSnapshot(Pending snapshot) {
            pending = snapshot;
        }

        @Override
        protected void onFinalCommit() {
            if (pending.boneMeal()) {
                BlockState state = place.state().setValue(ComposterBlock.LEVEL, 0);
                place.set(state);
                place.level().gameEvent(GameEvent.BLOCK_CHANGE, place.pos(), GameEvent.Context.of(state));
                place.level().playSound(null, place.pos(), SoundEvents.COMPOSTER_EMPTY, SoundSource.BLOCKS, 1.0F, 1.0F);
            } else if (pending.compost() != null && place.level() instanceof ServerLevel level) {
                BlockState state = place.state();
                int layers = layers(level, place.pos(), state, pending.compost());
                boolean added = layers > 0;
                if (added) {
                    int newLevel = Math.clamp(state.getValue(ComposterBlock.LEVEL) + layers, 0, 7);
                    BlockState newState = state.setValue(ComposterBlock.LEVEL, newLevel);
                    place.set(newState);
                    level.gameEvent(GameEvent.BLOCK_CHANGE, place.pos(), GameEvent.Context.of(newState));
                    if (newLevel == 7) {
                        level.scheduleTick(place.pos(), state.getBlock(), 20);
                    }
                }
                level.levelEvent(1500, place.pos(), added ? 1 : 0);
            }
            pending = Pending.NONE;
        }

        private static int layers(ServerLevel level, BlockPos pos, BlockState state, ResolvableInt compost) {
            LootContext context = new LootContext.Builder(new LootParams.Builder(level)
                    .withParameter(LootContextParams.BLOCK_STATE, state)
                    .withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(pos))
                    .create(LootContextParamSets.BLOCK_INTERACT)).create(Optional.empty());
            return compost.get(context, 0);
        }

        /** From above: one item that composts, at a time. */
        final class Top implements InsertionOnlyStorage<ItemVariant> {
            @Override
            public long insert(ItemVariant resource, long maxAmount, TransactionContext transaction) {
                StoragePreconditions.notBlankNotNegative(resource, maxAmount);
                if (maxAmount < 1 || pending != Pending.NONE || place.state().getValue(ComposterBlock.LEVEL) >= 7) {
                    return 0;
                }
                var compostable = resource.getComponents().get(DataComponents.COMPOSTABLE);
                if (compostable == null || !(place.level() instanceof ServerLevel)) {
                    return 0;
                }
                updateSnapshots(transaction);
                pending = new Pending(compostable.layers(), false);
                return 1;
            }

            @Override
            public String toString() {
                return "ComposterWrapper[" + place + "/top]";
            }
        }

        /** From below: the bone meal of a full composter. */
        final class Bottom implements ExtractionOnlyStorage<ItemVariant>, SingleSlotStorage<ItemVariant> {
            private static final ItemVariant BONE_MEAL = ItemVariant.of(Items.BONE_MEAL);

            private boolean hasBoneMeal() {
                return pending == Pending.NONE && place.state().getValue(ComposterBlock.LEVEL) == 8;
            }

            @Override
            public long extract(ItemVariant resource, long maxAmount, TransactionContext transaction) {
                StoragePreconditions.notBlankNotNegative(resource, maxAmount);
                if (maxAmount < 1 || !resource.equals(BONE_MEAL) || !hasBoneMeal()) {
                    return 0;
                }
                updateSnapshots(transaction);
                pending = Pending.BONE_MEAL;
                return 1;
            }

            @Override
            public boolean isResourceBlank() {
                return getResource().isBlank();
            }

            @Override
            public ItemVariant getResource() {
                return BONE_MEAL;
            }

            @Override
            public long getAmount() {
                return hasBoneMeal() ? 1 : 0;
            }

            @Override
            public long getCapacity() {
                return 1;
            }

            @Override
            public String toString() {
                return "ComposterWrapper[" + place + "/bottom]";
            }
        }
    }

    // --- shulker boxes

    /** An item's container contents (a shulker box's), {@code size} slots of them. */
    public static Storage<ItemVariant> containerContents(ContainerItemContext context, int size) {
        return new Contents(context, size);
    }

    private static final class Contents extends CombinedSlottedStorage<ItemVariant, SingleSlotStorage<ItemVariant>> {
        private final ContainerItemContext context;
        private final Item original;

        Contents(ContainerItemContext context, int size) {
            super(Collections.emptyList());
            this.context = context;
            this.original = context.getItemVariant().getItem();
            List<SingleSlotStorage<ItemVariant>> slots = new ArrayList<>(size);
            for (int i = 0; i < size; i++) {
                slots.add(new Slot(i));
            }
            this.parts = Collections.unmodifiableList(slots);
        }

        private boolean valid() {
            return context.getItemVariant().getItem() == original;
        }

        private ItemContainerContents container() {
            return context.getItemVariant().getComponents().getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
        }

        @SuppressWarnings("unchecked")
        private static List<Optional<ItemStackTemplate>> items(ItemContainerContents contents) {
            try {
                return (List<Optional<ItemStackTemplate>>) Inside.CONTAINER_ITEMS.get(contents);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }

        final class Slot implements SingleSlotStorage<ItemVariant> {
            private final int slot;

            Slot(int slot) {
                this.slot = slot;
            }

            private ItemStack getStack() {
                List<Optional<ItemStackTemplate>> items = items(container());
                if (items.size() <= slot) {
                    return ItemStack.EMPTY;
                }
                return items.get(slot).map(ItemStackTemplate::create).orElse(ItemStack.EMPTY);
            }

            private boolean setStack(ItemStack stack, TransactionContext transaction) {
                List<ItemStack> list = new ArrayList<>(container().itemCopies().toList());
                while (list.size() <= slot) {
                    list.add(ItemStack.EMPTY);
                }
                list.set(slot, stack);
                DataComponentPatch patch = DataComponentPatch.builder().set(DataComponents.CONTAINER, ItemContainerContents.fromItems(list)).build();
                return context.exchange(context.getItemVariant().withComponents(patch), 1, transaction) == 1;
            }

            @Override
            public long insert(ItemVariant resource, long maxAmount, TransactionContext transaction) {
                StoragePreconditions.notBlankNotNegative(resource, maxAmount);
                if (!valid()) {
                    return 0;
                }
                ItemStack stack = getStack();
                if ((resource.matches(stack) || stack.isEmpty()) && resource.getItem().canFitInsideContainerItems()) {
                    int inserted = (int) Math.min(maxAmount, ItemSwatch.maxStackSize(resource) - stack.getCount());
                    if (inserted > 0) {
                        stack = stack.copy();
                        if (stack.isEmpty()) {
                            stack = resource.toStack(inserted);
                        } else {
                            stack.grow(inserted);
                        }
                        return setStack(stack, transaction) ? inserted : 0;
                    }
                }
                return 0;
            }

            @Override
            public long extract(ItemVariant resource, long maxAmount, TransactionContext transaction) {
                StoragePreconditions.notBlankNotNegative(resource, maxAmount);
                if (!valid()) {
                    return 0;
                }
                ItemStack stack = getStack();
                if (resource.matches(stack)) {
                    int extracted = (int) Math.min(stack.getCount(), maxAmount);
                    if (extracted > 0) {
                        stack = stack.copy();
                        stack.shrink(extracted);
                        return setStack(stack, transaction) ? extracted : 0;
                    }
                }
                return 0;
            }

            @Override
            public boolean isResourceBlank() {
                return getStack().isEmpty();
            }

            @Override
            public ItemVariant getResource() {
                return ItemVariant.of(getStack());
            }

            @Override
            public long getAmount() {
                return getStack().getCount();
            }

            @Override
            public long getCapacity() {
                return getStack().getMaxStackSize();
            }

            @Override
            public String toString() {
                return "ContainerSlotWrapper[%s#%d]".formatted(context.getItemVariant(), slot);
            }
        }
    }

    // --- bundles

    public static Storage<ItemVariant> bundle(ContainerItemContext context) {
        return new Bundle(context);
    }

    private static final class Bundle implements Storage<ItemVariant> {
        private final ContainerItemContext context;
        private final Item original;
        private final List<BundleSlot> cache = new ArrayList<>();
        private List<StorageView<ItemVariant>> slots = List.of();

        Bundle(ContainerItemContext context) {
            this.context = context;
            this.original = context.getItemVariant().getItem();
        }

        private boolean valid() {
            return context.getItemVariant().getItem() == original;
        }

        BundleContents contents() {
            return context.getItemVariant().getComponents().getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY);
        }

        private boolean update(DataComponentPatch patch, TransactionContext transaction) {
            return context.exchange(context.getItemVariant().withComponents(patch), 1, transaction) > 0;
        }

        @Override
        public long insert(ItemVariant resource, long maxAmount, TransactionContext transaction) {
            StoragePreconditions.notBlankNotNegative(resource, maxAmount);
            if (!valid()) {
                return 0;
            }
            ItemStack stack = resource.toStack((int) Math.min(maxAmount, Integer.MAX_VALUE));
            if (!BundleContents.canItemBeInBundle(stack)) {
                return 0;
            }
            BundleContents.Mutable mutable = contents().asMutable();
            int inserted = mutable.tryInsert(stack);
            if (inserted == 0) {
                return 0;
            }
            DataComponentPatch patch = DataComponentPatch.builder().set(DataComponents.BUNDLE_CONTENTS, mutable.toImmutable()).build();
            return update(patch, transaction) ? inserted : 0;
        }

        @Override
        public long extract(ItemVariant resource, long maxAmount, TransactionContext transaction) {
            StoragePreconditions.notNegative(maxAmount);
            if (!valid()) {
                return 0;
            }
            resize();
            long amount = 0;
            for (StorageView<ItemVariant> slot : slots) {
                amount += slot.extract(resource, maxAmount - amount, transaction);
                if (amount == maxAmount) {
                    break;
                }
            }
            return amount;
        }

        @Override
        public Iterator<StorageView<ItemVariant>> iterator() {
            resize();
            return slots.iterator();
        }

        private void resize() {
            int size = contents().size();
            if (size != slots.size()) {
                while (cache.size() < size) {
                    cache.add(new BundleSlot(cache.size()));
                }
                slots = Collections.unmodifiableList(new ArrayList<>(cache.subList(0, size)));
            }
        }

        private static Fraction weightOf(DataResult<Fraction> result) {
            return switch (result) {
                case DataResult.Success<Fraction> success -> success.value();
                case DataResult.Error<Fraction> error -> Fraction.ONE;
            };
        }

        @SuppressWarnings("unchecked")
        private static DataResult<Fraction> weightOf(ItemStack stack) {
            try {
                return (DataResult<Fraction>) Inside.BUNDLE_WEIGHT.invoke(null, stack);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }

        /** One stack in the bundle. */
        final class BundleSlot implements StorageView<ItemVariant> {
            private final int index;

            BundleSlot(int index) {
                this.index = index;
            }

            private ItemStack stack() {
                BundleContents contents = contents();
                return contents.size() <= index ? ItemStack.EMPTY : contents.items().get(index).create();
            }

            @Override
            public long extract(ItemVariant resource, long maxAmount, TransactionContext transaction) {
                StoragePreconditions.notNegative(maxAmount);
                if (maxAmount == 0 || !valid() || contents().size() <= index || !resource.matches(stack())) {
                    return 0;
                }
                List<ItemStackTemplate> list = new ArrayList<>(contents().items());
                ItemStackTemplate template = list.get(index);
                int extracted = (int) Math.min(maxAmount, template.count());
                if (template.count() == extracted) {
                    list.remove(index);
                } else {
                    list.set(index, new ItemStackTemplate(template.item(), template.count() - extracted, template.components()));
                }
                DataComponentPatch patch = DataComponentPatch.builder().set(DataComponents.BUNDLE_CONTENTS, new BundleContents(list)).build();
                return update(patch, transaction) ? extracted : 0;
            }

            @Override
            public boolean isResourceBlank() {
                return stack().isEmpty();
            }

            @Override
            public ItemVariant getResource() {
                return ItemVariant.of(stack());
            }

            @Override
            public long getAmount() {
                return stack().getCount();
            }

            @Override
            public long getCapacity() {
                Fraction room = Fraction.ONE.subtract(weightOf(contents().weight()));
                return (long) Math.max(room.divideBy(weightOf(weightOf(stack()))).intValue(), 0) + getAmount();
            }
        }
    }
}
