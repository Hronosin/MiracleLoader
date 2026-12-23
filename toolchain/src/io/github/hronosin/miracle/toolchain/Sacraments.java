package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.Log;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Sacraments (boring name: {@link Uses}): what the game does with things besides holding them.
 * What burns in a furnace and for how long, what a composter takes, what catches fire, and what a
 * block becomes under an axe, a hoe, a shovel or a honeycomb.
 *
 * <pre>{@code
 * Sacraments.fuel(PEAT, 1200);                       // three quarters of a coal
 * Sacraments.fuel("minecraft:stick", 0);             // sticks burn no more
 * Sacraments.compost(HOLY_HOPS, 0.65f);              // like wheat
 * Sacraments.flammable(CEDAR_PLANKS, 5, 20);         // like planks
 * Sacraments.strip(CEDAR_LOG, STRIPPED_CEDAR_LOG);   // an axe
 * Sacraments.till(HOLY_SOIL, HOLY_FARMLAND);         // a hoe
 * Sacraments.flatten(HOLY_SOIL, HOLY_PATH);          // a shovel
 * Sacraments.wax(SILVER_BLOCK, WAXED_SILVER_BLOCK);  // a honeycomb, and an axe takes it off again
 * Sacraments.weather(SILVER_BLOCK, TARNISHED_SILVER_BLOCK); // ages as copper does; an axe scrapes it
 * }</pre>
 *
 * <p>Fabric API keeps these in seven registries (fuel, composting chances, flammable, strippable,
 * tillable, flattenable and oxidizable blocks), a class and an interface apiece; NeoForge asks a
 * data map or an item ability. The Church has had seven sacraments for a good deal longer, and
 * keeps them in one book.
 *
 * <p>Things are your own {@link Relic}s, or anyone's by id ({@code "minecraft:stick"}), or a
 * supplier ({@code () -> Items.STICK}): call from {@code onLaunch()}, when the game has no items
 * yet (touching {@code Items} there stops it), and each is looked up when the game first asks. An
 * id the game doesn't have is said once and ignored. Vanilla things work as well as yours: a mod
 * may make sticks compostable, or coal burn longer.
 *
 * <p>Since 1.32 a tag's id ({@code "#minecraft:logs"}, {@code "#minecraft:planks"}) names
 * everything in it, as the data says at the time: a datapack adding to the tag adds to the word.
 * Fuel, compost, fire, and what a tool makes of a block take tags; waxing doesn't (an axe must
 * know what to scrape back into), and what a block becomes is one block. A mod's word on a thing
 * itself beats its word on a tag holding it; between mods, the first by id stands, as always.
 *
 * <ul>
 * <li>{@code fuel(item, ticks)}: burns for {@code ticks} in a furnace, a smoker (half as long, as
 * every fuel) and a blast furnace; coal is 1600, a plank 300. 0: not a fuel, vanilla's or not.</li>
 * <li>{@code compost(item, chance)}: the chance, from 0 to 1, that one goes into a composter as
 * a layer; into an empty composter always, as in vanilla (wheat is 0.65, a pumpkin pie 1). 0: not
 * compostable.</li>
 * <li>{@code flammable(block, catches, burns)}: how readily fire spreads to it and how readily it
 * burns away, the game's two odds (planks 5 and 20, leaves 30 and 60, wool 30 and 60). 0 and 0:
 * not flammable.</li>
 * <li>{@code strip}, {@code till}, {@code flatten}: what an axe, a hoe or a shovel makes of the
 * block, with the game's sound, particles and wear. A stripped block keeps the properties the two
 * share (a log's axis); tilling and flattening need air above and a face other than the bottom,
 * and make the result's default state.</li>
 * <li>{@code wax(from, to)}: a honeycomb makes {@code from} into {@code to} (its properties kept),
 * and an axe scrapes the wax back off.</li>
 * <li>{@code weather(from, to)} (since 1.33): a block of copper's kind (the game's
 * {@code WeatheringCopper}: a {@code WeatheringCopperFullBlock}, slab, stairs, door and the rest)
 * ages from {@code from} into {@code to} as copper does, slowly, at random, sooner beside older
 * neighbours, and lightning takes the age off; an axe scrapes {@code to} back into {@code from}. A
 * block of another kind doesn't age, but the axe still scrapes. No tags: the axe must know what
 * to scrape back into.</li>
 * </ul>
 *
 * <p>Since 26.3 the game keeps fuel and compost as item components and tool uses as block
 * transformers (data); on 26.3 and newer the items get the components, so hoppers, menus and
 * everything else that asks sees them as vanilla's. Earlier the same calls fill the game's tables.
 *
 * <p><b>Merge rules.</b> A mod's last word on a thing is its word. When two mods disagree, the
 * first by mod id stands, and the disagreement is reported once with both names; load order never
 * decides. Both sides need the same: client and server each read their own.
 */
