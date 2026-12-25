package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.Log;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.BlockTransformer;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.BlockTransformers;
import net.minecraft.world.item.component.Compostable;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProviders;
import net.minecraft.world.level.storage.loot.providers.number.floats.ResolvableFloat;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The {@link Sacraments} at work, from 26.3 on: fuel and compost are item components there, and
 * what tools make of blocks is data (block transformers). Items get the components as the game
 * builds them (on every data reload), so everything that asks an item sees them. A composter rolls
 * our chances itself: a component holds only a fixed number or a data reference. A tool on one of
 * our blocks runs a transformer of its own, made from the game's own for that tool (its sound,
 * particles and wear) with our result, so it plays out as vanilla's. Older versions have fallbacks.
 * Touches no game class itself: it's loaded at startup.
 */
final class Rubrics {

    private Rubrics() {
    }

    /** Whether the items' components are hooked: fuel and compost share the hook, asked for once or twice. */
    private static boolean components;

    /** Whether block transformers are hooked: tools and weathering share the hook. */
    private static boolean transformers;

    /** The libraries' transforms per tool, then per mod (in id order), each mod's in the order given. */
    private static final Map<String, java.util.TreeMap<String, List<Object>>> EXTRAS = new HashMap<>();  // the game's types only in Hands
    private static volatile long extrasVersion;

    /** One transform more for {@code tool} ({@code axe}, {@code hoe}, {@code shovel}), after the game's own. */
    static synchronized void extra(String mod, String tool, Object data) {
        if (!(tool.equals("axe") || tool.equals("hoe") || tool.equals("shovel"))) {
            throw new IllegalArgumentException("Vicar.transform(\"" + tool + "\", ...): axe, hoe or shovel");
        }
        if (!Hands.isTransform(data)) {
            throw new IllegalArgumentException("Vicar.transform(\"" + tool + "\", " + data + "): one of the game's block transforms");
        }
        said(mod, tool, data);
    }

    /** {@link #extra}, its words checked: kept by tool, then by mod id, each mod's in order. */
    static synchronized void said(String mod, String tool, Object data) {
        EXTRAS.computeIfAbsent(tool, t -> new java.util.TreeMap<>()).computeIfAbsent(mod, m -> new ArrayList<>()).add(data);
        extrasVersion++;
    }

    static long extrasVersion() {
        return extrasVersion;
    }

    static synchronized List<Object> extras(String tool) {
        List<Object> all = new ArrayList<>();
        java.util.TreeMap<String, List<Object>> byMod = EXTRAS.get(tool);
        if (byMod != null) {
            byMod.values().forEach(all::addAll);
        }
        return all;
    }

