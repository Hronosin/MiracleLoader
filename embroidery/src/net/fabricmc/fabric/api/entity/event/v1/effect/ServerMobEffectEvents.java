package net.fabricmc.fabric.api.entity.event.v1.effect;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

/** Miracle Embroidery's stand-in for Fabric API's: mob effects added to, and removed from, entities on the server. */
public final class ServerMobEffectEvents {

    /** Whether an effect may be added: any listener saying no keeps it off. */
    public static final Event<AllowAdd> ALLOW_ADD = EventFactory.create(AllowAdd.class, EventFactory.Behavior.STOP_ON_FALSE);

    /** An effect is about to be added. */
    public static final Event<BeforeAdd> BEFORE_ADD = EventFactory.create(BeforeAdd.class);

    /** An effect was added. */
    public static final Event<AfterAdd> AFTER_ADD = EventFactory.create(AfterAdd.class);

    /** Whether an effect may be removed before it runs out: any listener saying no keeps it on. */
    public static final Event<AllowEarlyRemove> ALLOW_EARLY_REMOVE = EventFactory.create(AllowEarlyRemove.class, EventFactory.Behavior.STOP_ON_FALSE);

    /** An effect is about to be removed (early, or run out). */
    public static final Event<BeforeRemove> BEFORE_REMOVE = EventFactory.create(BeforeRemove.class);

    /** An effect was removed. */
    public static final Event<AfterRemove> AFTER_REMOVE = EventFactory.create(AfterRemove.class);

    static {
        // what the effect itself hears (FabricMobEffect), first
        BEFORE_ADD.register((effect, entity, context) -> {
            if (effect.getEffect().value() instanceof FabricMobEffect e) {
                e.onEffectAdded(effect, entity);
            }
        });
        AFTER_ADD.register((effect, entity, context) -> {
            if (effect.getEffect().value() instanceof FabricMobEffect e) {
                e.onEffectStarted(effect, entity);
            }
        });
        BEFORE_REMOVE.register((effect, entity, context) -> {
            if (effect.getEffect().value() instanceof FabricMobEffect e) {
                e.onEffectRemoved(effect, entity);
            }
        });
    }

    private ServerMobEffectEvents() {
    }

    @FunctionalInterface
    public interface AllowAdd {
        boolean allowAdd(MobEffectInstance effectInstance, LivingEntity entity, EffectEventContext context);
    }

    @FunctionalInterface
    public interface BeforeAdd {
        void beforeAdd(MobEffectInstance effectInstance, LivingEntity entity, EffectEventContext context);
    }

    @FunctionalInterface
    public interface AfterAdd {
        void afterAdd(MobEffectInstance effectInstance, LivingEntity entity, EffectEventContext context);
    }

    @FunctionalInterface
    public interface AllowEarlyRemove {
        boolean allowEarlyRemove(MobEffectInstance effectInstance, LivingEntity entity, EffectEventContext context);
    }

    @FunctionalInterface
    public interface BeforeRemove {
        void beforeRemove(MobEffectInstance effectInstance, LivingEntity entity, EffectEventContext context);
    }

    @FunctionalInterface
    public interface AfterRemove {
        void afterRemove(MobEffectInstance effectInstance, LivingEntity entity, EffectEventContext context);
    }
}
