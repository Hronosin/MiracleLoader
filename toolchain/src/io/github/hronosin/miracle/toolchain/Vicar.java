package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

/**
 * The {@link Sacraments}, administered for another mod: for a library that stands in for someone
 * else's API (Miracle Embroidery, for Fabric API's content registries), so each mod's word is
 * still its own, merged by its own id, and a disagreement names the two mods, not the library.
 * Not for mods: a mod speaks for itself, through {@link Sacraments}.
 *
 * <pre>{@code
 * // transform(): only what the mods you stand in for will ask
 * Vicar.prepare(rgct, "flammable", "wax");
 * // later, when a Fabric mod calls FlammableBlockRegistry.add(block, 5, 20):
 * Vicar.of("their-mod").flammable(block, 5, 20);
 * }</pre>
 *
 * <p>Things are the game's own objects, as the mods hand them over, and each is one thing however
 * often it's named: a mod's later word on it replaces its earlier one, and {@code forget...} takes
 * it back. Pope Fabric keeps a registry per sacrament and lets anyone write in it; a vicar signs
 * every entry with the name of whoever spoke.
 */
public final class Vicar {

    /** What is installed, by MiracleToolChain or a library: each part of the game is patched once. */
    private static final Set<Sacrament> INSTALLED = EnumSet.noneOf(Sacrament.class);

    private final String mod;

    private Vicar(String mod) {
        this.mod = mod;
    }

    /**
     * In {@code transform()}: patches the game for the sacraments named by their {@link Sacraments}
     * method ({@code "fuel"}, {@code "compost"}, {@code "flammable"}, {@code "strip"}, {@code "till"},
     * {@code "flatten"}, {@code "wax"}, {@code "weather"}; {@code "transform"} for {@link #transform}), each part once however many ask, and lets the calling
     * library speak through {@link #of}.
     */
    public static void prepare(Rgct rgct, String... sacraments) {
        Objects.requireNonNull(rgct, "Vicar.prepare(null, ...): the Rgct your transform() was given");
        Set<Sacrament> wanted = EnumSet.noneOf(Sacrament.class);
        for (String name : sacraments) {
            Sacrament s = Sacrament.byMethod(name);
            if (s == null) {
                throw new IllegalArgumentException("Vicar.prepare(..., \"" + name + "\"): a Sacraments method:"
                        + " fuel, compost, flammable, strip, till, flatten, wax, weather or transform");
            }
            wanted.add(s);
        }
        if (wanted.isEmpty()) {
            return;
        }
        Faithful.foresee(rgct.modId(), Sacraments.KEY);
        install(rgct, wanted);
    }

    /** The game patched for {@code wanted}, what of it isn't yet. */
    static void install(Rgct rgct, Set<Sacrament> wanted) {
        Set<Sacrament> missing = EnumSet.noneOf(Sacrament.class);
        synchronized (INSTALLED) {
            for (Sacrament s : wanted) {
                if (INSTALLED.add(s)) {
                    missing.add(s);
                }
            }
        }
        if (!missing.isEmpty()) {
            Rubrics.install(rgct, missing);
        }
    }

    /** What libraries do to the items' default components, before the Sacraments: in the order they asked. */
    private static final List<BiConsumer<Object, Object>> PASSES = new CopyOnWriteArrayList<>();

    /**
     * In {@code transform()}: {@code pass} gets the game's items' default components each time the
     * game builds them (26.3 and newer: {@code DataComponentInitializers#runInitializers}'s map of
     * item key to {@code DataComponentMap.Builder}, and the registries it was given), before the
     * Sacraments are applied, so a mod's {@code Sacraments.fuel} has the last word on what it names.
     * The passes run in the order libraries asked.
     */
    public static void components(Rgct rgct, BiConsumer<Object, Object> pass) {
        Objects.requireNonNull(rgct, "Vicar.components(null, ...): the Rgct your transform() was given");
        PASSES.add(Objects.requireNonNull(pass, "Vicar.components(..., null): a pass"));
        install(rgct, EnumSet.of(Sacrament.FUEL));
    }

    /** Where a block transformer the game loads came from (since 1.35.0). */
    public enum Source {
        /** The game's own data (its built-in packs). */
        GAME,
        /** A mod's data: a Miracle mod's revealed scripture, or a pack a library added for its mods. */
        MOD,
        /** A datapack's. */
        DATA_PACK
    }

