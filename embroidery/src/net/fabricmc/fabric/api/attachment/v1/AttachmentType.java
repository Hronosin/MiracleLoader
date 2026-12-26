package net.fabricmc.fabric.api.attachment.v1;

import com.mojang.serialization.Codec;
import java.util.function.Supplier;
import net.minecraft.resources.Identifier;

/** A kind of data attached to the game's objects, as Fabric API's (made by {@link AttachmentRegistry}). */
public interface AttachmentType<A> {

    Identifier identifier();

    /** How it's saved; null if it isn't. */
    Codec<A> persistenceCodec();

    default boolean isPersistent() {
        return persistenceCodec() != null;
    }

    /** What {@code getAttachedOrCreate(type)} makes; null if nothing. */
    Supplier<A> initializer();

    boolean isSynced();

    /** Whether a player keeps it through death (it always goes along otherwise). */
    boolean copyOnDeath();
}
