package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.toolchain.Vicar;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Fabric API's content registries, sewn onto MiracleToolChain's Sacraments: an embroidery sampler,
 * every stitch signed. Each word is written through a {@link Vicar} in the name of the mod that
 * called, found on the stack, so Fabric mods merge with each other and with Miracle mods by id, as
 * the Sacraments merge everyone. Game classes are touched only when a mod calls.
 */
public final class Sampler {

    private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private static final String EMBROIDERY = "miracle-embroidery";
    private static final Kindling FIRE = new Kindling();

    private Sampler() {
    }

    // --- Fabric's own transforms (BlockTransformerHelper's predicates, providers, transformers) --

    /** One transform more for {@code tool}, in the calling mod's name. */
    public static void transform(String what, String tool, Object data) {
        vicar(what).transform(tool, data);
    }

    /** As Fabric's stripping: {@code provider}'s block where {@code predicate} holds, the shared properties copied, the axe's sound. */
    public static net.minecraft.core.component.BlockTransformer.BlockTransformData stripping(
            String what, net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate predicate,
            net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider provider) {
        Objects.requireNonNull(predicate, what + "(null, ...)");
        Objects.requireNonNull(provider, what + "(..., null)");
        var rule = net.minecraft.world.level.levelgen.feature.stateproviders.RuleBasedStateProvider.builder()
                .ifTrueThenProvide(predicate, new net.minecraft.world.level.levelgen.feature.stateproviders.CopyPropertiesProvider(
                        net.minecraft.core.Holder.direct(provider)))
                .build();
        return net.minecraft.core.component.BlockTransformer.BlockTransformData.builder(rule).sound(sound("item.axe.strip")).build();
    }

    /** As Fabric's tilling: with air above, not from below, the hoe's sound. */
    public static net.minecraft.core.component.BlockTransformer.BlockTransformData tilling(
            String what, net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate predicate,
            net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider provider) {
        return aboveAir(what, predicate, provider, "item.hoe.till");
    }

    /** As Fabric's flattening: with air above, not from below, the shovel's sound. */
    public static net.minecraft.core.component.BlockTransformer.BlockTransformData flattening(
            String what, net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate predicate,
            net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider provider) {
        return aboveAir(what, predicate, provider, "item.shovel.flatten");
    }

    private static net.minecraft.core.component.BlockTransformer.BlockTransformData aboveAir(
            String what, net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate predicate,
            net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider provider, String sound) {
        Objects.requireNonNull(predicate, what + "(null, ...)");
        Objects.requireNonNull(provider, what + "(..., null)");
        var rule = net.minecraft.world.level.levelgen.feature.stateproviders.RuleBasedStateProvider.builder()
                .ifTrueThenProvide(net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.allOf(predicate,
                        net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.matchesTag(
                                net.minecraft.core.Direction.UP, net.minecraft.tags.BlockTags.AIR)), provider)
                .build();
        return net.minecraft.core.component.BlockTransformer.BlockTransformData.builder(rule).sound(sound(sound))
                .disallowedFaces(java.util.List.of(net.minecraft.core.Direction.DOWN)).build();
    }

    /** A sound of the game's, by id: its fields' types changed in 26.4, its ids didn't. */
    private static net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound(String id) {
        return net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.get(net.minecraft.resources.Identifier.withDefaultNamespace(id))
                .orElseThrow(() -> new IllegalStateException("Miracle Embroidery: the game has no sound " + id));
    }

    public static Block block(String what, Block block) {
        return check(what, block);
    }

    public static Block[] blocks(String what, Block[] blocks) {
        return check(what, blocks);
    }

    public static TagKey<Block> tag(String what, TagKey<Block> tag) {
        return Objects.requireNonNull(tag, what + "(null, ...)");
    }

    public static net.minecraft.world.level.block.state.BlockState state(String what, net.minecraft.world.level.block.state.BlockState state) {
        return Objects.requireNonNull(state, what + "(..., null)");
    }

    /** The {@link Vicar} for the mod whose code called {@code what}: the first frame not Embroidery's. */
    public static Vicar vicar(String what) {
        Class<?> caller = WALKER.walk(frames -> frames
                .map(StackWalker.StackFrame::getDeclaringClass)
                .filter(c -> !ours(c))
                .findFirst()
                .orElse(null));
        Optional<Mods.Mod> mod = caller == null ? Optional.empty() : Mods.owner(caller);
        if (mod.isEmpty()) {
            throw new IllegalStateException(what + " was called by " + (caller == null ? "nobody" : caller.getName())
                    + ", which isn't in any mod's jar: Miracle Embroidery writes every word in a mod's name");
        }
        return Vicar.of(mod.get().id());
    }

