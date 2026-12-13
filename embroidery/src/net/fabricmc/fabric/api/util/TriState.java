package net.fabricmc.fabric.api.util;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Miracle Embroidery's stand-in for Fabric API's: true, false, or no say ({@code DEFAULT}). */
public enum TriState implements StringRepresentable {
    FALSE("false"),
    DEFAULT("default"),
    TRUE("true");

    public static final Codec<TriState> CODEC = StringRepresentable.fromEnum(TriState::values);

    private final String name;

    TriState(String name) {
        this.name = name;
    }

    public static TriState of(boolean value) {
        return value ? TRUE : FALSE;
    }

    public static TriState of(Boolean value) {
        return value == null ? DEFAULT : of(value.booleanValue());
    }

    /** {@code -Dname=true/false}, or {@code DEFAULT} when it isn't set (or is something else). */
    public static TriState fromSystemProperty(String property) {
        String v = System.getProperty(property);
        return "true".equalsIgnoreCase(v) ? TRUE : "false".equalsIgnoreCase(v) ? FALSE : DEFAULT;
    }

    /** True only when {@code TRUE}. */
    public boolean get() {
        return this == TRUE;
    }

    public Boolean getBoxed() {
        return this == DEFAULT ? null : get();
    }

    public boolean orElse(boolean value) {
        return this == DEFAULT ? value : get();
    }

    public boolean orElseGet(BooleanSupplier supplier) {
        return this == DEFAULT ? supplier.getAsBoolean() : get();
    }

    public <T> Optional<T> map(BooleanFunction<? extends T> mapper) {
        return this == DEFAULT ? Optional.empty() : Optional.ofNullable(mapper.apply(get()));
    }

    public <X extends Throwable> boolean orElseThrow(Supplier<X> exception) throws X {
        if (this == DEFAULT) {
            throw exception.get();
        }
        return get();
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