    static void install(Rgct rgct, Set<Sacrament> wanted) {
        if ((wanted.contains(Sacrament.FUEL) || wanted.contains(Sacrament.COMPOST)) && !components) {
            components = true;
            rgct.target("net.minecraft.core.component.DataComponentInitializers")
                    .method("runInitializers", "(Lnet/minecraft/core/HolderLookup$Provider;)Ljava/util/Map;")
                    .interceptReturn(ctx -> Hands.components(ctx.returnValue(), ctx.arg(0)));
            // words on tags: an item's components are bound after the server's tags are, so they're settled there
            rgct.target("net.minecraft.core.Holder$Reference")
                    .method("bindComponents", "(Lnet/minecraft/core/component/DataComponentMap;)V")
                    .interceptHead(ctx -> {
                        Object bound = Hands.tagged(ctx.self(), ctx.arg(0));
                        if (bound != null) {
                            ctx.setArg(0, bound);
                        }
                    });
        }
        if (wanted.contains(Sacrament.COMPOST)) {
            rgct.target("net.minecraft.world.level.block.ComposterBlock")
                    .method("addLayer", "(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/level/block/state/BlockState;"
                            + "Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;"
                            + "Lnet/minecraft/world/item/component/Compostable;)Lnet/minecraft/world/level/block/state/BlockState;")
                    .interceptHead(ctx -> {
                        Object layers = Hands.roll(ctx.arg(1), ctx.arg(2), ctx.arg(4));
                        if (layers != null) {
                            ctx.setArg(4, layers);
                        }
                    });
        }
        if (wanted.contains(Sacrament.FIRE)) {
            fire(rgct);
        }
        if ((wanted.contains(Sacrament.TOOLS) || wanted.contains(Sacrament.WEATHER)) && !transformers) {
            transformers = true;  // an axe scrapes weathering off by a transformer too
            rgct.target("net.minecraft.core.component.BlockTransformer")
                    .method("transformBlock", "(Lnet/minecraft/world/item/context/UseOnContext;)Lnet/minecraft/world/InteractionResult;")
                    .interceptHead(ctx -> {
                        Object r = Hands.transform(ctx.self(), ctx.arg(0));
                        if (r != null) {
                            ctx.cancel(r);
                        }
                    });
        }
        if (wanted.contains(Sacrament.WEATHER)) {
            weather(rgct);
        }
        if (wanted.contains(Sacrament.TOOLS)) {
            // as the game loads a block transformer: the libraries' transforms added, their passes run (as Fabric's at load)
            rgct.target("net.minecraft.resources.RegistryLoadTask$PendingRegistration")
                    .method("loadFromResource", "(Lcom/mojang/serialization/Decoder;Lnet/minecraft/resources/RegistryOps;"
                            + "Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/server/packs/resources/Resource;)Lcom/mojang/datafixers/util/Either;")
                    .interceptReturn(ctx -> {
                        Object r = Hands.loaded(ctx.arg(1), ctx.arg(2), ctx.arg(3), ctx.returnValue());
                        if (r != null) {
                            ctx.setReturnValue(r);
                        }
                    });
            rgct.target("net.minecraft.world.item.HoneycombItem")
                    .method("getWaxed", "(Lnet/minecraft/world/level/block/state/BlockState;)Ljava/util/Optional;")
                    .interceptReturn(ctx -> {
                        Object r = Hands.waxed(ctx.arg(0));
                        if (r != null) {
                            ctx.setReturnValue(r);
                        }
                    });
        }
    }

    /** Fire asks a block's two odds of these two methods, on every version. */
    static void fire(Rgct rgct) {
        rgct.target("net.minecraft.world.level.block.FireBlock")
                .method("getIgniteOdds", "(Lnet/minecraft/world/level/block/state/BlockState;)I")
                .interceptReturn(ctx -> {
                    Integer odds = Hands.odds(ctx.arg(0), true);
                    if (odds != null) {
                        ctx.setReturnValue(odds);
                    }
                });
        rgct.target("net.minecraft.world.level.block.FireBlock")
                .method("getBurnOdds", "(Lnet/minecraft/world/level/block/state/BlockState;)I")
                .interceptReturn(ctx -> {
                    Integer odds = Hands.odds(ctx.arg(0), false);
                    if (odds != null) {
                        ctx.setReturnValue(odds);
                    }
                });
    }

    /**
     * Weathering, on every version: what a block ages into and back from, and where it started
     * (lightning's question), ours for blocks with a word, once every block is registered.
     */
    static void weather(Rgct rgct) {
        rgct.target("net.minecraft.world.level.block.WeatheringCopper")
                .method("getNext", "(Lnet/minecraft/world/level/block/Block;)Ljava/util/Optional;")
                .interceptReturn(ctx -> {
                    Object r = Hands.aged(ctx.arg(0), Sacraments::weathered);
                    if (r != null) {
                        ctx.setReturnValue(r);
                    }
                });
        rgct.target("net.minecraft.world.level.block.WeatheringCopper")
                .method("getPrevious", "(Lnet/minecraft/world/level/block/Block;)Ljava/util/Optional;")
                .interceptReturn(ctx -> {
                    Object r = Hands.aged(ctx.arg(0), Sacraments::unweathered);
                    if (r != null) {
                        ctx.setReturnValue(r);
                    }
                });
        rgct.target("net.minecraft.world.level.block.WeatheringCopper")
                .method("getFirst", "(Lnet/minecraft/world/level/block/Block;)Lnet/minecraft/world/level/block/Block;")
                .interceptReturn(ctx -> {
                    Object r = Hands.first(ctx.arg(0));
                    if (r != null) {
                        ctx.setReturnValue(r);
                    }
                });
        Creation.afterFreeze(rgct, () -> Sacraments.registered());     // a lambda: naming the method would load Sacraments, and with it the game's classes, before the patches are in
    }