public class Sacraments {

    static final String KEY = "sacraments";

    private static final java.util.function.Predicate<Object> TAG = t -> t instanceof Tagged;

    static final Ledger<Integer> FUEL = new Ledger<>("fuel", Ledger.LOG, TAG);
    static final Ledger<Float> COMPOST = new Ledger<>("compost chance", Ledger.LOG, TAG);
    static final Ledger<Flame> FLAMMABLE = new Ledger<>("flammability", Ledger.LOG, TAG);
    static final Ledger<Object> STRIP = new Ledger<>("stripped form", Ledger.LOG, TAG);
    static final Ledger<Object> TILL = new Ledger<>("tilled form", Ledger.LOG, TAG);
    static final Ledger<Object> FLATTEN = new Ledger<>("flattened form", Ledger.LOG, TAG);
    static final Ledger<Object> WAX = new Ledger<>("waxed form");
    static final Ledger<Object> WEATHER = new Ledger<>("next weathered stage");

    protected Sacraments() {
    }

    /** The item {@code id} ({@code "minecraft:stick"}) burns for {@code ticks} in a furnace (coal: 1600). 0: not a fuel. */
    public static void fuel(String id, int ticks) {
        fuelOf(mod("Sacraments.fuel"), id(id, "Sacraments.fuel"), ticks);
    }

    /** {@link #fuel(String, int)}, for an item of your own (a {@link Relic}) or {@code () -> Items.STICK}. */
    public static void fuel(Supplier<? extends ItemLike> item, int ticks) {
        fuelOf(mod("Sacraments.fuel"), item, ticks);
    }

    /** The item {@code id} goes into a composter as a layer with {@code chance}, 0 to 1. 0: not compostable. */
    public static void compost(String id, float chance) {
        compostOf(mod("Sacraments.compost"), id(id, "Sacraments.compost"), chance);
    }

    /** {@link #compost(String, float)}, for an item of your own. */
    public static void compost(Supplier<? extends ItemLike> item, float chance) {
        compostOf(mod("Sacraments.compost"), item, chance);
    }

    /**
     * Fire spreads to the block {@code id} with odds {@code catches} and burns it away with odds
     * {@code burns} (planks: 5 and 20). 0 and 0: not flammable.
     */
    public static void flammable(String id, int catches, int burns) {
        flameOf(mod("Sacraments.flammable"), id(id, "Sacraments.flammable"), catches, burns);
    }

    /** {@link #flammable(String, int, int)}, for a block of your own. */
    public static void flammable(Supplier<? extends Block> block, int catches, int burns) {
        flameOf(mod("Sacraments.flammable"), block, catches, burns);
    }

    /** An axe makes the block {@code from} into {@code to}, keeping the properties they share. */
    public static void strip(String from, String to) {
        transform(mod("Sacraments.strip"), "Sacraments.strip", STRIP, id(from, "Sacraments.strip"), id(to, "Sacraments.strip"));
    }

    /** {@link #strip(String, String)}, for blocks of your own. */
    public static void strip(Supplier<? extends Block> from, Supplier<? extends Block> to) {
        transform(mod("Sacraments.strip"), "Sacraments.strip", STRIP, from, to);
    }

    /** A hoe makes the block {@code from} into {@code to}, with air above it. */
    public static void till(String from, String to) {
        transform(mod("Sacraments.till"), "Sacraments.till", TILL, id(from, "Sacraments.till"), id(to, "Sacraments.till"));
    }

    /** {@link #till(String, String)}, for blocks of your own. */
    public static void till(Supplier<? extends Block> from, Supplier<? extends Block> to) {
        transform(mod("Sacraments.till"), "Sacraments.till", TILL, from, to);
    }

    /** A shovel makes the block {@code from} into {@code to}, with air above it. */
    public static void flatten(String from, String to) {
        transform(mod("Sacraments.flatten"), "Sacraments.flatten", FLATTEN, id(from, "Sacraments.flatten"), id(to, "Sacraments.flatten"));
    }

    /** {@link #flatten(String, String)}, for blocks of your own. */
    public static void flatten(Supplier<? extends Block> from, Supplier<? extends Block> to) {
        transform(mod("Sacraments.flatten"), "Sacraments.flatten", FLATTEN, from, to);
    }

