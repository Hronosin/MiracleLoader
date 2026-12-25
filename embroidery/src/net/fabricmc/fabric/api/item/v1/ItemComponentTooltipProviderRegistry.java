package net.fabricmc.fabric.api.item.v1;

import com.google.common.base.Preconditions;
import io.github.hronosin.miracle.embroidery.Trims;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.world.item.component.TooltipProvider;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a component's tooltip, drawn among the game's
 * (first, last, or before or after one of the game's components), in the order of the game's own.
 */
public interface ItemComponentTooltipProviderRegistry {

    static void addFirst(DataComponentType<? extends TooltipProvider> componentType) {
        Preconditions.checkNotNull(componentType, "componentType");
        Trims.Tooltips.first(componentType, p -> (TooltipProvider) p);
    }

    static <T> void addFirst(DataComponentType<T> componentType, TooltipProvider.Getter<T> getter) {
        Preconditions.checkNotNull(componentType, "componentType");
        Preconditions.checkNotNull(getter, "getter");
        Trims.Tooltips.first(componentType, getter);
    }

    static void addLast(DataComponentType<? extends TooltipProvider> componentType) {
        Preconditions.checkNotNull(componentType, "componentType");
        Trims.Tooltips.last(componentType, p -> (TooltipProvider) p);
    }

    static <T> void addLast(DataComponentType<T> componentType, TooltipProvider.Getter<T> getter) {
        Preconditions.checkNotNull(componentType, "componentType");
        Preconditions.checkNotNull(getter, "getter");
        Trims.Tooltips.last(componentType, getter);
    }

    static void addBefore(DataComponentType<?> anchor, DataComponentType<? extends TooltipProvider> componentType) {
        Preconditions.checkNotNull(anchor, "anchor");
        Preconditions.checkNotNull(componentType, "componentType");
        Trims.Tooltips.before(anchor, componentType, p -> (TooltipProvider) p);
    }

    static <T> void addBefore(DataComponentType<?> anchor, DataComponentType<T> componentType, TooltipProvider.Getter<T> getter) {
        Preconditions.checkNotNull(anchor, "anchor");
        Preconditions.checkNotNull(componentType, "componentType");
        Preconditions.checkNotNull(getter, "getter");
        Trims.Tooltips.before(anchor, componentType, getter);
    }

    static void addAfter(DataComponentType<?> anchor, DataComponentType<? extends TooltipProvider> componentType) {
        Preconditions.checkNotNull(anchor, "anchor");
        Preconditions.checkNotNull(componentType, "componentType");
        Trims.Tooltips.after(anchor, componentType, p -> (TooltipProvider) p);
    }

    static <T> void addAfter(DataComponentType<?> anchor, DataComponentType<T> componentType, TooltipProvider.Getter<T> getter) {
        Preconditions.checkNotNull(anchor, "anchor");
        Preconditions.checkNotNull(componentType, "componentType");
        Preconditions.checkNotNull(getter, "getter");
        Trims.Tooltips.after(anchor, componentType, getter);
    }
}