    /** What a tool does to a block; an axe's in the order of the game's (strip, scrape, wax off). */
    private enum Way {
        STRIP, SCRAPE, UNWAX, TILL, FLATTEN, WAX
    }

    private static final class Hands {

        private static final Compostable ONE = new Compostable(new ResolvableInt.Constant(1));
        private static final Compostable NONE = new Compostable(new ResolvableInt.Constant(0));
        /** Our compost components, each its own object, and their chances. */
        private static final Map<Object, Float> CHANCES = new IdentityHashMap<>();
        private static final Set<Object> UNKNOWN = java.util.concurrent.ConcurrentHashMap.newKeySet();
        /** Set while one of our own transformers runs, which the hook leaves alone. */
        private static final ThreadLocal<Boolean> OURS = new ThreadLocal<>();

        private Hands() {
        }

        @SuppressWarnings("unchecked")
        static void components(Object built, Object registries) {
            Vicar.passes(built, registries);  // libraries' (Embroidery's Fabric mods'), so the Sacraments come last
            Map<ResourceKey<?>, DataComponentMap.Builder> map = (Map<ResourceKey<?>, DataComponentMap.Builder>) built;
            // the new tags aren't bound yet: words on them are settled as the components are bound (tagged)
            Sacraments.eachFuel(BuiltInRegistries.ITEM, NOT_YET, (item, ticks) -> {
                DataComponentMap.Builder b = builder(map, item);
                if (b != null) {
                    fuel(b, ticks);
                }
            });
            Sacraments.eachCompost(BuiltInRegistries.ITEM, NOT_YET, (item, chance) -> {
                DataComponentMap.Builder b = builder(map, item);
                if (b != null) {
                    compost(b, chance);
                }
            });
        }

        /** Tags as the components are made: none is bound yet. */
        private static final java.util.function.BiPredicate<Object, Object> NOT_YET = (tag, item) -> false;

        private static void fuel(DataComponentMap.Builder b, int ticks) {
            b.set(DataComponents.COOKING_FUEL, ticks > 0 ? new CookingFuel(new ResolvableInt.Constant(ticks),
                    ResolvableFloat.fromKey(ContextFloatProviders.COOKING_DEFAULT_SPEED_MULTIPLIER)) : null);
        }

        private static void compost(DataComponentMap.Builder b, float chance) {
            b.set(DataComponents.COMPOSTABLE, chance > 0 ? marker(chance) : null);
        }

        /**
         * An item's components as they're bound, with what stands now its tags are (the server
         * binds tags, then components): null when no word on a tag is anywhere, or none changes it.
         * A word on the item itself was put in already; one on a tag may beat it (a mod first by id).
         */
        static Object tagged(Object holder, Object components) {
            boolean fuels = Sacraments.FUEL.hasGroups();
            boolean composts = Sacraments.COMPOST.hasGroups();
            if (!fuels && !composts) {
                return null;
            }
            Holder.Reference<?> ref = (Holder.Reference<?>) holder;
            if (!ref.key().isFor(Registries.ITEM)) {
                return null;
            }
            Object item = ref.value();
            Integer ticks = fuels ? Sacraments.fuel(item, Sacraments.ITEMS_NOW) : null;
            Float chance = composts ? Sacraments.compost(item, Sacraments.ITEMS_NOW) : null;
            if (ticks == null && chance == null) {
                return null;
            }
            DataComponentMap.Builder b = DataComponentMap.builder().addAll((DataComponentMap) components);
            if (ticks != null) {
                fuel(b, ticks);
            }
            if (chance != null) {
                compost(b, chance);
            }
            return b.build();
        }

        /** Our component for a chance: one object per chance, made once, so reloads add none. */
        private static Compostable marker(float chance) {
            synchronized (CHANCES) {
                for (Map.Entry<Object, Float> e : CHANCES.entrySet()) {
                    if (e.getValue() == chance) {
                        return (Compostable) e.getKey();
                    }
                }
                Compostable c = new Compostable(new ResolvableInt.Constant(1));
                CHANCES.put(c, chance);
                return c;
            }
        }