    private static boolean ours(Class<?> c) {
        return Mods.owner(c).map(m -> m.id().equals(EMBROIDERY)).orElse(false);
    }

    // --- FlammableBlockRegistry ----------------------------------------------------------------------

    public static FlammableBlockRegistry flammable() {
        return FIRE;
    }

    public static FlammableBlockRegistry flammable(Block fireBlock) {
        if (!(fireBlock instanceof FireBlock)) {
            throw new IllegalArgumentException("FlammableBlockRegistry.getInstance(" + fireBlock + "): not a fire block");
        }
        return FIRE;
    }

    /** One book for every fire: what stands is the Sacraments', and the game's where no mod spoke. */
    private static final class Kindling implements FlammableBlockRegistry {

        @Override
        public Entry get(Block block) {
            Objects.requireNonNull(block, "FlammableBlockRegistry.get(null)");
            int[] odds = Vicar.flammability(block);
            return odds != null ? new Entry(odds[0], odds[1]) : vanilla(block);
        }

        @Override
        public void add(Block block, Entry entry) {
            Objects.requireNonNull(block, "FlammableBlockRegistry.add(null, ...)");
            Objects.requireNonNull(entry, "FlammableBlockRegistry.add(" + block + ", null)");
            vicar("FlammableBlockRegistry.add").flammable(block, entry.getIgniteOdds(), entry.getBurnOdds());
        }

        @Override
        public void remove(Block block) {
            Objects.requireNonNull(block, "FlammableBlockRegistry.remove(null)");
            vicar("FlammableBlockRegistry.remove").flammable(block, 0, 0);
        }

        @Override
        public void clear(Block block) {
            Objects.requireNonNull(block, "FlammableBlockRegistry.clear(null)");
            vicar("FlammableBlockRegistry.clear").forgetFlammable(block);
        }

        @Override
        public void add(TagKey<Block> tag, Entry entry) {
            Objects.requireNonNull(tag, "FlammableBlockRegistry.add(null, ...)");
            Objects.requireNonNull(entry, "FlammableBlockRegistry.add(" + tag + ", null)");
            vicar("FlammableBlockRegistry.add").flammable(tag, entry.getIgniteOdds(), entry.getBurnOdds());
        }

        @Override
        public void remove(TagKey<Block> tag) {
            Objects.requireNonNull(tag, "FlammableBlockRegistry.remove(null)");
            vicar("FlammableBlockRegistry.remove").flammable(tag, 0, 0);
        }

        @Override
        public void clear(TagKey<Block> tag) {
            Objects.requireNonNull(tag, "FlammableBlockRegistry.clear(null)");
            vicar("FlammableBlockRegistry.clear").forgetFlammable(tag);
        }
    }

    private static volatile Field[] odds;

    /** The game's own odds for {@code block}, from the fire's tables (as Fabric reads them). */
    @SuppressWarnings("unchecked")
    private static FlammableBlockRegistry.Entry vanilla(Block block) {
        try {
            Field[] f = odds;
            if (f == null) {
                f = new Field[]{FireBlock.class.getDeclaredField("igniteOdds"), FireBlock.class.getDeclaredField("burnOdds")};
                f[0].setAccessible(true);
                f[1].setAccessible(true);
                odds = f;
            }
            Object fire = Blocks.FIRE;
            int ignite = ((it.unimi.dsi.fastutil.objects.Object2IntMap<Block>) f[0].get(fire)).getInt(block);
            int burn = ((it.unimi.dsi.fastutil.objects.Object2IntMap<Block>) f[1].get(fire)).getInt(block);
            return new FlammableBlockRegistry.Entry(ignite, burn);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Embroidery: can't read the fire's odds", e);
        }
    }

    // --- BlockTransformerHelper -------------------------------------------------------------------

    public static void strip(String what, Block from, Block to) {
        check(what, from);
        check(what, to);
        vicar(what).strip(from, to);
    }

    public static void strip(String what, TagKey<Block> from, Block to) {
        Objects.requireNonNull(from, what + "(null, ...)");
        check(what, to);
        vicar(what).strip(from, to);
    }

    public static void strip(String what, Block[] from, Block to) {
        check(what, from);
        check(what, to);
        Vicar v = vicar(what);
        for (Block b : from) {
            v.strip(b, to);
        }
    }

