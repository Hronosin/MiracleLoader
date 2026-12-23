package net.fabricmc.fabric.api.item.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.world.item.Item;

import java.util.Collection;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Miracle Embroidery's stand-in for Fabric API's: changing items' default components (fuel,
 * compost, food...) as the game builds them, each time it does. Mods run in the order they
 * registered; MiracleToolChain's {@code Sacraments}, when a mod uses them, have the last word.
 */
public final class DefaultItemComponentEvents {

    /** As the game builds every item's default components. */
    public static final Event<ModifyCallback> MODIFY = EventFactory.createArrayBacked(ModifyCallback.class,
            callbacks -> context -> {
                for (ModifyCallback c : callbacks) {
                    c.modify(context);
                }
            });

    private DefaultItemComponentEvents() {
    }

    @FunctionalInterface
    public interface ModifyCallback {
        void modify(ModifyContext context);
    }

    @FunctionalInterface
    public interface ModifyConsumer {
        void modify(DataComponentMap.Builder builder, HolderLookup.Provider registries, Item item);
    }

    /** Which items to change, and how. */
    public interface ModifyContext {

        /** Every item {@code itemPredicate} accepts, in the registry's order. */
        void modify(Predicate<Item> itemPredicate, ModifyConsumer consumer);

        default void modify(Item item, ModifyConsumer consumer) {
            modify(i -> i == item, consumer);
        }

        default void modify(Collection<Item> items, ModifyConsumer consumer) {
            modify(items::contains, consumer);
        }

        default void modify(Predicate<Item> itemPredicate, BiConsumer<DataComponentMap.Builder, Item> consumer) {
            modify(itemPredicate, (builder, registries, item) -> consumer.accept(builder, item));
        }

        default void modify(Item item, Consumer<DataComponentMap.Builder> consumer) {
            modify(item, (builder, registries, i) -> consumer.accept(builder));
        }

        default void modify(Collection<Item> items, BiConsumer<DataComponentMap.Builder, Item> consumer) {
            modify(items, (builder, registries, item) -> consumer.accept(builder, item));
        }
    }
}