        private static DataComponentMap.Builder builder(Map<ResourceKey<?>, DataComponentMap.Builder> map, Object item) {
            Optional<ResourceKey<Item>> key = BuiltInRegistries.ITEM.getResourceKey((Item) item);
            DataComponentMap.Builder b = key.isPresent() ? map.get(key.get()) : null;
            if (b == null && UNKNOWN.add(item)) {
                Log.warn("MiracleToolChain: Sacraments: " + item + " isn't a registered item; its fuel or compost is ignored");
            }
            return b;
        }

        /** Our chance, rolled: as vanilla, a layer always goes into an empty composter. */
        static Object roll(Object state, Object level, Object compostable) {
            Float chance;
            synchronized (CHANCES) {
                chance = CHANCES.get(compostable);
            }
            if (chance == null) {
                return null;
            }
            int layer = ((BlockState) state).getValue(ComposterBlock.LEVEL);
            boolean in = layer == 0 || ((LevelAccessor) level).getRandom().nextFloat() < chance;
            return in ? ONE : NONE;
        }

        static Integer odds(Object state, boolean catches) {
            Sacraments.Flame f = Sacraments.flame(((BlockState) state).getBlock());
            return f == null ? null : catches ? f.catches() : f.burns();
        }

        static Object waxed(Object state) {
            BlockState s = (BlockState) state;
            Object to = Sacraments.waxed().get(s.getBlock());
            return to == null ? null : Optional.of(((Block) to).withPropertiesOf(s));
        }

        /** Our transform when this tool, on this block, is one of ours; null lets the game's run. */
        static Object transform(Object self, Object context) {
            if (OURS.get() != null) {
                return null;
            }
            UseOnContext ctx = (UseOnContext) context;
            Registry<BlockTransformer> transformers = ctx.getLevel().registryAccess().lookup(Registries.BLOCK_TRANSFORMER).orElse(null);
            if (transformers == null) {
                return null;
            }
            ResourceKey<BlockTransformer> key = transformers.getResourceKey((BlockTransformer) self).orElse(null);
            if (key == null) {
                return null;
            }
            BlockState state = ctx.getLevel().getBlockState(ctx.getClickedPos());
            Block block = state.getBlock();
            for (Way way : ways(key)) {
                Block to = (Block) lookup(way, block);
                if (to == null) {
                    continue;
                }
                Object made = made(way, (BlockTransformer) self, block, to);
                if (made == null) {
                    continue;
                }
                OURS.set(Boolean.TRUE);
                try {
                    InteractionResult r = ((BlockTransformer) made).transformBlock(ctx);
                    if (r != InteractionResult.PASS) {
                        return r;
                    }
                } finally {
                    OURS.remove();
                }
            }
            BlockTransformer more = more(key, (BlockTransformer) self);
            if (more == null) {
                return null;
            }
            OURS.set(Boolean.TRUE);  // the game's transforms, then the libraries' (as Fabric adds them)
            try {
                return more.transformBlock(ctx);
            } finally {
                OURS.remove();
            }
        }

        /** The libraries' transforms each transformer the game loaded was given then (later words are added as it's used). */
        private static final Map<Object, List<Object>> AT_LOAD = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

        /** A block transformer the game loaded, with the libraries' transforms and passes; null to leave it be. */
        @SuppressWarnings({"unchecked", "rawtypes"})
        static Object loaded(Object ops, Object key, Object resource, Object result) {
            ResourceKey<?> k = (ResourceKey<?>) key;
            if (!k.isFor(Registries.BLOCK_TRANSFORMER)) {
                return null;
            }
            Optional<?> left = ((com.mojang.datafixers.util.Either<?, ?>) result).left();
            if (left.isEmpty() || !(left.get() instanceof BlockTransformer game)) {
                return null;
            }
            String tool = tool((ResourceKey<BlockTransformer>) k);
            List<Object> added = tool == null ? List.of() : extras(tool);
            List<Object> all = new ArrayList<>(game.transforms());
            all.addAll(added);
            Vicar.transformerPasses(k, all, source((net.minecraft.server.packs.resources.Resource) resource),
                    lookup((net.minecraft.resources.RegistryOps<?>) ops));
            if (all.equals(game.transforms())) {
                return null;
            }
            for (Object d : all) {
                if (!isTransform(d)) {
                    throw new IllegalArgumentException("MiracleToolChain: a library put " + d + " among the transforms of "
                            + k.identifier() + ": only the game's block transforms go there");
                }
            }
            BlockTransformer made = new BlockTransformer((List) List.copyOf(all));
            AT_LOAD.put(made, List.copyOf(added));
            return com.mojang.datafixers.util.Either.left(made);
        }