    public static void till(String what, Block from, Block to) {
        check(what, from);
        check(what, to);
        vicar(what).till(from, to);
    }

    public static void till(String what, TagKey<Block> from, Block to) {
        Objects.requireNonNull(from, what + "(null, ...)");
        check(what, to);
        vicar(what).till(from, to);
    }

    public static void till(String what, Block[] from, Block to) {
        check(what, from);
        check(what, to);
        Vicar v = vicar(what);
        for (Block b : from) {
            v.till(b, to);
        }
    }

    public static void flatten(String what, Block from, Block to) {
        check(what, from);
        check(what, to);
        vicar(what).flatten(from, to);
    }

    public static void flatten(String what, TagKey<Block> from, Block to) {
        Objects.requireNonNull(from, what + "(null, ...)");
        check(what, to);
        vicar(what).flatten(from, to);
    }

    public static void flatten(String what, Block[] from, Block to) {
        check(what, from);
        check(what, to);
        Vicar v = vicar(what);
        for (Block b : from) {
            v.flatten(b, to);
        }
    }

    /** {@code state}'s block, when {@code state} is its default; refused, saying why, when it isn't. */
    public static Block byDefault(String what, BlockState state) {
        Objects.requireNonNull(state, what + "(..., null)");
        Block block = state.getBlock();
        if (state != block.defaultBlockState()) {
            throw new IllegalArgumentException(what + "(..., " + state + "): Miracle Embroidery makes a block's default"
                    + " state, and this isn't " + block + "'s. Name the block, or its default state");
        }
        return block;
    }

    private static Block check(String what, Block b) {
        return Objects.requireNonNull(b, what + ": a null block");
    }

    private static Block[] check(String what, Block[] blocks) {
        Objects.requireNonNull(blocks, what + "(null, ...)");
        if (blocks.length == 0) {
            throw new IllegalArgumentException(what + ": no blocks");
        }
        for (Block b : blocks) {
            check(what, b);
        }
        return blocks;
    }

    // --- BlockTransformerEvents --------------------------------------------------------------------

    /** A block transformer as the game loads it: the Fabric mods change its transforms (Vicar.transformers' pass). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void transformers(Object key, java.util.List<Object> transforms, Vicar.Source source, Object lookup) {
        net.fabricmc.fabric.api.item.v1.BlockTransformerEvents.MODIFY.invoker().modify(
                (net.minecraft.resources.ResourceKey<net.minecraft.core.component.BlockTransformer>) key, (java.util.List) transforms,
                fabric(source), (net.minecraft.core.HolderGetter.Provider) lookup);
    }

    /** Fabric's name for where a transformer came from. */
    static net.fabricmc.fabric.api.item.v1.ResourceSource fabric(Vicar.Source source) {
        return switch (source) {
            case GAME -> net.fabricmc.fabric.api.item.v1.ResourceSource.VANILLA;
            case MOD -> net.fabricmc.fabric.api.item.v1.ResourceSource.MOD;
            case DATA_PACK -> net.fabricmc.fabric.api.item.v1.ResourceSource.DATA_PACK;
        };
    }

    // --- DefaultItemComponentEvents ---------------------------------------------------------------

    /** The game's items' default components, as built: the Fabric mods change them (Vicar.components' pass). */
    @SuppressWarnings("unchecked")
    static void components(Object built, Object registries) {
        components(built, registries, DefaultItemComponentEvents.MODIFY.invoker());
    }

    /** {@link #components(Object, Object)}, asking {@code mods}. */
    @SuppressWarnings("unchecked")
    static void components(Object built, Object registries, DefaultItemComponentEvents.ModifyCallback mods) {
        Map<ResourceKey<?>, DataComponentMap.Builder> map = (Map<ResourceKey<?>, DataComponentMap.Builder>) built;
        HolderLookup.Provider provider = (HolderLookup.Provider) registries;
        mods.modify((Predicate<Item> which, DefaultItemComponentEvents.ModifyConsumer how) -> {
            Objects.requireNonNull(which, "ModifyContext.modify(null, ...)");
            Objects.requireNonNull(how, "ModifyContext.modify(..., null)");
            for (Item item : BuiltInRegistries.ITEM) {
                DataComponentMap.Builder b = BuiltInRegistries.ITEM.getResourceKey(item).map(map::get).orElse(null);
                if (b != null && which.test(item)) {
                    how.modify(b, provider, item);
                }
            }
        });
    }
}
