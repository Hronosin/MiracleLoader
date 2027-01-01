package net.fabricmc.fabric.api.creativetab.v1;

import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.function.Predicate;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a creative tab's contents as a listener changes
 * them, its own list and what it gives the search tab. Stacks of items the world's features don't
 * enable are left out; a stack added must be a single item ({@code IllegalArgumentException}).
 * Inserting after (or before) a stack, an item or a test puts the stacks after the last (before
 * the first) that matches, else at the end.
 */
public class FabricCreativeModeTabOutput implements CreativeModeTab.Output {

    private final CreativeModeTab.ItemDisplayParameters context;
    private final List<ItemStack> displayStacks;
    private final List<ItemStack> searchTabStacks;

    public FabricCreativeModeTabOutput(CreativeModeTab.ItemDisplayParameters context, List<ItemStack> displayStacks,
                                       List<ItemStack> searchTabStacks) {
        this.context = context;
        this.displayStacks = displayStacks;
        this.searchTabStacks = searchTabStacks;
    }

    public CreativeModeTab.ItemDisplayParameters getContext() {
        return context;
    }

    public FeatureFlagSet getEnabledFeatures() {
        return context.enabledFeatures();
    }

    public boolean shouldShowOpRestrictedItems() {
        return context.hasPermissions();
    }

    public List<ItemStack> getDisplayStacks() {
        return displayStacks;
    }

    public List<ItemStack> getSearchTabStacks() {
        return searchTabStacks;
    }

    @Override
    public void accept(ItemStack stack, CreativeModeTab.TabVisibility visibility) {
        if (!isEnabled(stack)) {
            return;
        }
        checkStack(stack);
        switch (visibility) {
            case PARENT_AND_SEARCH_TABS -> {
                displayStacks.add(stack);
                searchTabStacks.add(stack);
            }
            case PARENT_TAB_ONLY -> displayStacks.add(stack);
            case SEARCH_TAB_ONLY -> searchTabStacks.add(stack);
        }
    }

