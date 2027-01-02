package net.fabricmc.fabric.api.entity.event.v1.effect;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;

/**
 * Miracle Embroidery's stand-in for Fabric API's: what a mob effect itself hears of being added to
 * an entity, started on it, and removed from it (on the server). The game's {@code MobEffect}
 * implements it when a mod names it or overrides one of its methods.
 */
public interface FabricMobEffect {

    /** The effect is about to be added to an entity. */
    default void onEffectAdded(MobEffectInstance effectInstance, LivingEntity entity) {
    }

    /** The effect was added to an entity (or updated on it). */
    default void onEffectStarted(MobEffectInstance effectInstance, LivingEntity entity) {
    }

    /** The effect is about to be removed from an entity. */
    default void onEffectRemoved(MobEffectInstance effectInstance, LivingEntity entity) {
    }
}