    /** A library's look at a block transformer as the game loads it (since 1.35.0). */
    @FunctionalInterface
    public interface TransformerPass {
        /**
         * {@code key}: the transformer's {@code ResourceKey}; {@code transforms}: its
         * {@code BlockTransformer.BlockTransformData}s, the libraries' own for its tool already
         * after the game's, to change in place; {@code lookup}: a {@code HolderGetter.Provider}
         * over the registries being loaded.
         */
        void pass(Object key, List<Object> transforms, Source source, Object lookup);
    }

    private static final List<TransformerPass> TRANSFORMER_PASSES = new CopyOnWriteArrayList<>();

    /**
     * In {@code transform()}: {@code pass} sees each block transformer the game loads (26.3 and
     * newer; the game's, a mod's or a datapack's, on each load and {@code /reload}, on a client too
     * for those it reads from its own packs), and may change its transforms; a changed list is
     * what the registry holds. The passes run in the order libraries asked, after the libraries'
     * transforms ({@link #transform}) are added to the axe's, the hoe's and the shovel's.
     */
    public static void transformers(Rgct rgct, TransformerPass pass) {
        Objects.requireNonNull(rgct, "Vicar.transformers(null, ...): the Rgct your transform() was given");
        TRANSFORMER_PASSES.add(Objects.requireNonNull(pass, "Vicar.transformers(..., null): a pass"));
        install(rgct, EnumSet.of(Sacrament.TOOLS));
    }

    /** The libraries' passes over a block transformer being loaded (Rubrics). */
    static void transformerPasses(Object key, List<Object> transforms, Source source, Object lookup) {
        for (TransformerPass p : TRANSFORMER_PASSES) {
            p.pass(key, transforms, source, lookup);
        }
    }

    /** The libraries' passes over the items' components (Rubrics, as the game builds them). */
    static void passes(Object built, Object registries) {
        for (BiConsumer<Object, Object> p : PASSES) {
            p.accept(built, registries);
        }
    }

    /** Whether the game is patched for the sacrament a {@link Sacraments} method of this name administers. */
    static boolean installed(String method) {
        synchronized (INSTALLED) {
            return INSTALLED.contains(Sacrament.byMethod(method));
        }
    }

    /**
     * Speaking for the mod {@code modId}, which must be loaded. The library calling must have
     * {@link #prepare prepared}, in {@code transform()}.
     */
    public static Vicar of(String modId) {
        Mods.Mod library = Faithful.check("Vicar.of", Sacraments.KEY);
        if (modId == null || !Mods.isLoaded(modId)) {
            throw new IllegalArgumentException(library.id() + " speaks for " + modId + " through Vicar.of, and no such mod is loaded");
        }
        return new Vicar(modId);
    }

    /** Whom this vicar speaks for. */
    public String mod() {
        return mod;
    }

    /** {@link Sacraments#fuel(java.util.function.Supplier, int)}. */
    public void fuel(ItemLike item, int ticks) {
        Sacraments.fuelOf(mod, held(item), ticks);
    }

    /** {@link Sacraments#compost(java.util.function.Supplier, float)}. */
    public void compost(ItemLike item, float chance) {
        Sacraments.compostOf(mod, held(item), chance);
    }

    /** {@link Sacraments#flammable(java.util.function.Supplier, int, int)}. */
    public void flammable(Block block, int catches, int burns) {
        Sacraments.flameOf(mod, held(block), catches, burns);
    }

    /** {@link Sacraments#strip(java.util.function.Supplier, java.util.function.Supplier)}. */
    public void strip(Block from, Block to) {
        Sacraments.transform(mod, "Vicar.strip", Sacraments.STRIP, held(from), held(to));
    }

    /** {@link Sacraments#till(java.util.function.Supplier, java.util.function.Supplier)}. */
    public void till(Block from, Block to) {
        Sacraments.transform(mod, "Vicar.till", Sacraments.TILL, held(from), held(to));
    }

    /** {@link Sacraments#flatten(java.util.function.Supplier, java.util.function.Supplier)}. */
    public void flatten(Block from, Block to) {
        Sacraments.transform(mod, "Vicar.flatten", Sacraments.FLATTEN, held(from), held(to));
    }

