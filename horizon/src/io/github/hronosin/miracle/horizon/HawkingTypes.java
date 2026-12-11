package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Radiation's particle types, on both sides, and its hooks: registered in transform(), game classes only named. */
final class HawkingTypes {

    static final List<Radiation> ALL = new CopyOnWriteArrayList<>();
    static final List<Nebula> NEBULAE = new CopyOnWriteArrayList<>();
    static volatile boolean frozen;

    private HawkingTypes() {
    }

    static void install(Rgct rgct) {
        onFreeze(rgct);
        if (Mods.game().client()) {
            onProviders(rgct);
            rgct.target("net.minecraft.client.particle.ParticleResources").method("reload")
                    .atHead(self -> HawkingClient.reloaded());
        }
    }

    /** After vanilla's own, before the registries freeze, like MiracleToolChain's Creation. 26.4 has a fallback. */
    static void onFreeze(Rgct rgct) {
        rgct.target("net.minecraft.core.registries.BuiltInRegistries").method("freeze", "()V")
                .atHead(self -> HawkingTypes.register());
    }

    /** Our particles' providers, with the game's. 26.4 has a fallback: there, they're a client registry. */
    static void onProviders(Rgct rgct) {
        rgct.target("net.minecraft.client.particle.ParticleResources").method("registerProviders")
                .atReturn(self -> HawkingClient.providers(self));
    }

    static synchronized Radiation add(String id) {
        check("radiation", id);
        Radiation r = new Radiation(id);
        ALL.add(r);
        return r;
    }

    static synchronized Nebula addNebula(String id) {
        check("nebula", id);
        Nebula n = new Nebula(id);
        NEBULAE.add(n);
        return n;
    }

    private static void check(String what, String id) {
        if (frozen) {
            throw new IllegalStateException("Hawking." + what + "(\"" + id + "\"): too late, the game has built its registries."
                    + " Make particles in onLaunch().");
        }
        if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
            throw new IllegalArgumentException("A particle id looks like \"mymod:spark\", not \"" + id + "\".");
        }
        if (ALL.stream().anyMatch(r -> r.id.equals(id)) || NEBULAE.stream().anyMatch(n -> n.id.equals(id))) {
            throw new IllegalArgumentException(id + " was already made. Once is enough.");
        }
    }

    static synchronized void register() {
        frozen = true;
        for (Radiation r : ALL) {
            if (r.type == null) {
                r.type = Registry.register(BuiltInRegistries.PARTICLE_TYPE, Identifier.parse(r.id), new SimpleParticleType(false) {
                });
            }
        }
        for (Nebula n : NEBULAE) {
            if (n.type == null) {
                n.type = Registry.register(BuiltInRegistries.PARTICLE_TYPE, Identifier.parse(n.id), new SimpleParticleType(false) {
                });
            }
        }
    }
}
