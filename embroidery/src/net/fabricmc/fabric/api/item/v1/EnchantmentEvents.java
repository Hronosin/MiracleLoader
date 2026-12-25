package net.fabricmc.fabric.api.item.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * Miracle Embroidery's stand-in for Fabric API's: whether an item takes an enchantment (asked
 * where the game asks the enchantment, and by {@link FabricItemStack#canBeEnchantedWith}), and
 * enchantments changed as the game loads them.
 */
public final class EnchantmentEvents {

    /** The first listener not answering {@code DEFAULT} decides; with none, the item and the enchantment do. */
    public static final Event<AllowEnchanting> ALLOW_ENCHANTING = EventFactory.createArrayBacked(AllowEnchanting.class,
            EventFactory.invokerUntil(AllowEnchanting.class, TriState.DEFAULT, EventFactory.ExceptionHandling.PROPAGATE));

    /** As the game loads each enchantment (the game's, a mod's or a datapack's): its builder, to change. */
    public static final Event<Modify> MODIFY = EventFactory.create(Modify.class);

    /** The same, with a lookup over the registries being loaded. */
    public static final Event<ModifyWithLookup> MODIFY_WITH_LOOKUP = EventFactory.create(ModifyWithLookup.class);

    private EnchantmentEvents() {
    }

    @FunctionalInterface
    public interface AllowEnchanting {
        TriState allowEnchanting(Holder<Enchantment> enchantment, ItemStack target, EnchantingContext context);
    }

    @FunctionalInterface
    public interface Modify {
        void modify(ResourceKey<Enchantment> key, Enchantment.Builder builder, ResourceSource source);

        default void modify(ResourceKey<Enchantment> key, Enchantment.Builder builder, EnchantmentSource source) {
            modify(key, builder, source.toResourceSource());
        }
    }

    @FunctionalInterface
    public interface ModifyWithLookup {
        void modify(ResourceKey<Enchantment> key, Enchantment.Builder builder, ResourceSource source, HolderGetter.Provider lookup);

        default void modify(ResourceKey<Enchantment> key, Enchantment.Builder builder, EnchantmentSource source, HolderGetter.Provider lookup) {
            modify(key, builder, source.toResourceSource(), lookup);
        }
    }
}