    /** A honeycomb makes the block {@code from} into {@code to}, and an axe {@code to} back into {@code from}. */
    public static void wax(String from, String to) {
        transform(mod("Sacraments.wax"), "Sacraments.wax", WAX, noTag(id(from, "Sacraments.wax"), "Sacraments.wax",
                "a tag isn't waxed: name each block"), id(to, "Sacraments.wax"));
    }

    /** {@link #wax(String, String)}, for blocks of your own. */
    public static void wax(Supplier<? extends Block> from, Supplier<? extends Block> to) {
        transform(mod("Sacraments.wax"), "Sacraments.wax", WAX, from, to);
    }

    /** A block of copper's kind ages from {@code from} into {@code to}, and an axe scrapes {@code to} back into {@code from}. */
    public static void weather(String from, String to) {
        Object f = noTag(id(from, "Sacraments.weather"), "Sacraments.weather", "a tag doesn't age: name each block");
        Object t = id(to, "Sacraments.weather");
        transform(mod("Sacraments.weather"), "Sacraments.weather", WEATHER, f, t);
        ticks(f, t);
    }

    /** {@link #weather(String, String)}, for blocks of your own. */
    public static void weather(Supplier<? extends Block> from, Supplier<? extends Block> to) {
        transform(mod("Sacraments.weather"), "Sacraments.weather", WEATHER, from, to);
        ticks(from, to);
    }

    /**
     * Whether every block is registered: before, weathering answers as the game alone would
     * (blocks being registered ask, and ours may not be there yet).
     */
    static volatile boolean registered;

    /**
     * A block's states know whether they tick at random, asked once (when they're made, or when
     * the registries freeze); one that ages must, so a word said later tells them again.
     */
    static void ticks(Object... things) {
        if (!registered) {
            return;
        }
        for (Object thing : things) {
            if (block(thing) instanceof Block b) {
                for (net.minecraft.world.level.block.state.BlockState s : b.getStateDefinition().getPossibleStates()) {
                    s.initCache();  // as the game does once: its caches again, ticking included
                }
            }
        }
    }

    /** Every registered block said to age, told again whether it ticks: once, as the registries freeze. */
    static void registered() {
        registered = true;
        WEATHER.standing(Sacraments::block, Sacraments::block).forEach((from, to) -> ticks(new Held(from), new Held(to)));
    }

    /** A thing handed over as it is (a {@link Vicar}'s): one per object, so a word on it can be taken back. */
    record Held(Object thing) implements Supplier<Object> {
        @Override
        public Object get() {
            return thing;
        }

        @Override
        public String toString() {
            return String.valueOf(thing);
        }
    }

    /**
     * A tag, by its id ({@code "#minecraft:logs"}): a word on it is a word on everything in it,
     * whoever adds to it, as the data says it at the time. A mod's word on a thing itself beats
     * its word on a tag holding it. A tag nobody defines holds nothing.
     */
    record Tagged(Identifier id) {
        @Override
        public String toString() {
            return "#" + id;
        }
    }

    private static Object noTag(Object thing, String what, String why) {
        if (thing instanceof Tagged t) {
            throw new IllegalArgumentException(what + "(\"" + t + "\", ...): " + why);
        }
        return thing;
    }

    /** A thing named by its id, looked up when first asked for. */
    private record Named(Identifier id) {
        @Override
        public String toString() {
            return id.toString();
        }
    }

    private static Object id(String id, String what) {
        boolean tag = id != null && id.startsWith("#");
        Identifier parsed = id == null ? null : Identifier.tryParse(tag ? id.substring(1) : id);
        if (parsed == null) {
            throw new IllegalArgumentException(what + "(\"" + id + "\", ...): an id, like \"minecraft:stick\", or a tag's, like \"#minecraft:logs\"");
        }
        return tag ? new Tagged(parsed) : new Named(parsed);
    }

    /** The mod calling {@code what}, checked as every part of the library checks it. */
    private static String mod(String what) {
        return Faithful.check(what, KEY).id();
    }

    static void fuelOf(String mod, Object item, int ticks) {
        Objects.requireNonNull(item, "fuel of what?");
        if (ticks < 0) {
            throw new IllegalArgumentException("Sacraments.fuel(..., " + ticks + "): ticks from 0 (0: not a fuel)");
        }
        FUEL.say(mod, item, ticks);
    }

