package io.github.hronosin.miracle.embroidery;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleResources;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;

import java.util.Map;

/**
 * 26.4: the providers in the client's registry of particle providers, the sprites in the particle
 * resources' static map, by the same key.
 */
final class Motes {

    static native void flush(Object resources);

    @SuppressWarnings({"unchecked", "rawtypes"})
    static void store(ParticleType<?> type, ParticleProvider<?> provider, SpriteSet sprites) {
        ResourceKey<ParticleProvider<?>> key = ResourceKey.create(ClientRegistries.PARTICLE_PROVIDER,
                BuiltInRegistries.PARTICLE_TYPE.getKey(type));
        if (sprites != null) {
            ((Map<Object, Object>) Wire.get(Wire.field(ParticleResources.class, "SPRITE_SETS"), null)).put(key, sprites);
        }
        Registry.register((Registry) BuiltInClientRegistries.PARTICLE_PROVIDER, (ResourceKey) key, provider);
    }
}
