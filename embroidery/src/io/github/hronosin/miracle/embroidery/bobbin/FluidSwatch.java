package io.github.hronosin.miracle.embroidery.bobbin;

import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Fabric API's fluid variant: a still fluid (a flowing one is made its still one) and its
 * component changes. The plain variant of each fluid is made once and kept.
 */
public final class FluidSwatch implements FluidVariant {

    private static final Map<Fluid, FluidVariant> PLAIN = new ConcurrentHashMap<>();

    private final Fluid fluid;
    private final DataComponentPatch components;
    private final DataComponentMap componentMap;
    private final int hashCode;

    private FluidSwatch(Fluid fluid, DataComponentPatch components) {
        this.fluid = fluid;
        this.components = components;
        this.componentMap = components == DataComponentPatch.EMPTY ? DataComponentMap.EMPTY
                : PatchedDataComponentMap.fromPatch(DataComponentMap.EMPTY, components);
        this.hashCode = Objects.hash(fluid, components);
    }

    public static FluidVariant of(Fluid fluid, DataComponentPatch components) {
        Objects.requireNonNull(fluid, "Fluid may not be null.");
        Objects.requireNonNull(components, "Components may not be null.");
        if (!fluid.isSource(fluid.defaultFluidState()) && fluid != Fluids.EMPTY) {
            if (fluid instanceof FlowingFluid flowing) {
                fluid = Vessels.stillOf(flowing);
            } else {
                throw new IllegalArgumentException("Cannot convert flowing fluid %s (%s) into a still fluid."
                        .formatted(fluid, BuiltInRegistries.FLUID.getKey(fluid)));
            }
        }
        if (components.isEmpty() || fluid == Fluids.EMPTY) {
            return PLAIN.computeIfAbsent(fluid, f -> new FluidSwatch(f, DataComponentPatch.EMPTY));
        }
        return new FluidSwatch(fluid, components);
    }

    @Override
    public boolean isBlank() {
        return fluid == Fluids.EMPTY;
    }

    @Override
    public Fluid getObject() {
        return fluid;
    }

    @Override
    public DataComponentPatch getComponentsPatch() {
        return components;
    }

    @Override
    public DataComponentMap getComponents() {
        return componentMap;
    }

    @Override
    public FluidVariant withComponents(DataComponentPatch changes) {
        return of(fluid, Bobbin.merge(getComponentsPatch(), changes));
    }

    @Override
    public String toString() {
        return "FluidVariant{fluid=" + fluid + ", components=" + components + "}";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        FluidSwatch other = (FluidSwatch) o;
        return hashCode == other.hashCode && fluid == other.fluid && componentsMatch(other.components);
    }

    @Override
    public int hashCode() {
        return hashCode;
    }
}
