package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.Log;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.RandomSource;

import java.io.BufferedReader;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Nebulae on the client: the file read (once per resource reload, when an emitter first needs
 * it), its picture found in the particle atlas, its layer chosen by its material; and the
 * emitter made where the game asks for one of its particles.
 */
final class NebulaClient {

    /** The game's own particle shaders, added rather than blended: for {@code particles_add}. */
    private static final Lensing.Pipeline ADD = Lensing.pipeline("event-horizon:nebula_additive")
            .like(Lensing.Base.PARTICLE).blend(Lensing.Blend.ADDITIVE).gameShaders();

    /** An effect ready to play: as read, with its picture and its layer. */
    record Loaded(Snowstorm.Effect fx, TextureAtlasSprite sprite, SingleQuadParticle.Layer layer) {
    }

    private NebulaClient() {
    }

    /** The provider's particle: an emitter, or nothing if the effect can't be played. */
    static Particle emitter(Nebula n, ClientLevel level, double x, double y, double z, RandomSource random) {
        Loaded l = loaded(n);
        return l == null ? null : new NebulaEmitter(level, x, y, z, n, l, random.nextLong());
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

    /** The effect's picture in the particle atlas; the missing one (and a note) if it isn't there. */
    private static TextureAtlasSprite sprite(Snowstorm.Effect fx) {
        AbstractTexture t = Minecraft.getInstance().getTextureManager().getTexture(SingleQuadParticle.Layer.TRANSLUCENT.textureAtlasLocation());
        if (!(t instanceof TextureAtlas atlas)) {
            throw new IllegalStateException("the particle atlas isn't an atlas here");
        }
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