        /** Where a resource came from: the game's built-in packs, a mod's, or a datapack. */
        private static Vicar.Source source(net.minecraft.server.packs.resources.Resource resource) {
            net.minecraft.server.packs.PackLocationInfo at = resource.source().location();
            if (at.source() != net.minecraft.server.packs.repository.PackSource.BUILT_IN) {
                return Vicar.Source.DATA_PACK;
            }
            return Scripture.isMods(at.id()) ? Vicar.Source.MOD : Vicar.Source.GAME;
        }

        /** The registries a loader reads with, as a {@code HolderGetter.Provider}. */
        private static net.minecraft.core.HolderGetter.Provider lookup(net.minecraft.resources.RegistryOps<?> ops) {
            return new net.minecraft.core.HolderGetter.Provider() {
                @Override
                @SuppressWarnings({"unchecked", "rawtypes"})
                public <T> Optional<? extends net.minecraft.core.HolderGetter<T>> lookup(
                        ResourceKey<? extends net.minecraft.core.Registry<? extends T>> registry) {
                    return ops.getter((ResourceKey) registry);
                }
            };
        }

        static boolean isTransform(Object data) {
            return data instanceof BlockTransformer.BlockTransformData;
        }

        /** The tool a transformer is, for the libraries' transforms: axe, hoe or shovel; else null. */
        private static String tool(ResourceKey<BlockTransformer> key) {
            if (key.equals(BlockTransformers.AXE)) {
                return "axe";
            } else if (key.equals(BlockTransformers.HOE)) {
                return "hoe";
            } else if (key.equals(BlockTransformers.SHOVEL)) {
                return "shovel";
            }
            return null;
        }

        /** The last transformer made with the libraries' transforms, per tool: the game's, the version of ours, the result. */
        private record More(Object game, long version, Object made) {  // a class of its own: no game types, for older versions' bake
        }

        private static final Map<String, More> MORE = new java.util.concurrent.ConcurrentHashMap<>();

        /** The game's transformer with the libraries' transforms after its own; null when there are none. */
        private static BlockTransformer more(ResourceKey<BlockTransformer> key, BlockTransformer game) {
            String tool = tool(key);
            if (tool == null) {
                return null;
            }
            long version = extrasVersion;
            More last = MORE.get(tool);
            if (last != null && last.game() == game && last.version() == version) {
                return (BlockTransformer) last.made();
            }
            List<Object> ours = new ArrayList<>(extras(tool));
            List<Object> had = AT_LOAD.get(game);  // what the game's loading took in already
            if (had != null) {
                ours.removeIf(d -> had.stream().anyMatch(h -> h == d));
            }
            if (ours.isEmpty()) {
                return null;
            }
            List<BlockTransformer.BlockTransformData> all = new ArrayList<>(game.transforms());
            ours.forEach(d -> all.add((BlockTransformer.BlockTransformData) d));
            BlockTransformer made = new BlockTransformer(List.copyOf(all));
            MORE.put(tool, new More(game, version, made));
            return made;
        }

        private static Set<Way> ways(ResourceKey<BlockTransformer> key) {
            if (key.equals(BlockTransformers.AXE)) {
                return EnumSet.of(Way.STRIP, Way.SCRAPE, Way.UNWAX);
            } else if (key.equals(BlockTransformers.HOE)) {
                return EnumSet.of(Way.TILL);
            } else if (key.equals(BlockTransformers.SHOVEL)) {
                return EnumSet.of(Way.FLATTEN);
            } else if (key.identifier().getPath().equals("honeycomb")) { // 26.4 on
                return EnumSet.of(Way.WAX);
            }
            return EnumSet.noneOf(Way.class);
        }

