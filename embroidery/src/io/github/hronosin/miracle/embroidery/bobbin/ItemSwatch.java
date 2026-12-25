package io.github.hronosin.miracle.embroidery.bobbin;

import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fabric API's item variant: an item and its component changes. The plain variant of each item
 * is made once and kept (Fabric keeps it in the item); its components are a stack's, made once too.
 */
public final class ItemSwatch implements ItemVariant {

    private static final Map<Item, ItemVariant> PLAIN = new ConcurrentHashMap<>();

    private final Item item;
    private final DataComponentPatch components;
    private final int hashCode;
    private volatile ItemStack stack;

    private ItemSwatch(Item item, DataComponentPatch components) {
        this.item = item;
        this.components = components;
        this.hashCode = Objects.hash(item, components);
    }

    public static ItemVariant of(Item item, DataComponentPatch components) {
        Objects.requireNonNull(item, "Item may not be null.");
        Objects.requireNonNull(components, "Components may not be null.");
        if (components.isEmpty() || item == Items.AIR) {
            return PLAIN.computeIfAbsent(item, i -> new ItemSwatch(i, DataComponentPatch.EMPTY));
        }
        return new ItemSwatch(item, components);
    }

    /** How many of the variant make a stack: its components say. */
    public static int maxStackSize(ItemVariant variant) {
        return variant.getComponents().getOrDefault(DataComponents.MAX_STACK_SIZE, variant.getItem().getDefaultMaxStackSize());
    }

    /** A stack of one of the variant, made once: not to be changed. */
    public static ItemStack stackOf(ItemVariant variant) {
        return variant instanceof ItemSwatch s ? s.stack() : variant.toStack();
    }

    private ItemStack stack() {
        ItemStack s = stack;
        if (s == null) {
            s = toStack();
            stack = s;
        }
        return s;
    }

    @Override
    public Item getObject() {
        return item;
    }

    @Override
    public DataComponentPatch getComponentsPatch() {
        return components;
    }

    @Override
    public DataComponentMap getComponents() {
        return stack().getComponents();
    }

    @Override
    public ItemVariant withComponents(DataComponentPatch changes) {
        return of(item, Bobbin.merge(getComponentsPatch(), changes));
    }

    @Override
    public boolean isBlank() {
        return item == Items.AIR;
    }

    @Override
    public String toString() {
        return "ItemVariant{item=" + item + ", components=" + components + "}";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        ItemSwatch other = (ItemSwatch) o;
        return hashCode == other.hashCode && item == other.item && componentsMatch(other.components);
    }

    @Override
    public int hashCode() {
        return hashCode;
    }
}
