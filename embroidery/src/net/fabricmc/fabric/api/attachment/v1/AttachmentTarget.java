package net.fabricmc.fabric.api.attachment.v1;

import io.github.hronosin.miracle.embroidery.Pockets;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.event.Event;

/**
 * What attachments are attached to, as Fabric API's: entities, block entities, chunks, levels and
 * the world's {@link GlobalAttachments} (Embroidery makes the game's classes implement it).
 */
public interface AttachmentTarget {

    String NBT_ATTACHMENT_KEY = "fabric:attachments";

    /** The value, or null. */
    default <A> A getAttached(AttachmentType<A> type) {
        return Pockets.get(this, type);
    }

    default <A> A getAttachedOrThrow(AttachmentType<A> type) {
        return Objects.requireNonNull(getAttached(type), "No value was attached");
    }

    default <A> A getAttachedOrSet(AttachmentType<A> type, A defaultValue) {
        Objects.requireNonNull(defaultValue, "default value cannot be null");
        A current = getAttached(type);
        if (current != null) {
            return current;
        }
        setAttached(type, defaultValue);
        return defaultValue;
    }

    default <A> A getAttachedOrCreate(AttachmentType<A> type, Supplier<A> initializer) {
        A current = getAttached(type);
        if (current != null) {
            return current;
        }
        A made = Objects.requireNonNull(initializer.get(), "initializer result cannot be null");
        setAttached(type, made);
        return made;
    }

    default <A> A getAttachedOrCreate(AttachmentType<A> type) {
        Supplier<A> initializer = type.initializer();
        if (initializer == null) {
            throw new IllegalArgumentException("Single-argument getAttachedOrCreate is reserved for attachment types with default initializers");
        }
        return getAttachedOrCreate(type, initializer);
    }

    default <A> A getAttachedOrElse(AttachmentType<A> type, A defaultValue) {
        A current = getAttached(type);
        return current == null ? defaultValue : current;
    }

    default <A> A getAttachedOrGet(AttachmentType<A> type, Supplier<A> defaultValue) {
        Objects.requireNonNull(defaultValue, "default value supplier cannot be null");
        A current = getAttached(type);
        return current == null ? defaultValue.get() : current;
    }

    /** Sets the value (null removes it); returns the one before. */
    default <A> A setAttached(AttachmentType<A> type, A value) {
        return Pockets.set(this, type, value);
    }

    default boolean hasAttached(AttachmentType<?> type) {
        return Pockets.has(this, type);
    }

    default <A> A removeAttached(AttachmentType<A> type) {
        return setAttached(type, null);
    }

    /** Told each time this target's value of {@code type} is set: the old value and the new. */
    default <A> Event<OnAttachedSet<A>> onAttachedSet(AttachmentType<A> type) {
        return Pockets.onSet(this, type);
    }

    default <A> A modifyAttached(AttachmentType<A> type, UnaryOperator<A> modifier) {
        return setAttached(type, modifier.apply(getAttached(type)));
    }

    @FunctionalInterface
    interface OnAttachedSet<A> {
        void onAttachedSet(A oldValue, A newValue);
    }
}
