package net.fabricmc.fabric.api.item.v1;

import io.github.hronosin.miracle.embroidery.Trims;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentInitializers;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.enchantment.Enchantment;
import org.apache.commons.lang3.function.TriFunction;


/**
 * Miracle Embroidery's stand-in for Fabric API's face of an item ({@code Item}, which Embroidery
 * makes implement it): what a mod's item can say otherwise, each asked where Fabric's mixins make
 * the game ask it. The defaults are the game's own answers.
 */
public interface FabricItem {

    /** Whether the hand plays its re-equip animation when the held stack's components change; yes, as the game. */
    default boolean allowComponentsUpdateAnimation(Player player, InteractionHand hand, ItemStack oldStack, ItemStack newStack) {
        return true;
    }

    /** Whether breaking a block goes on when the held stack's components change; no, as the game. */
    default boolean allowContinuingBlockBreaking(Player player, ItemStack oldStack, ItemStack newStack) {
        return false;
    }

    /** What's left after the stack is used up in a craft, a furnace or a brewing stand: the item's own remainder. */
    default ItemStackTemplate getCraftingRemainder(ItemStack stack) {
        return ((Item) this).getCraftingRemainder();
    }

    /** Whether the stack takes the enchantment: at a table its primary items, elsewhere any it can go on. */
    default boolean canBeEnchantedWith(ItemStack stack, Holder<Enchantment> enchantment, EnchantingContext context) {
        return Trims.Faces.enchantableByDefault(stack, enchantment, context);
    }

    /**
     * The namespace of whoever made the stack: the item's, or for a potion or a tipped arrow its
     * potion's, for an enchanted book with one enchantment that enchantment's.
     */
    default String getCreatorNamespace(ItemStack stack) {
        return Trims.Faces.creatorNamespaceByDefault((Item) this, stack);
    }

    /** Fabric API's face of {@code Item.Properties}: more an item can be made with. */
    interface Properties {

        /** The component, changed by {@code modifier} from what it is as the item's components are built. */
        default <T> Item.Properties modifyComponent(DataComponentType<T> type,
                TriFunction<T, HolderLookup.Provider, ResourceKey<Item>, T> modifier) {
            return modifyComponents((builder, registries, key) -> builder.set(type, modifier.apply(Trims.Built.get(builder, type), registries, key)));
        }

        /** Another pass over the item's components, after the ones it has. */
        default Item.Properties modifyComponents(DataComponentInitializers.Initializer<Item> initializer) {
            return Trims.Made.modifyComponents((Item.Properties) this, initializer);
        }

        /** Which slot the item goes to when it's equipped; the item's own, without one. */
        default Item.Properties equipmentSlot(EquipmentSlotProvider provider) {
            Trims.Made.equipmentSlot((Item.Properties) this, provider);
            return (Item.Properties) this;
        }

        /** How the item takes damage, instead of the game's. */
        default Item.Properties customDamage(CustomDamageHandler handler) {
            Trims.Made.customDamage((Item.Properties) this, handler);
            return (Item.Properties) this;
        }

        /** The item's model, by id, instead of its own id's. */
        default Item.Properties modelId(Identifier id) {
            Trims.Made.modelId((Item.Properties) this, id);
            return (Item.Properties) this;
        }

        /** The item's id, once it has one. */
        default ResourceKey<Item> itemId() {
            return Trims.Made.itemId((Item.Properties) this);
        }
    }
}
