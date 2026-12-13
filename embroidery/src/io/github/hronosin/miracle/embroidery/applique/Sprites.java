package io.github.hronosin.miracle.embroidery.applique;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadAtlas;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadView;
import net.fabricmc.fabric.api.client.renderer.v1.sprite.SpriteFinder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Sprite finders: an atlas's sprites in a grid of cells, each with the sprites it touches. */
public final class Sprites {
    private static final int CELLS = 32;
    private static final Field SPRITES;
    private static final Map<TextureAtlas, Finder> FINDERS = new WeakHashMap<>();

    static {
        try {
            SPRITES = TextureAtlas.class.getDeclaredField("sprites");
            SPRITES.setAccessible(true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Miracle Embroidery: the game's TextureAtlas has no sprites", e);
        }
    }

    private Sprites() {
    }

    public static SpriteFinder finder(QuadAtlas atlas) {
        return finder(Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(atlas.getId()));
    }

    /** The atlas's finder, made again when its sprites are (a reload). */
    @SuppressWarnings("unchecked")
    public static synchronized SpriteFinder finder(TextureAtlas atlas) {
        List<TextureAtlasSprite> sprites;
        try {
            sprites = (List<TextureAtlasSprite>) SPRITES.get(atlas);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
        Finder f = FINDERS.get(atlas);
        if (f == null || f.sprites != sprites) {
            f = new Finder(atlas.missingSprite(), sprites);
            FINDERS.put(atlas, f);
        }
        return f;
    }

    private static final Map<SpriteLoader.Preparations, Finder> PREPARED = new WeakHashMap<>();

    /** The finder of an atlas being made (a reload's {@code Preparations}): its sprites, as they'll be. */
    public static synchronized SpriteFinder finder(SpriteLoader.Preparations preparations) {
        return PREPARED.computeIfAbsent(preparations, p -> new Finder(p.missing(), List.copyOf(p.regions().values())));
    }

    private static final class Finder implements SpriteFinder {
        final List<TextureAtlasSprite> sprites;
        private final TextureAtlasSprite missing;
        private final List<List<TextureAtlasSprite>> cells = new ArrayList<>();

        Finder(TextureAtlasSprite missing, List<TextureAtlasSprite> sprites) {
            this.missing = missing;
            this.sprites = sprites;
            for (int i = 0; i < CELLS * CELLS; i++) {
                cells.add(new ArrayList<>());
            }
            if (sprites != null) {
                for (TextureAtlasSprite s : sprites) {
                    int u0 = cell(s.getU0());
                    int u1 = cell(s.getU1());
                    int v0 = cell(s.getV0());
                    int v1 = cell(s.getV1());
                    for (int u = u0; u <= u1; u++) {
                        for (int v = v0; v <= v1; v++) {
                            cells.get(u * CELLS + v).add(s);
                        }
                    }
                }
            }
        }

        private static int cell(float x) {
            return Math.clamp((int) (x * CELLS), 0, CELLS - 1);
        }

        @Override
        public TextureAtlasSprite find(QuadView quad) {
            float u = 0;
            float v = 0;
            for (int i = 0; i < 4; i++) {
                u += quad.u(i);
                v += quad.v(i);
            }
            return find(u / 4, v / 4);
        }

        @Override
        public TextureAtlasSprite find(float u, float v) {
            for (TextureAtlasSprite s : cells.get(cell(u) * CELLS + cell(v))) {
                if (u >= s.getU0() && u <= s.getU1() && v >= s.getV0() && v <= s.getV1()) {
                    return s;
                }
            }
            return missing;
        }
    }
}
