package net.fabricmc.fabric.api.loot.v3;

import io.github.hronosin.miracle.embroidery.Sachets;
import net.minecraft.core.Holder;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

/**
 * Miracle Embroidery's stand-in for Fabric API's: what a loot table's builder takes besides the
 * game's own methods, built pools and functions. The game's {@code LootTable.Builder} implements it
 * when a mod names it or calls one of its methods.
 */
public interface FabricLootTableBuilder {

    /** Adds a built pool. */
    default LootTable.Builder pool(LootPool pool) {
        LootTable.Builder self = (LootTable.Builder) this;
        Sachets.pools(self).add(pool);
        return self;
    }

    /** Adds a built function. */
    default LootTable.Builder apply(LootItemFunction function) {
        return ((LootTable.Builder) this).apply(Holder.direct(function));
    }

    /** Adds built pools. */
    default LootTable.Builder pools(Collection<? extends LootPool> pools) {
        LootTable.Builder self = (LootTable.Builder) this;
        Sachets.pools(self).addAll(pools);
        return self;
    }

    /** Adds built functions. */
    default LootTable.Builder apply(Collection<? extends LootItemFunction> functions) {
        LootTable.Builder self = (LootTable.Builder) this;
        functions.forEach(f -> self.apply(Holder.direct(f)));
        return self;
    }

    /** Changes each pool added so far, as a builder. */
    default LootTable.Builder modifyPools(Consumer<? super LootPool.Builder> modifier) {
        LootTable.Builder self = (LootTable.Builder) this;
        List<LootPool> pools = new ArrayList<>(Sachets.pools(self).build());
        for (var it = pools.listIterator(); it.hasNext(); ) {
            LootPool.Builder b = FabricLootPoolBuilder.copyOf(it.next());
            modifier.accept(b);
            it.set(b.build());
        }
        Sachets.repool(self, pools);
        return self;
    }

    /** A builder with what the table has: its parameter set, pools, functions and random sequence. */
    static LootTable.Builder copyOf(LootTable table) {
        LootTable.Builder builder = LootTable.lootTable();
        builder.setParamSet(table.getParamSet());
        Sachets.pools(builder).addAll(Sachets.pools(table));
        Sachets.modifier(table).ifPresent(builder::apply);
        Sachets.randomSequence(table).ifPresent(builder::setRandomSequence);
        return builder;
    }
}
