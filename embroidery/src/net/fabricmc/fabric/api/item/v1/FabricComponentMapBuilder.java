package net.fabricmc.fabric.api.item.v1;

import io.github.hronosin.miracle.embroidery.Trims;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;

import java.util.List;
import java.util.function.Supplier;

/**
 * Miracle Embroidery's stand-in for Fabric API's face of {@code DataComponentMap.Builder}, which
 * Embroidery makes implement it: reading what's been set so far.
 */
public interface FabricComponentMapBuilder {

    /** The value set for {@code type}, or null. */
    default <T> T get(DataComponentType<T> type) {
        return Trims.Built.get((DataComponentMap.Builder) this, type);
    }

    /** The value set for {@code type}; set from {@code fallback} first when there's none. */
    default <T> T getOrCreate(DataComponentType<T> type, Supplier<T> fallback) {
        return Trims.Built.getOrCreate((DataComponentMap.Builder) this, type, fallback);
    }

    default <T> T getOrDefault(DataComponentType<T> type, T fallback) {
        return Trims.Built.getOrDefault((DataComponentMap.Builder) this, type, fallback);
    }

    /** The list set for {@code type}, a copy made mutable and set back, or a new empty one set. */
    default <T> List<T> getOrEmpty(DataComponentType<List<T>> type) {
        return Trims.Built.getOrEmpty((DataComponentMap.Builder) this, type);
    }

    /** Whether a value is set for {@code type}. */
    default boolean contains(DataComponentType<?> type) {
        return Trims.Built.contains((DataComponentMap.Builder) this, type);
    }
}