    static void compostOf(String mod, Object item, float chance) {
        Objects.requireNonNull(item, "compost of what?");
        if (!(chance >= 0 && chance <= 1)) {
            throw new IllegalArgumentException("Sacraments.compost(..., " + chance + "): a chance from 0 to 1 (0: not compostable)");
        }
        COMPOST.say(mod, item, chance);
    }

    static void flameOf(String mod, Object block, int catches, int burns) {
        Objects.requireNonNull(block, "flammable, what?");
        if (catches < 0 || burns < 0) {
            throw new IllegalArgumentException("Sacraments.flammable(..., " + catches + ", " + burns + "): odds from 0");
        }
        FLAMMABLE.say(mod, block, new Flame(catches, burns));
    }

    static void transform(String mod, String what, Ledger<Object> ledger, Object from, Object to) {
        if (from == null) {
            throw new IllegalArgumentException(what + "(null, " + to + "): from what?");
        }
        if (to == null) {
            throw new IllegalArgumentException(what + "(" + from + ", null): into what?");
        }
        if (to instanceof Tagged t) {
            throw new IllegalArgumentException(what + "(" + from + ", \"" + t + "\"): into one block, not a tag");
        }
        ledger.say(mod, from, to);
    }

    /** The game's two odds for a block, as fire reads them. */
    record Flame(int catches, int burns) {
        @Override
        public String toString() {
            return catches + "/" + burns;
        }
    }

    // --- what stands, for the Rubrics (game code, run once the registries are built) ------------

    // --- what stands for one thing, tags included -------------------------------------------------

    private static final Map<Identifier, Object> ITEM_TAGS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<Identifier, Object> BLOCK_TAGS = new java.util.concurrent.ConcurrentHashMap<>();

