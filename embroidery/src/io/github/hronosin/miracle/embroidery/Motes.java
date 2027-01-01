package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.client.particle.v1.FabricSpriteSet;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleResources;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Fabric API's particle providers ({@code fabric-particles-v1}'s {@code ParticleProviderRegistry}):
 * a mod's providers for its particle types, kept until the game makes its own, then put where the
 * game keeps them. A provider with sprites gets a sprite set of the game's, which the game fills
 * from the particle's {@code particles/<id>.json} at every resource reload, as its own particles'.
 * 26.3 keeps them in its particle resources (by the type's number, the sprites by its id); 26.4 in
 * its client registry of particle providers (the sprites in a map by the same key): its fallback.
 */
public final class Motes implements ParticleProviderRegistry {

    public static final Motes INSTANCE = new Motes();

    /** One registration: a provider, or one made of sprites. */
    record Entry(ParticleType<?> type, ParticleProvider<?> provider, PendingParticleProvider<?> pending) {
    }

    private static final List<Entry> PENDING = new ArrayList<>();

    /** The game's particle resources (26.3) once they're made; registrations then go straight in. */
    private static Object live;

    /** Whether the registrations went in (26.4: the client registries' freeze is near). */
    private static boolean flushed;

    private Motes() {
    }

    @Override
    public <T extends ParticleOptions> void register(ParticleType<T> type, ParticleProvider<T> provider) {
        add(new Entry(Objects.requireNonNull(type, "particle type"), Objects.requireNonNull(provider, "provider"), null));
    }

    @Override
    public <T extends ParticleOptions> void register(ParticleType<T> type, PendingParticleProvider<T> provider) {
        add(new Entry(Objects.requireNonNull(type, "particle type"), null, Objects.requireNonNull(provider, "provider")));
    }

    private static synchronized void add(Entry e) {
        PENDING.add(e);
        if (flushed) {
            apply(e);
        }
    }

    /**
     * The game makes its particle providers: the registrations so far go in, those after straight
     * in ({@code resources} the game's particle resources on 26.3, null on 26.4).
     */
    static synchronized void flush(Object resources) {
        if (resources != null) {
            live = resources;      // 26.3: every particle resources the game makes gets them all
        } else if (flushed) {
            return;                // 26.4: once, into the registry
        }
        flushed = true;
        for (Entry e : PENDING) {
            apply(e);
        }
    }

    /** A registration made what the game keeps: the provider, with its sprites when it asks for them. */
    static void apply(Entry e) {
        ParticleProvider<?> provider = e.provider();
        SpriteSet sprites = null;
        if (e.pending() != null) {
            sprites = newSpriteSet();
            provider = e.pending().create(new Sprites(sprites));
        }
        store(e.type(), provider, sprites);
    }

    /** 26.3: into the particle resources' maps (the sprites by the type's id, the provider by its number). */
    @SuppressWarnings("unchecked")
    static void store(ParticleType<?> type, ParticleProvider<?> provider, SpriteSet sprites) {
        Object resources = live;
        if (sprites != null) {
            ((Map<Identifier, Object>) Wire.get(Reach.SPRITE_SETS, resources)).put(BuiltInRegistries.PARTICLE_TYPE.getKey(type), sprites);
        }
        ((it.unimi.dsi.fastutil.ints.Int2ObjectMap<ParticleProvider<?>>) Wire.get(Reach.PROVIDERS, resources))
                .put(BuiltInRegistries.PARTICLE_TYPE.getId(type), provider);
    }

    /** A sprite set of the game's (empty until the next resource reload fills it). */
    static SpriteSet newSpriteSet() {
        try {
            return (SpriteSet) Reach.NEW_SPRITE_SET.newInstance();
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Miracle Embroidery: can't make a sprite set for a mod's particle", ex);
        }
    }

    static final class Reach {
        static final Class<?> MUTABLE = mutable();
        static final Constructor<?> NEW_SPRITE_SET = constructor();
        static final Field SPRITES = Wire.field(MUTABLE, "sprites");
        static final Field SPRITE_SETS = field(ParticleResources.class, "spriteSets");
        static final Field PROVIDERS = field(ParticleResources.class, "providers");

        private static Class<?> mutable() {
            try {
                return Class.forName("net.minecraft.client.particle.ParticleResources$MutableSpriteSet", false,
                        ParticleResources.class.getClassLoader());
            } catch (ClassNotFoundException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        private static Constructor<?> constructor() {
            try {
                Constructor<?> c = MUTABLE.getDeclaredConstructor();
                c.setAccessible(true);
                return c;
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        /** A field of this version's (26.4 has others: null then, its fallback doesn't ask). */
        private static Field field(Class<?> owner, String name) {
            try {
                return Wire.field(owner, name);
            } catch (IllegalStateException e) {
                return null;
            }
        }
    }

    /** Fabric's sprite set: the game's, with its atlas and sprites to be read. */
    static final class Sprites implements FabricSpriteSet {

        private final SpriteSet delegate;

        Sprites(SpriteSet delegate) {
            this.delegate = delegate;
        }

        @Override
        public TextureAtlas getAtlas() {
            return Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES);
        }

        @Override
        @SuppressWarnings("unchecked")
        public List<TextureAtlasSprite> getSprites() {
            return (List<TextureAtlasSprite>) Wire.get(Reach.SPRITES, delegate);
        }

        @Override
        public TextureAtlasSprite get(int index, int max) {
            return delegate.get(index, max);
        }

        @Override
        public TextureAtlasSprite get(RandomSource random) {
            return delegate.get(random);
        }

        @Override
        public TextureAtlasSprite first() {
            return delegate.first();
        }

        /** The sprites' count (26.4's {@code SpriteSet.size}). */
        public int size() {
            return getSprites().size();
        }
    }
}
