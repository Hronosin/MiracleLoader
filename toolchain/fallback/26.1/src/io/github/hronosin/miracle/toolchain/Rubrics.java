package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.rgct.Here;
import io.github.hronosin.miracle.rgct.Rgct;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.WeatheringCopper;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.SequencedSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The {@link Sacraments} at work before 26.3 (this file is the same for 1.21.11, 26.1 and 26.2 but
 * for the name of the method that applies the server's tags):
 * the game keeps them in tables there. Fuel is asked of {@code FuelValues}, so its answers get
 * ours; the composter's chances are a map ours join once every item is registered; fire's odds as
 * from 26.3; tools read their tables in one place each, and what they read there gets ours.
 * Touches no game class itself: it's loaded at startup.
 */
final class Rubrics {

    private Rubrics() {
    }

    static void install(Rgct rgct, Set<Sacrament> wanted) {
        if (wanted.contains(Sacrament.FUEL)) {
            rgct.target("net.minecraft.world.level.block.entity.FuelValues")
                    .method("isFuel", "(Lnet/minecraft/world/item/ItemStack;)Z")
                    .interceptReturn(ctx -> {
                        Integer ticks = Hands.fuel(ctx.arg(0));
                        if (ticks != null) {
                            ctx.setReturnValue(ticks > 0);
                        }
                    });
            rgct.target("net.minecraft.world.level.block.entity.FuelValues")
                    .method("burnDuration", "(Lnet/minecraft/world/item/ItemStack;)I")
                    .interceptReturn(ctx -> {
                        Integer ticks = Hands.fuel(ctx.arg(0));
                        if (ticks != null) {
                            ctx.setReturnValue(ticks);
                        }
                    });
            rgct.target("net.minecraft.world.level.block.entity.FuelValues")
                    .method("fuelItems", "()Ljava/util/SequencedSet;")
                    .interceptReturn(ctx -> ctx.setReturnValue(Hands.fuelItems(ctx.returnValue())));
        }
        if (wanted.contains(Sacrament.COMPOST)) {
            rgct.target("net.minecraft.core.registries.BuiltInRegistries")
                    .method("freeze", "()V")
                    .atReturn(self -> Hands.compost(true));
            rgct.target("net.minecraft.world.level.block.ComposterBlock")
                    .method("bootStrap", "()V")
                    .atReturn(self -> Hands.compost(false));
            // a word on a tag reaches the table once the server's tags are applied, and again on /reload
            rgct.target("net.minecraft.server.ReloadableServerResources")
                    .method("updateComponentsAndStaticRegistryTags", "()V")
                    .atReturn(self -> Hands.compost(false));
        }
        if (wanted.contains(Sacrament.FIRE)) {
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
        if (wanted.contains(Sacrament.WEATHER)) {
            weather(rgct);
        }
        if (wanted.contains(Sacrament.TOOLS)) {
            rgct.target("net.minecraft.world.item.AxeItem")
                    .method("getStripped", "(Lnet/minecraft/world/level/block/state/BlockState;)Ljava/util/Optional;")
                    .interceptReturn(ctx -> {
                        Object r = Hands.stripped(ctx.arg(0));
                        if (r != null) {
                            ctx.setReturnValue(r);
                        }
                    });
            rgct.target("net.minecraft.world.item.AxeItem")
                    .method("evaluateNewBlockState")
                    .modifyResult(Rgct.call("com.google.common.collect.BiMap", "get", "(Ljava/lang/Object;)Ljava/lang/Object;"),
                            (Object was, Here here) -> Hands.unwaxed(was, here.arg(3)));
            rgct.target("net.minecraft.world.item.HoeItem")
                    .method("useOn", "(Lnet/minecraft/world/item/context/UseOnContext;)Lnet/minecraft/world/InteractionResult;")
                    .modifyResult(Rgct.call("java.util.Map", "get", "(Ljava/lang/Object;)Ljava/lang/Object;"),
                            (Object was, Here here) -> Hands.tilled(was, here.arg(0)));
            rgct.target("net.minecraft.world.item.ShovelItem")
                    .method("useOn", "(Lnet/minecraft/world/item/context/UseOnContext;)Lnet/minecraft/world/InteractionResult;")
                    .modifyResult(Rgct.call("java.util.Map", "get", "(Ljava/lang/Object;)Ljava/lang/Object;"),
                            (Object was, Here here) -> Hands.flattened(was, here.arg(0)));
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

    /**
     * Weathering, as from 26.3: what a block ages into and back from (an axe scrapes by it here),
     * and where it started (lightning's question), ours once every block is registered.
     */
    static void weather(Rgct rgct) {
        rgct.target("net.minecraft.world.level.block.WeatheringCopper")
                .method("getNext", "(Lnet/minecraft/world/level/block/Block;)Ljava/util/Optional;")
                .interceptReturn(ctx -> {
                    Object r = Hands.aged(ctx.arg(0), true);
                    if (r != null) {
                        ctx.setReturnValue(r);
                    }
                });
        rgct.target("net.minecraft.world.level.block.WeatheringCopper")
                .method("getPrevious", "(Lnet/minecraft/world/level/block/Block;)Ljava/util/Optional;")
                .interceptReturn(ctx -> {
                    Object r = Hands.aged(ctx.arg(0), false);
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
        Creation.afterFreeze(rgct, Sacraments::registered);
    }

    /** Block transformers came in 26.3: before, there's nothing to add a transform to. */
    static void extra(String mod, String tool, Object data) {
        throw new UnsupportedOperationException("Vicar.transform: the game's block transformers came in 26.3");
    }

    private static final class Hands {

        private static boolean frozen;

        private Hands() {
        }

        static Integer fuel(Object stack) {
            return Sacraments.fuel(((ItemStack) stack).getItem(), Sacraments.ITEMS_NOW);
        }

        @SuppressWarnings("unchecked")
        static Object fuelItems(Object vanilla) {
            SequencedSet<Item> all = new LinkedHashSet<>((SequencedSet<Item>) vanilla);
            Sacraments.eachFuel(BuiltInRegistries.ITEM, Sacraments.ITEMS_NOW, (item, ticks) -> {
                if (ticks > 0) {
                    all.add((Item) item);
                } else {
                    all.remove(item);
                }
            });
            return all;
        }

        /** Into the composter's table: once every item is registered, and again if vanilla fills it later. */
        static synchronized void compost(boolean freezing) {
            if (freezing) {
                frozen = true;
            }
            if (!frozen || Sacraments.COMPOST.isEmpty()) {
                return;
            }
            // what we changed before goes back as it was: an item may have left a tag
            BEFORE.forEach((item, was) -> {
                if (was == null) {
                    ComposterBlock.COMPOSTABLES.removeFloat(item);
                } else {
                    ComposterBlock.COMPOSTABLES.put((Item) item, (float) was);
                }
            });
            BEFORE.clear();
            Sacraments.eachCompost(BuiltInRegistries.ITEM, Sacraments.ITEMS_NOW, (item, chance) -> {
                BEFORE.put(item, ComposterBlock.COMPOSTABLES.containsKey(item) ? ComposterBlock.COMPOSTABLES.getFloat(item) : null);
                if (chance > 0) {
                    ComposterBlock.COMPOSTABLES.put((Item) item, (float) chance);
                } else {
                    ComposterBlock.COMPOSTABLES.removeFloat(item);
                }
            });
        }

        /** The table's values before ours, for each item we changed: null, it had none. */
        private static final Map<Object, Float> BEFORE = new HashMap<>();

        static Integer odds(Object state, boolean catches) {
            Sacraments.Flame f = Sacraments.flame(((BlockState) state).getBlock());
            return f == null ? null : catches ? f.catches() : f.burns();
        }

        static Object stripped(Object state) {
            BlockState s = (BlockState) state;
            Object to = Sacraments.stripped(s.getBlock());
            return to == null ? null : Optional.of(((Block) to).withPropertiesOf(s));
        }

        static Object waxed(Object state) {
            BlockState s = (BlockState) state;
            Object to = Sacraments.waxed().get(s.getBlock());
            return to == null ? null : Optional.of(((Block) to).withPropertiesOf(s));
        }

        /** The wax-off table's answer (a block), ours for our waxed blocks. */
        static Object unwaxed(Object was, Object state) {
            Object ours = Sacraments.unwaxed().get(((BlockState) state).getBlock());
            return ours != null ? ours : was;
        }

        /** What a block ages into ({@code forth}) or back from, ours; null: the game's answer stands. */
        static Object aged(Object block, boolean forth) {
            if (!Sacraments.registered || Sacraments.WEATHER.isEmpty()) {
                return null;
            }
            Object ours = (forth ? Sacraments.weathered() : Sacraments.unweathered()).get(block);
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

        /** The hoe's table's answer: a test and an action, ours as vanilla's farmland's. */
        static Object tilled(Object was, Object context) {
            Object to = Sacraments.tilled(clicked(context));
            if (to == null) {
                return was;
            }
            Predicate<UseOnContext> airAbove = HoeItem::onlyIfAirAbove;
            return Pair.of(airAbove, HoeItem.changeIntoState(((Block) to).defaultBlockState()));
        }

        /** The shovel's table's answer: a state (the shovel itself wants air above). */
        static Object flattened(Object was, Object context) {
            Object to = Sacraments.flattened(clicked(context));
            return to == null ? was : ((Block) to).defaultBlockState();
        }

        private static Block clicked(Object context) {
            UseOnContext ctx = (UseOnContext) context;
            return ctx.getLevel().getBlockState(ctx.getClickedPos()).getBlock();
        }
    }
}