    /** The game's tag of items {@code t} names. */
    @SuppressWarnings("unchecked")
    static net.minecraft.tags.TagKey<net.minecraft.world.item.Item> itemTag(Tagged t) {
        return (net.minecraft.tags.TagKey<net.minecraft.world.item.Item>) ITEM_TAGS.computeIfAbsent(t.id(),
                id -> net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, id));
    }

    /** The game's tag of blocks {@code t} names. */
    @SuppressWarnings("unchecked")
    static net.minecraft.tags.TagKey<Block> blockTag(Tagged t) {
        return (net.minecraft.tags.TagKey<Block>) BLOCK_TAGS.computeIfAbsent(t.id(),
                id -> net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, id));
    }

    /** Whether an item is in a tag, as the game's tags say now: before they're bound (a mod's init), none is. */
    static final java.util.function.BiPredicate<Object, Object> ITEMS_NOW = (tag, item) -> {
        try {
            return BuiltInRegistries.ITEM.wrapAsHolder((net.minecraft.world.item.Item) item).is(itemTag((Tagged) tag));
        } catch (IllegalStateException unbound) {
            return false;
        }
    };

    /** Whether a block is in a tag, as the game's tags say now: before they're bound, none is. */
    static final java.util.function.BiPredicate<Object, Object> BLOCKS_NOW = (tag, block) -> {
        try {
            return ((Block) block).defaultBlockState().is(blockTag((Tagged) tag));
        } catch (IllegalStateException unbound) {
            return false;
        }
    };

    /** The fuel of {@code item}, tags as {@code holds} says; null: no mod's word. */
    static Integer fuel(Object item, java.util.function.BiPredicate<Object, Object> holds) {
        return FUEL.of(item, Sacraments::item, v -> v, holds);
    }

    static Float compost(Object item, java.util.function.BiPredicate<Object, Object> holds) {
        return COMPOST.of(item, Sacraments::item, v -> v, holds);
    }

    static Flame flame(Object block) {
        return FLAMMABLE.of(block, Sacraments::block, v -> v, BLOCKS_NOW);
    }

    static Object stripped(Object block) {
        return STRIP.of(block, Sacraments::block, Sacraments::block, BLOCKS_NOW);
    }

    static Object tilled(Object block) {
        return TILL.of(block, Sacraments::block, Sacraments::block, BLOCKS_NOW);
    }

    static Object flattened(Object block) {
        return FLATTEN.of(block, Sacraments::block, Sacraments::block, BLOCKS_NOW);
    }

    /**
     * Each of {@code items} with a fuel word standing, and its ticks (tags as {@code holds} says):
     * only the things named, when no word is on a tag.
     */
    static void eachFuel(Iterable<?> items, java.util.function.BiPredicate<Object, Object> holds,
                         java.util.function.BiConsumer<Object, Integer> to) {
        if (!FUEL.hasGroups()) {
            fuels().forEach(to);
            return;
        }
        for (Object item : items) {
            Integer v = fuel(item, holds);
            if (v != null) {
                to.accept(item, v);
            }
        }
    }

    /** {@link #eachFuel}, for compost chances. */
    static void eachCompost(Iterable<?> items, java.util.function.BiPredicate<Object, Object> holds,
                            java.util.function.BiConsumer<Object, Float> to) {
        if (!COMPOST.hasGroups()) {
            composts().forEach(to);
            return;
        }
        for (Object item : items) {
            Float v = compost(item, holds);
            if (v != null) {
                to.accept(item, v);
            }
        }
    }

    static Map<Object, Integer> fuels() {
        return FUEL.standing(Sacraments::item);
    }

    static Map<Object, Float> composts() {
        return COMPOST.standing(Sacraments::item);
    }

    static Map<Object, Flame> flames() {
        return FLAMMABLE.standing(Sacraments::block);
    }

    static Map<Object, Object> stripped() {
        return STRIP.standing(Sacraments::block, Sacraments::block);
    }

    static Map<Object, Object> tilled() {
        return TILL.standing(Sacraments::block, Sacraments::block);
    }

    static Map<Object, Object> flattened() {
        return FLATTEN.standing(Sacraments::block, Sacraments::block);
    }

    static Map<Object, Object> weathered() {
        return WEATHER.standing(Sacraments::block, Sacraments::block);
    }

    /** What an axe scrapes each weathered block back into: {@link #weathered()} the other way. */
    static Map<Object, Object> unweathered() {
        return UNWEATHERED.of(weathered());
    }

    /** What an axe scrapes each waxed block back into: {@link #waxed()} the other way. */
    static Map<Object, Object> unwaxed() {
        return UNWAXED.of(waxed());
    }

    private static final Back UNWEATHERED = new Back("weathered stage");
    private static final Back UNWAXED = new Back("waxed form");

    /**
     * A map of blocks the other way, made again when the map it turns is another. Two blocks
     * becoming one: the first by id is scraped back into, and that's said once.
     */
    static final class Back {
        private final String what;
        private final Set<List<Object>> reported = new java.util.HashSet<>();
        private Map<Object, Object> forthFor;
        private Map<Object, Object> back;

        Back(String what) {
            this.what = what;
        }

        synchronized Map<Object, Object> of(Map<Object, Object> forth) {
            if (forth != forthFor) {
                Map<Object, Object> made = new java.util.HashMap<>();
                forth.forEach((from, to) -> {
                    Object other = made.get(to);
                    if (other == null || name(from).compareTo(name(other)) < 0) {
                        made.put(to, from);
                    }
                });
                forth.forEach((from, to) -> {
                    Object chosen = made.get(to);
                    if (chosen != from && reported.add(List.of(to, from, chosen))) {
                        Log.warn("MiracleToolChain: Sacraments: " + chosen + " and " + from + " both have " + to + " as their "
                                + what + "; an axe makes it " + chosen + " (the first by id)");
                    }
                });
                back = made;
                forthFor = forth;
            }
            return back;
        }

        private static String name(Object block) {
            return String.valueOf(BuiltInRegistries.BLOCK.getKey((Block) block));
        }
    }

    static Map<Object, Object> waxed() {
        return WAX.standing(Sacraments::block, Sacraments::block);
    }

    private static final java.util.Set<Object> UNKNOWN = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** The item a thing names, or null (said once) for an id the game doesn't have. */
    private static Object item(Object thing) {
        if (thing instanceof Named n) {
            Object item = BuiltInRegistries.ITEM.getOptional(n.id()).orElse(null);
            if (item == null && UNKNOWN.add(n)) {
                Log.warn("MiracleToolChain: Sacraments: there's no item " + n + "; what was said of it is ignored");
            }
            return item;
        }
        return ((ItemLike) ((Supplier<?>) thing).get()).asItem();
    }

    /** The block a thing names, or null (said once) for an id the game doesn't have. */
    private static Object block(Object thing) {
        if (thing instanceof Named n) {
            Object block = BuiltInRegistries.BLOCK.getOptional(n.id()).orElse(null);
            if (block == null && UNKNOWN.add(n)) {
                Log.warn("MiracleToolChain: Sacraments: there's no block " + n + "; what was said of it is ignored");
            }
            return block;
        }
        return (Block) ((Supplier<?>) thing).get();
    }
}
