package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.Log;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * Radiation on the client: each particle type gets the game's providers the way vanilla's do
 * (its pictures from {@code particles/<name>.json}), and its particles their layer: the game's
 * translucent one, or one with the mod's own pipeline. Names are found by shape where the game
 * keeps them private, so the same code serves every version, obfuscated or not.
 */
final class HawkingClient {

    /** Bumped on every resource reload: a pipeline is checked again after one. */
    private static volatile int reloads;

    private HawkingClient() {
    }

    static void reloaded() {
        reloads++;
    }

    /** At the end of ParticleResources#registerProviders: ours, through its own private register(type, registration). */
    static void providers(Object resources) {
        if (HawkingTypes.ALL.isEmpty()) {
            return;
        }
        try {
            Method register = null;
            for (Method m : resources.getClass().getDeclaredMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 2 && p[0] == ParticleType.class && p[1].isInterface() && p[1] != ParticleProvider.class) {
                    register = m;
                }
            }
            if (register == null) {
                throw new IllegalStateException("ParticleResources has no register(type, sprite registration)");
            }
            register.setAccessible(true);
            Class<?> registration = register.getParameterTypes()[1];
            for (Radiation r : HawkingTypes.ALL) {
                if (r.type == null) {
                    continue;
                }
                Object made = Proxy.newProxyInstance(registration.getClassLoader(), new Class<?>[] {registration},
                        (proxy, method, args) -> switch (method.getName()) {
                            case "toString" -> "Hawking's registration of " + r.id;
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == args[0];
                            default -> provider(r, (SpriteSet) args[0]);
                        });
                register.invoke(resources, r.type, made);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.error("Hawking: the game wouldn't take its particles' providers (" + e + "): they won't show on this client.");
        }
    }

    private static ParticleProvider<SimpleParticleType> provider(Radiation r, SpriteSet sprites) {
        return (type, level, x, y, z, vx, vy, vz, random) -> new HawkingParticle(level, x, y, z, vx, vy, vz, r, sprites, random);
    }

    /** The layer a radiation is drawn in now: the game's translucent particles, or its own pipeline's when that compiles. */
    static SingleQuadParticle.Layer layer(Radiation r) {
        if (r.pipeline == null) {
            return SingleQuadParticle.Layer.TRANSLUCENT;
        }
        int now = reloads;
        if (r.layerFor != now) {
            r.layer = ownLayer(r);
            r.layerFor = now;
        }
        return (SingleQuadParticle.Layer) r.layer;
    }

    private static SingleQuadParticle.Layer ownLayer(Radiation r) {
        if (!LensingLook.usable(r.pipeline, r.toString())) {
            return SingleQuadParticle.Layer.TRANSLUCENT;
        }
        try {
            for (Constructor<?> c : SingleQuadParticle.Layer.class.getConstructors()) {
                Class<?>[] p = c.getParameterTypes();
                if (p.length == 3 && p[0] == boolean.class && p[1] == net.minecraft.resources.Identifier.class) {
                    return (SingleQuadParticle.Layer) c.newInstance(true,
                            SingleQuadParticle.Layer.TRANSLUCENT.textureAtlasLocation(), LensingLook.made(r.pipeline));
                }
            }
            throw new IllegalStateException("no Layer(boolean, Identifier, pipeline) here");
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.error("Hawking: no layer for " + r + " with " + r.pipeline + " (" + e + "): drawn the game's way.");
            return SingleQuadParticle.Layer.TRANSLUCENT;
        }
    }

    /** This client only: one particle, now. */
    static void here(ParticleOptions particle, double x, double y, double z, double vx, double vy, double vz) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            mc.level.addParticle(particle, x, y, z, vx, vy, vz);
        }
    }
}
