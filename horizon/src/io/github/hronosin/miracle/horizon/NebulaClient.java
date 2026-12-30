package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.Log;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.RandomSource;

import io.github.hronosin.miracle.toolchain.Scroll;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;

import java.io.BufferedReader;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * Nebulae on the client: the file read (once per resource reload, when an emitter first needs
 * it), its picture found in the particle atlas, its layer chosen by its material; the emitter
 * made where the game asks for one of its particles, or (0.8) on an entity; and what the
 * effects' events ask for: other effects, sounds, logs.
 */
final class NebulaClient {

    /** The game's own particle shaders, added rather than blended: for {@code particles_add}. */
    private static final Lensing.Pipeline ADD = Lensing.pipeline("event-horizon:nebula_additive")
            .like(Lensing.Base.PARTICLE).blend(Lensing.Blend.ADDITIVE).gameShaders();

    /** An effect ready to play: as read, with its picture and its layer. */
    record Loaded(Snowstorm.Effect fx, TextureAtlasSprite sprite, SingleQuadParticle.Layer layer) {
    }

    /** Events nest this deep at most: an effect whose events make itself would never end. */
    static final int DEEPEST = 8;

    /** Emitters following entities, to find again (stop, or a second play of a looping one). */
    private static final List<NebulaEmitter> FOLLOWING = new CopyOnWriteArrayList<>();
    /** What was said already this reload, so each thing is said once. */
    private static final Set<String> SAID = ConcurrentHashMap.newKeySet();
    private static volatile int saidFor = -1;
    private static final java.util.Random RANDOM = new java.util.Random();

    private NebulaClient() {
    }

    /** The provider's particle: an emitter, or nothing if the effect can't be played. */
    static Particle emitter(Nebula n, ClientLevel level, double x, double y, double z, RandomSource random) {
        Loaded l = loaded(n);
        return l == null ? null : new NebulaEmitter(level, x, y, z, n, l, random.nextLong(), null, 0, Map.of());
    }

    /**
     * The effect on {@code e}, following it. A looping (or expression) effect already playing on
     * it isn't started twice; one that plays once is, each time.
     */
    static void follow(Nebula n, Entity e) {
        Loaded l = loaded(n);
        if (l == null || !(e.level() instanceof ClientLevel level)) {
            return;
        }
        if (l.fx().life != Snowstorm.Life.ONCE) {
            for (NebulaEmitter x : FOLLOWING) {
                if (x.nebula == n && x.bound == e && !x.emitter.done) {
                    return;
                }
            }
        }
        NebulaEmitter em = new NebulaEmitter(level, e.getX(), e.getY(), e.getZ(), n, l, RANDOM.nextLong(), e, 0, Map.of());
        FOLLOWING.add(em);
        Minecraft.getInstance().particleEngine.add(em);
    }

    /** Ends the effect on {@code e} (its expiration events play); its particles live on. */
    static void unfollow(Nebula n, Entity e) {
        for (NebulaEmitter x : FOLLOWING) {
            if (x.nebula == n && x.bound == e) {
                x.emitter.end();
            }
        }
    }

    static void forget(NebulaEmitter em) {
        FOLLOWING.remove(em);
    }

    /**
     * The client left the world: the game drops its particles without ticking them, so the
     * emitters that followed its entities never say they're done. Let them (and that world) go.
     */
    static void left() {
        FOLLOWING.clear();
    }

    /** From the server ({@link NebulaWire}): a nebula's id, an entity's, and whether to stop. */
    static void received(Scroll s) {
        String id = s.readString();
        int entity = s.readInt();
        boolean stop = s.readBoolean();
        ClientLevel level = Minecraft.getInstance().level;
        Nebula n = HawkingTypes.NEBULAE.stream().filter(x -> x.id.equals(id)).findFirst().orElse(null);
        Entity e = level == null ? null : level.getEntity(entity);
        if (n == null || e == null) {
            return;          // not here (yet): a client that doesn't see the entity has nothing to show
        }
        if (stop) {
            unfollow(n, e);
        } else {
            follow(n, e);
        }
    }

    /**
     * An event's {@code particle_effect} at a point: another nebula (by its id, or by the
     * identifier in its file) as an emitter or a single particle of it, or else a particle type
     * of the game's by that id.
     */
    static void effect(ClientLevel level, Nebula from, String id, String type, Map<String, Double> given, double[] velocity,
                       double x, double y, double z, Entity bound, int depth) {
        if (depth >= DEEPEST) {
            sayOnce("Hawking: " + from + ": its events make effects " + DEEPEST + " deep (does one make itself?): stopped there.");
            return;
        }
        boolean single = type.startsWith("particle");
        double[] v = type.equals("particle_with_velocity") && velocity != null ? velocity : null;
        Nebula target = resolve(id);
        Loaded l = target == null ? null : loaded(target);
        if (l != null) {
            NebulaEmitter em = new NebulaEmitter(level, x, y, z, target, l, RANDOM.nextLong(), bound, depth + 1, given);
            if (single) {
                Snowstorm.Particle p = em.emitter.spawn();
                if (v != null) {
                    p.v = v.clone();
                }
                Minecraft.getInstance().particleEngine.add(new NebulaParticle(level, em, p));
            } else {
                if (bound != null) {
                    FOLLOWING.add(em);
                }
                Minecraft.getInstance().particleEngine.add(em);
            }
            return;
        }
        if (target != null) {
            return;           // a nebula that can't be read: said already
        }
        Identifier key = Identifier.tryParse(id);
        Object particle = key == null ? null : BuiltInRegistries.PARTICLE_TYPE.getValue(key);
        if (particle instanceof ParticleOptions options) {
            level.addParticle(options, x, y, z, v == null ? 0 : v[0] / 20, v == null ? 0 : v[1] / 20, v == null ? 0 : v[2] / 20);
            return;
        }
        sayOnce("Hawking: " + from + ": an event plays " + id + ", which is neither a nebula nor a particle type"
                + (particle == null ? "" : " without options") + ": nothing plays.");
    }

