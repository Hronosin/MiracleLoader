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

    static int reloads() {
        return reloads;
    }

    /** At the end of ParticleResources#registerProviders: ours, through its own private register(type, registration). */
    static void providers(Object resources) {
        providersVia(resources.getClass(), resources);
    }

    /**
     * Ours, through {@code owner}'s private register methods, one taking a provider and one a
     * sprite registration, after the type: called on {@code target} (null for static ones) with
     * {@code lead} first (26.4's take the registry).
     */
    static void providersVia(Class<?> owner, Object target, Object... lead) {
        if (HawkingTypes.ALL.isEmpty() && HawkingTypes.NEBULAE.isEmpty()) {
            return;
        }
        try {
            Method register = null;
            Method plain = null;
            int at = lead.length;
            for (Method m : owner.getDeclaredMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (p.length == at + 2 && p[at] == ParticleType.class && p[at + 1].isInterface()
                        && (target == null) == java.lang.reflect.Modifier.isStatic(m.getModifiers())) {
                    if (p[at + 1] == ParticleProvider.class) {
                        plain = m;
                    } else {
                        register = m;
                    }
                }
            }
            if (register == null || plain == null) {
                throw new IllegalStateException(owner.getSimpleName() + " has no register(type, sprite registration) and register(type, provider)");
            }
            register.setAccessible(true);
            plain.setAccessible(true);
            for (Nebula n : HawkingTypes.NEBULAE) {
                if (n.type != null) {
                    ParticleProvider<SimpleParticleType> provider = (type, level, x, y, z, vx, vy, vz, random) -> NebulaClient.emitter(n, level, x, y, z, random);
                    plain.invoke(target, args(lead, n.type, provider));
                }
            }
            Class<?> registration = register.getParameterTypes()[at + 1];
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
                register.invoke(target, args(lead, r.type, made));
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.error("Hawking: the game wouldn't take its particles' providers (" + e + "): they won't show on this client.");
        }
    }

    private static Object[] args(Object[] lead, Object type, Object what) {
        Object[] all = java.util.Arrays.copyOf(lead, lead.length + 2);
        all[lead.length] = type;
        all[lead.length + 1] = what;
        return all;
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
            r.layer = ownLayer(r.pipeline, r.toString());
            r.layerFor = now;
        }
        return (SingleQuadParticle.Layer) r.layer;
    }

    /** A translucent particle layer drawn by {@code pipeline}, if it compiles; else the game's translucent one. Once per reload. */
    static SingleQuadParticle.Layer ownLayer(Lensing.Pipeline pipeline, String who) {
        if (!LensingLook.usable(pipeline, who)) {
            return SingleQuadParticle.Layer.TRANSLUCENT;
        }
        try {
            for (Constructor<?> c : SingleQuadParticle.Layer.class.getConstructors()) {
                Class<?>[] p = c.getParameterTypes();
                if (p.length == 3 && p[0] == boolean.class && p[1] == net.minecraft.resources.Identifier.class) {
                    return (SingleQuadParticle.Layer) c.newInstance(true,
                            SingleQuadParticle.Layer.TRANSLUCENT.textureAtlasLocation(), LensingLook.made(pipeline));
                }
            }
            throw new IllegalStateException("no Layer(boolean, Identifier, pipeline) here");
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.error("Hawking: no layer for " + who + " with " + pipeline + " (" + e + "): drawn the game's way.");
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
