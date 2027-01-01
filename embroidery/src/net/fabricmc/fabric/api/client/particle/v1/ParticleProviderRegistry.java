package net.fabricmc.fabric.api.client.particle.v1;

import io.github.hronosin.miracle.embroidery.Motes;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a mod's particle providers, for its particle
 * types. A provider with sprites ({@link PendingParticleProvider}) gets the sprites its
 * {@code particles/<id>.json} names, as the game's own particles do. Registrations are kept until
 * the game makes its particle providers (26.3: its particle resources; 26.4: its client
 * registries' freeze), then go straight in.
 */
public interface ParticleProviderRegistry {

    static ParticleProviderRegistry getInstance() {
        return Motes.INSTANCE;
    }

    <T extends ParticleOptions> void register(ParticleType<T> type, ParticleProvider<T> provider);

    <T extends ParticleOptions> void register(ParticleType<T> type, PendingParticleProvider<T> provider);

    @FunctionalInterface
    interface PendingParticleProvider<T extends ParticleOptions> {
        ParticleProvider<T> create(FabricSpriteSet spriteSet);
    }
}