    /** A nebula by its id, or by the identifier its file gives. */
    private static Nebula resolve(String id) {
        for (Nebula n : HawkingTypes.NEBULAE) {
            if (n.id.equals(id)) {
                return n;
            }
        }
        for (Nebula n : HawkingTypes.NEBULAE) {
            Loaded l = loaded(n);
            if (l != null && id.equals(l.fx().identifier)) {
                return n;
            }
        }
        return null;
    }

    /** An event's {@code sound_effect}: a sound of the game's (or a mod's sounds.json) by its id. */
    static void sound(ClientLevel level, Nebula from, double x, double y, double z, String name) {
        Identifier id = Identifier.tryParse(name.contains(":") ? name : "minecraft:" + name);
        if (id == null || Minecraft.getInstance().getSoundManager().getSoundEvent(id) == null) {
            sayOnce("Hawking: " + from + ": an event plays sound " + name + ", which isn't one here"
                    + " (Bedrock's sound names aren't Java's: these are like minecraft:entity.item.pickup).");
            return;
        }
        level.playLocalSound(x, y, z, SoundEvent.createVariableRangeEvent(id), SoundSource.NEUTRAL, 1, 1, false);
    }

    /** An event's {@code log}. */
    static void log(Nebula from, String text) {
        Log.info("Hawking: " + from + " says: " + text);
    }

    private static void sayOnce(String what) {
        int now = HawkingClient.reloads();
        if (saidFor != now) {
            SAID.clear();
            saidFor = now;
        }
        if (SAID.add(what)) {
            Log.warn(what);
        }
    }

    static Loaded loaded(Nebula n) {
        int now = HawkingClient.reloads();
        if (n.loadedFor != now) {
            n.loaded = load(n);
            n.loadedFor = now;
        }
        return (Loaded) n.loaded;
    }

    private static Loaded load(Nebula n) {
        Identifier id = Identifier.parse(n.id);
        String path = "particle_effects/" + id.getPath();
        try {
            Optional<Resource> file = Minecraft.getInstance().getResourceManager()
                    .getResource(Identifier.fromNamespaceAndPath(id.getNamespace(), path + ".json"));
            if (file.isEmpty()) {
                file = Minecraft.getInstance().getResourceManager()
                        .getResource(Identifier.fromNamespaceAndPath(id.getNamespace(), path + ".particle.json"));
            }
            if (file.isEmpty()) {
                Log.error("Hawking: " + n + " has no file: put it in assets/" + id.getNamespace() + "/" + path + ".json.");
                return null;
            }
            String json;
            try (BufferedReader r = file.get().openAsReader()) {
                json = r.lines().collect(Collectors.joining("\n"));
            }
            Snowstorm.Effect fx = Snowstorm.read(n.id, json);
            TextureAtlasSprite sprite = sprite(fx);
            SingleQuadParticle.Layer layer = switch (fx.material) {
                case ALPHA -> SingleQuadParticle.Layer.OPAQUE;
                case BLEND -> SingleQuadParticle.Layer.TRANSLUCENT;
                case ADD -> HawkingClient.ownLayer(ADD, n.toString());
            };
            if (!fx.notes.isEmpty()) {
                Log.warn("Hawking: " + n + " plays without what this doesn't have yet:\n  - " + String.join("\n  - ", fx.notes));
            }
            return new Loaded(fx, sprite, layer);
        } catch (Exception e) {
            Log.error("Hawking: " + n + " can't be read (" + e.getMessage() + "): it won't show until resources reload.");
            return null;
        }
    }

    /** The particle atlas. 1.21.11 has a fallback. */
    static TextureAtlas atlas() {
        return Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(net.minecraft.data.AtlasIds.PARTICLES);
    }

    /** The effect's picture in the particle atlas; the missing one (and a note) if it isn't there. */
    private static TextureAtlasSprite sprite(Snowstorm.Effect fx) {
        TextureAtlas atlas = atlas();
        if (fx.texture == null) {
            return atlas.missingSprite();
        }
        TextureAtlasSprite s = atlas.getSprite(Identifier.parse(fx.texture));
        if (s == atlas.missingSprite()) {
            String path = fx.texture.substring(fx.texture.indexOf(':') + 1);
            fx.notes.add("no textures/particle/" + path + ".png in " + fx.texture.substring(0, fx.texture.indexOf(':'))
                    + "'s assets: drawn with the missing texture");
        }
        return s;
    }
}