        private static Object lookup(Way way, Block block) {
            return switch (way) {
                case STRIP -> Sacraments.stripped(block);
                case TILL -> Sacraments.tilled(block);
                case FLATTEN -> Sacraments.flattened(block);
                case WAX -> Sacraments.waxed().get(block);
                case UNWAX -> Sacraments.unwaxed().get(block);
                case SCRAPE -> Sacraments.WEATHER.isEmpty() ? null : Sacraments.unweathered().get(block);
            };
        }

        /** The block {@code block} ages into (or back from, by {@code table}), ours; null: the game's answer stands. */
        static Object aged(Object block, java.util.function.Supplier<Map<Object, Object>> table) {
            if (!Sacraments.registered || Sacraments.WEATHER.isEmpty()) {
                return null;
            }
            Object ours = table.get().get(block);
            return ours == null ? null : Optional.of(ours);
        }

        /** Where a block's ageing started, going back through ours and the game's; null: the game's answer stands. */
        static Object first(Object block) {
            if (!Sacraments.registered || Sacraments.WEATHER.isEmpty()) {
                return null;
            }
            Block at = (Block) block;
            Set<Block> seen = new java.util.HashSet<>();
            while (seen.add(at)) {  // a loop of words ends where it began
                Optional<Block> back = WeatheringCopper.getPrevious(at);
                if (back.isEmpty()) {
                    break;
                }
                at = back.get();
            }
            return at;
        }

        /**
         * A transformer of one transform: the game's own for this way (the first with the particle
         * it shows), our block in, ours out. Copied component by component, since its parts change
         * between versions (the sound became optional in 26.4).
         */
        private static Object made(Way way, BlockTransformer game, Block from, Block to) {
            BlockTransformer.TransformParticle particle = switch (way) {
                case UNWAX -> BlockTransformer.TransformParticle.WAX_OFF;
                case SCRAPE -> BlockTransformer.TransformParticle.SCRAPE;
                case WAX -> BlockTransformer.TransformParticle.WAX_ON;
                default -> BlockTransformer.TransformParticle.NONE;
            };
            BlockTransformer.BlockTransformData template = null;
            for (BlockTransformer.BlockTransformData d : game.transforms()) {
                if (template == null || d.particle() == particle && template.particle() != particle) {
                    template = d;
                }
            }
            if (template == null) {
                return null;
            }
            boolean airAbove = way == Way.TILL || way == Way.FLATTEN;
            boolean keep = !airAbove;
            BlockStateProvider provider = new Becoming(from, to, keep, airAbove);
            try {
                RecordComponent[] parts = BlockTransformer.BlockTransformData.class.getRecordComponents();
                Object[] values = new Object[parts.length];
                Class<?>[] types = new Class<?>[parts.length];
                for (int i = 0; i < parts.length; i++) {
                    types[i] = parts[i].getType();
                    values[i] = parts[i].getName().equals("blockStateProvider") ? Holder.direct(provider)
                            : parts[i].getAccessor().invoke(template);
                }
                Constructor<BlockTransformer.BlockTransformData> c = BlockTransformer.BlockTransformData.class.getDeclaredConstructor(types);
                return new BlockTransformer(List.of(c.newInstance(values)));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("MiracleToolChain: Sacraments can't copy the game's block transform", e);
            }
        }
    }

    /** One block into another, where it still stands; never written anywhere, so it has no codec of its own. */
    private record Becoming(Block from, Block to, boolean keep, boolean airAbove) implements BlockStateProvider {

        @Override
        public BlockState getState(LevelAccessor level, RandomSource random, BlockPos pos) {
            BlockState here = level.getBlockState(pos);
            if (here.getBlock() != from || airAbove && !level.getBlockState(pos.above()).isAir()) {
                return null;
            }
            return keep ? to.withPropertiesOf(here) : to.defaultBlockState();
        }

        @Override
        public BlockState getOptionalState(LevelAccessor level, RandomSource random, BlockPos pos) {
            return getState(level, random, pos);
        }

        @Override
        public com.mojang.serialization.MapCodec<? extends BlockStateProvider> codec() {
            throw new UnsupportedOperationException("MiracleToolChain: a Sacraments transform lives for one use and is never written");
        }
    }
}
