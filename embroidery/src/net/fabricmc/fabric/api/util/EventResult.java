package net.fabricmc.fabric.api.util;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/** Miracle Embroidery's stand-in for Fabric API's: a listener's say, allow, deny, or none ({@code PASS}). */
public enum EventResult implements StringRepresentable {
    ALLOW("allow"),
    PASS("pass"),
    DENY("deny");

    public static final Codec<EventResult> CODEC = StringRepresentable.fromEnum(EventResult::values);

    private final String name;

    EventResult(String name) {
        this.name = name;
    }

    /** Whether the action goes ahead: anything but {@code DENY}. */
    public boolean allowAction() {
        return this != DENY;
    }

    /** {@code ALLOW} true, {@code DENY} false, {@code PASS} what it would have been. */
    public boolean allowAction(boolean defaultValue) {
        return switch (this) {
            case ALLOW -> true;
            case PASS -> defaultValue;
            case DENY -> false;
        };
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
