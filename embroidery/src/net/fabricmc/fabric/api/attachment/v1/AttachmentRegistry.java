package net.fabricmc.fabric.api.attachment.v1;

import com.mojang.serialization.Codec;
import io.github.hronosin.miracle.embroidery.Pockets;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;

/**
 * Makes {@link AttachmentType}s, as Fabric API's. Behind them, MiracleToolChain's attachments
 * (Phylactery): one machinery for MiracleLoader's mods and Fabric's, saved Fabric's way.
 */
public final class AttachmentRegistry {

    private AttachmentRegistry() {
    }

    public static <A> AttachmentType<A> create(Identifier id, Consumer<Builder<A>> consumer) {
        Builder<A> builder = builder();
        consumer.accept(builder);
        return builder.buildAndRegister(id);
    }

    public static <A> AttachmentType<A> create(Identifier id) {
        return AttachmentRegistry.<A>builder().buildAndRegister(id);
    }

    public static <A> AttachmentType<A> createDefaulted(Identifier id, Supplier<A> initializer) {
        return AttachmentRegistry.<A>builder().initializer(initializer).buildAndRegister(id);
    }

    public static <A> AttachmentType<A> createPersistent(Identifier id, Codec<A> codec) {
        return AttachmentRegistry.<A>builder().persistent(codec).buildAndRegister(id);
    }

    public static <A> Builder<A> builder() {
        return new Pockets.Builder<>();
    }

    /** How an attachment type is made. */
    public interface Builder<A> {

        Builder<A> persistent(Codec<A> codec);

        Builder<A> copyOnDeath();

        Builder<A> initializer(Supplier<A> initializer);

        Builder<A> syncWith(StreamCodec<? super RegistryFriendlyByteBuf, A> streamCodec, AttachmentSyncPredicate syncPredicate);

        Builder<A> syncWith(StreamCodec<? super RegistryFriendlyByteBuf, A> streamCodec, AttachmentSyncPredicate syncPredicate, int maxSyncSize);

        AttachmentType<A> buildAndRegister(Identifier id);
    }
}