    /** {@link Sacraments#wax(java.util.function.Supplier, java.util.function.Supplier)}. */
    public void wax(Block from, Block to) {
        Sacraments.transform(mod, "Vicar.wax", Sacraments.WAX, held(from), held(to));
    }

    /**
     * One of the game's block transforms more (a {@code BlockTransformer.BlockTransformData}, 26.3
     * on) for {@code tool}, {@code "axe"}, {@code "hoe"} or {@code "shovel"}, in this mod's name:
     * tried after the game's own transforms and the Sacraments', the mods' in id order, each
     * mod's in the order given (since 1.34.0). Needs {@code prepare(rgct, "transform")} (the tools' hook).
     */
    public void transform(String tool, Object data) {
        Rubrics.extra(mod, Objects.requireNonNull(tool, "Vicar.transform(null, ...)"),
                Objects.requireNonNull(data, "Vicar.transform(\"" + tool + "\", null)"));
    }

    /** {@link Sacraments#weather(java.util.function.Supplier, java.util.function.Supplier)} (since 1.33.0). */
    public void weather(Block from, Block to) {
        Sacraments.Held f = held(from);
        Sacraments.Held t = held(to);
        Sacraments.transform(mod, "Vicar.weather", Sacraments.WEATHER, f, t);
        Sacraments.ticks(f, t);
    }

    /** {@link #flammable(Block, int, int)} for every block of {@code tag}, as the data says it at the time. */
    public void flammable(TagKey<Block> tag, int catches, int burns) {
        Sacraments.flameOf(mod, tagged(tag, "Vicar.flammable"), catches, burns);
    }

    /** {@link #strip(Block, Block)} for every block of {@code tag}. */
    public void strip(TagKey<Block> from, Block to) {
        Sacraments.transform(mod, "Vicar.strip", Sacraments.STRIP, tagged(from, "Vicar.strip"), held(to));
    }

    /** {@link #till(Block, Block)} for every block of {@code tag}. */
    public void till(TagKey<Block> from, Block to) {
        Sacraments.transform(mod, "Vicar.till", Sacraments.TILL, tagged(from, "Vicar.till"), held(to));
    }

    /** {@link #flatten(Block, Block)} for every block of {@code tag}. */
    public void flatten(TagKey<Block> from, Block to) {
        Sacraments.transform(mod, "Vicar.flatten", Sacraments.FLATTEN, tagged(from, "Vicar.flatten"), held(to));
    }

    /** Takes back this mod's word on the flammability of the blocks of {@code tag}. */
    public void forgetFlammable(TagKey<Block> tag) {
        Sacraments.FLAMMABLE.unsay(mod, tagged(tag, "Vicar.forgetFlammable"));
    }

    /** Takes back this mod's word on the fuel of {@code item}. */
    public void forgetFuel(ItemLike item) {
        Sacraments.FUEL.unsay(mod, held(item));
    }

    /** Takes back this mod's word on the compost chance of {@code item}. */
    public void forgetCompost(ItemLike item) {
        Sacraments.COMPOST.unsay(mod, held(item));
    }

    /** Takes back this mod's word on the flammability of {@code block}: the others', or the game's, stands. */
    public void forgetFlammable(Block block) {
        Sacraments.FLAMMABLE.unsay(mod, held(block));
    }

    /**
     * What stands of the flammability of {@code block}, said by any mod, as {@code {catches, burns}};
     * null when no mod said anything (the game's own odds stand).
     */
    public static int[] flammability(Block block) {
        Sacraments.Flame f = Sacraments.flame(Objects.requireNonNull(block, "flammability of null"));
        return f == null ? null : new int[]{f.catches(), f.burns()};
    }

    /** A tag of blocks, as the Sacraments name it; one of another registry is refused. */
    private static Sacraments.Tagged tagged(TagKey<Block> tag, String what) {
        Objects.requireNonNull(tag, what + "(null, ...)");
        if (!tag.registry().equals(net.minecraft.core.registries.Registries.BLOCK)) {
            throw new IllegalArgumentException(what + "(" + tag + ", ...): a tag of blocks");
        }
        return new Sacraments.Tagged(tag.location());
    }

    private static Sacraments.Held held(Object thing) {
        return thing == null ? null : new Sacraments.Held(thing);
    }
}