    public void prepend(ItemStack stack) {
        prepend(stack, CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
    }

    public void prepend(ItemStack stack, CreativeModeTab.TabVisibility visibility) {
        if (!isEnabled(stack)) {
            return;
        }
        checkStack(stack);
        switch (visibility) {
            case PARENT_AND_SEARCH_TABS -> {
                displayStacks.add(0, stack);
                searchTabStacks.add(0, stack);
            }
            case PARENT_TAB_ONLY -> displayStacks.add(0, stack);
            case SEARCH_TAB_ONLY -> searchTabStacks.add(0, stack);
        }
    }

    public void prepend(ItemLike item) {
        prepend(item, CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
    }

    public void prepend(ItemLike item, CreativeModeTab.TabVisibility visibility) {
        prepend(new ItemStack(item), visibility);
    }

    // --- after ---------------------------------------------------------------------------------

    public void insertAfter(ItemLike after, ItemStack... newStacks) {
        insertAfter(after, Arrays.asList(newStacks));
    }

    public void insertAfter(ItemStack after, ItemStack... newStacks) {
        insertAfter(after, Arrays.asList(newStacks));
    }

    public void insertAfter(ItemLike after, ItemLike... newItems) {
        insertAfter(after, Arrays.stream(newItems).map(ItemStack::new).toList());
    }

    public void insertAfter(ItemStack after, ItemLike... newItems) {
        insertAfter(after, Arrays.stream(newItems).map(ItemStack::new).toList());
    }

    public void insertAfter(ItemLike after, Collection<ItemStack> newStacks) {
        insertAfter(after, newStacks, CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
    }

    public void insertAfter(ItemStack after, Collection<ItemStack> newStacks) {
        insertAfter(after, newStacks, CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
    }

    public void insertAfter(ItemLike after, Collection<ItemStack> newStacks, CreativeModeTab.TabVisibility visibility) {
        net.minecraft.world.item.Item item = after.asItem();
        insert(s -> s.is(item), newStacks, visibility, true);
    }

    public void insertAfter(ItemStack after, Collection<ItemStack> newStacks, CreativeModeTab.TabVisibility visibility) {
        insert(s -> ItemStack.isSameItemSameComponents(after, s), newStacks, visibility, true);
    }

    public void insertAfter(Predicate<ItemStack> afterLast, Collection<ItemStack> newStacks, CreativeModeTab.TabVisibility visibility) {
        insert(afterLast, newStacks, visibility, true);
    }

    // --- before --------------------------------------------------------------------------------

    public void insertBefore(ItemLike before, ItemStack... newStacks) {
        insertBefore(before, Arrays.asList(newStacks));
    }

    public void insertBefore(ItemStack before, ItemStack... newStacks) {
        insertBefore(before, Arrays.asList(newStacks));
    }

    public void insertBefore(ItemLike before, ItemLike... newItems) {
        insertBefore(before, Arrays.stream(newItems).map(ItemStack::new).toList());
    }

    public void insertBefore(ItemStack before, ItemLike... newItems) {
        insertBefore(before, Arrays.stream(newItems).map(ItemStack::new).toList());
    }

    public void insertBefore(ItemLike before, Collection<ItemStack> newStacks) {
        insertBefore(before, newStacks, CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
    }

    public void insertBefore(ItemStack before, Collection<ItemStack> newStacks) {
        insertBefore(before, newStacks, CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
    }

    public void insertBefore(ItemLike before, Collection<ItemStack> newStacks, CreativeModeTab.TabVisibility visibility) {
        net.minecraft.world.item.Item item = before.asItem();
        insert(s -> s.is(item), newStacks, visibility, false);
    }

    public void insertBefore(ItemStack before, Collection<ItemStack> newStacks, CreativeModeTab.TabVisibility visibility) {
        insert(s -> ItemStack.isSameItemSameComponents(before, s), newStacks, visibility, false);
    }

    public void insertBefore(Predicate<ItemStack> beforeFirst, Collection<ItemStack> newStacks, CreativeModeTab.TabVisibility visibility) {
        insert(beforeFirst, newStacks, visibility, false);
    }

    // --- inside --------------------------------------------------------------------------------

    private void insert(Predicate<ItemStack> at, Collection<ItemStack> newStacks, CreativeModeTab.TabVisibility visibility, boolean after) {
        newStacks = getEnabledStacks(newStacks);
        if (newStacks.isEmpty()) {
            return;
        }
        switch (visibility) {
            case PARENT_AND_SEARCH_TABS -> {
                insert(at, newStacks, displayStacks, after);
                insert(at, newStacks, searchTabStacks, after);
            }
            case PARENT_TAB_ONLY -> insert(at, newStacks, displayStacks, after);
            case SEARCH_TAB_ONLY -> insert(at, newStacks, searchTabStacks, after);
        }
    }

    private static void insert(Predicate<ItemStack> at, Collection<ItemStack> newStacks, List<ItemStack> list, boolean after) {
        checkStacks(newStacks);
        if (after) {
            for (int i = list.size() - 1; i >= 0; i--) {
                if (at.test(list.get(i))) {
                    list.subList(i + 1, i + 1).addAll(newStacks);
                    return;
                }
            }
        } else {
            for (int i = 0; i < list.size(); i++) {
                if (at.test(list.get(i))) {
                    list.subList(i, i).addAll(newStacks);
                    return;
                }
            }
        }
        list.addAll(newStacks);
    }

    private boolean isEnabled(ItemStack stack) {
        return stack.getItem().isEnabled(getEnabledFeatures());
    }

    private Collection<ItemStack> getEnabledStacks(Collection<ItemStack> stacks) {
        if (stacks.stream().allMatch(this::isEnabled)) {
            return stacks;
        }
        return stacks.stream().filter(this::isEnabled).toList();
    }

    private static void checkStacks(Collection<ItemStack> stacks) {
        for (ItemStack s : stacks) {
            checkStack(s);
        }
    }

    private static void checkStack(ItemStack stack) {
        if (stack.isEmpty()) {
            throw new IllegalArgumentException("Cannot add empty stack");
        }
        if (stack.getCount() != 1) {
            throw new IllegalArgumentException("Stack size must be exactly 1 for stack: " + stack);
        }
    }
}
