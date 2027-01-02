package net.fabricmc.fabric.api.object.builder.v1.entity;

import io.github.hronosin.miracle.embroidery.Batting;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;

import java.util.Collection;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the default attributes of a living entity type,
 * set by a mod (the game's table, opened), and changed for any type once the game's registries are
 * made ({@link #MODIFY}).
 */
public final class FabricDefaultAttributeRegistry {
    /** Fired once the game's registries are made (at the end of {@code BuiltInRegistries.bootStrap}). */
    public static final Event<ModifyDefaultAttribute> MODIFY = EventFactory.create(ModifyDefaultAttribute.class);

    private FabricDefaultAttributeRegistry() {
    }

    public static void register(EntityType<? extends LivingEntity> type, AttributeSupplier.Builder builder) {
        register(type, builder.build());
    }

    public static void register(EntityType<? extends LivingEntity> type, AttributeSupplier container) {
        Batting.registerAttributes(type, container);
    }

    @FunctionalInterface
    public interface ModifyDefaultAttribute {
        void modify(ModifyContext context);
    }

    public interface ModifyContext {
        void modify(Predicate<EntityType<? extends LivingEntity>> entityTypePredicate, ModifyConsumer consumer);

        default void modify(EntityType<? extends LivingEntity> entityType, ModifyConsumer consumer) {
            modify(Predicate.isEqual(entityType), consumer);
        }

        default void modify(Collection<EntityType<? extends LivingEntity>> entityTypes, ModifyConsumer consumer) {
            Objects.requireNonNull(entityTypes);
            modify(entityTypes::contains, consumer);
        }

        default void modifyAll(ModifyConsumer consumer) {
            modify(entityType -> true, consumer);
        }
    }

    @FunctionalInterface
    public interface ModifyConsumer {
        void accept(EntityType<? extends LivingEntity> entityType, AttributeSupplier.Builder builder);
    }
}
