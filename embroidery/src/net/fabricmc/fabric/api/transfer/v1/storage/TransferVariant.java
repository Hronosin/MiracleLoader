package net.fabricmc.fabric.api.transfer.v1.storage;

import net.minecraft.core.TypedInstance;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;

import java.util.Objects;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a resource that can be moved, an object (an
 * item, a fluid) with components; unchanging, compared by value.
 */
public interface TransferVariant<O> extends DataComponentHolder, TypedInstance<O> {

    boolean isBlank();

    O getObject();

    DataComponentPatch getComponentsPatch();

    @Override
    DataComponentMap getComponents();

    default boolean hasComponents() {
        return !getComponentsPatch().isEmpty();
    }

    default boolean componentsMatch(DataComponentPatch other) {
        return Objects.equals(getComponentsPatch(), other);
    }

    default boolean isOf(O object) {
        return getObject() == object;
    }

    default TransferVariant<O> withComponents(DataComponentPatch changes) {
        throw new UnsupportedOperationException("withComponents is not supported by this TransferVariant");
    }
}
