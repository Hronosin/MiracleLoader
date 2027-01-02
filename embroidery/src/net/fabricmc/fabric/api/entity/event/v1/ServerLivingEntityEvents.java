package net.fabricmc.fabric.api.entity.event.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.ConversionParams;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/** Miracle Embroidery's stand-in for Fabric API's: living entities hurt, dying and dead, and mobs converted, on the server. */
public final class ServerLivingEntityEvents {

    /** Whether an entity may take damage: any listener saying no cancels it, before anything of it happens. */
    public static final Event<AllowDamage> ALLOW_DAMAGE = EventFactory.create(AllowDamage.class, EventFactory.Behavior.STOP_ON_FALSE);

    /** An entity took damage (or blocked it) and is still alive. */
    public static final Event<AfterDamage> AFTER_DAMAGE = EventFactory.create(AfterDamage.class);

    /** Whether an entity with no health left may die: any listener saying no keeps it alive. */
    public static final Event<AllowDeath> ALLOW_DEATH = EventFactory.create(AllowDeath.class, EventFactory.Behavior.STOP_ON_FALSE);

    /** An entity died. */
    public static final Event<AfterDeath> AFTER_DEATH = EventFactory.create(AfterDeath.class);

    /** A mob was converted into another (a zombie drowned, a villager struck by lightning), the new one about to be added. */
    public static final Event<MobConversion> MOB_CONVERSION = EventFactory.create(MobConversion.class);

    private ServerLivingEntityEvents() {
    }

    @FunctionalInterface
    public interface AllowDamage {
        boolean allowDamage(LivingEntity entity, DamageSource source, float amount);
    }

    @FunctionalInterface
    public interface AfterDamage {
        void afterDamage(LivingEntity entity, DamageSource source, float baseDamageTaken, float damageTaken, boolean blocked);
    }

    @FunctionalInterface
    public interface AllowDeath {
        boolean allowDeath(LivingEntity entity, DamageSource damageSource, float damageAmount);
    }

    @FunctionalInterface
    public interface AfterDeath {
        void afterDeath(LivingEntity entity, DamageSource damageSource);
    }

    @FunctionalInterface
    public interface MobConversion {
        void onConversion(Mob previous, Mob converted, ConversionParams conversionContext);
    }
}
