package net.fabricmc.fabric.api.networking.v1;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

import java.util.Objects;

/** Miracle Embroidery's stand-in for Fabric API's: the game's buffers, made of nothing or of another buffer. */
public final class FriendlyByteBufs {

    private static final FriendlyByteBuf EMPTY = new FriendlyByteBuf(Unpooled.EMPTY_BUFFER);

    private FriendlyByteBufs() {
    }

    /** The one empty buffer: nothing to read, nothing can be written. */
    public static FriendlyByteBuf empty() {
        return EMPTY;
    }

    /** A new buffer on the heap, empty. */
    public static FriendlyByteBuf create() {
        return new FriendlyByteBuf(Unpooled.buffer());
    }

    /** Reads {@code length} bytes into a new buffer. */
    public static FriendlyByteBuf readBytes(ByteBuf buf, int length) {
        return new FriendlyByteBuf(Objects.requireNonNull(buf, "ByteBuf cannot be null").readBytes(length));
    }

    /** Reads {@code length} bytes as a slice of this one. */
    public static FriendlyByteBuf readSlice(ByteBuf buf, int length) {
        return new FriendlyByteBuf(Objects.requireNonNull(buf, "ByteBuf cannot be null").readSlice(length));
    }

    /** The same, retained. */
    public static FriendlyByteBuf readRetainedSlice(ByteBuf buf, int length) {
        return new FriendlyByteBuf(Objects.requireNonNull(buf, "ByteBuf cannot be null").readRetainedSlice(length));
    }

    /** A copy of what is left to read. */
    public static FriendlyByteBuf copy(ByteBuf buf) {
        return new FriendlyByteBuf(Objects.requireNonNull(buf, "ByteBuf cannot be null").copy());
    }

    /** A copy of that part. */
    public static FriendlyByteBuf copy(ByteBuf buf, int index, int length) {
        return new FriendlyByteBuf(Objects.requireNonNull(buf, "ByteBuf cannot be null").copy(index, length));
    }

    /** What is left to read, sharing the bytes, its indices its own. */
    public static FriendlyByteBuf slice(ByteBuf buf) {
        return new FriendlyByteBuf(Objects.requireNonNull(buf, "ByteBuf cannot be null").slice());
    }

    /** The same, retained. */
    public static FriendlyByteBuf retainedSlice(ByteBuf buf) {
        return new FriendlyByteBuf(Objects.requireNonNull(buf, "ByteBuf cannot be null").retainedSlice());
    }

    /** That part, sharing the bytes. */
    public static FriendlyByteBuf slice(ByteBuf buf, int index, int length) {
        return new FriendlyByteBuf(Objects.requireNonNull(buf, "ByteBuf cannot be null").slice(index, length));
    }

    /** The same, retained. */
    public static FriendlyByteBuf retainedSlice(ByteBuf buf, int index, int length) {
        return new FriendlyByteBuf(Objects.requireNonNull(buf, "ByteBuf cannot be null").retainedSlice(index, length));
    }

    /** The whole buffer, sharing the bytes, its indices its own. */
    public static FriendlyByteBuf duplicate(ByteBuf buf) {
        return new FriendlyByteBuf(Objects.requireNonNull(buf, "ByteBuf cannot be null").duplicate());
    }

    /** The same, retained. */
    public static FriendlyByteBuf retainedDuplicate(ByteBuf buf) {
        return new FriendlyByteBuf(Objects.requireNonNull(buf, "ByteBuf cannot be null").retainedDuplicate());
    }
}
