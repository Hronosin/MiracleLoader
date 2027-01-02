package net.fabricmc.fabric.api.loot.v3;

import io.github.hronosin.miracle.embroidery.Sachets;
import net.minecraft.core.Holder;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.Collection;

/**
 * Miracle Embroidery's stand-in for Fabric API's: what a loot pool's builder takes besides the
 * game's own methods, built entries, conditions and functions. The game's {@code LootPool.Builder}
 * implements it when a mod names it or calls one of its methods.
 */
public interface FabricLootPoolBuilder {

    /** Adds a built entry. */
    default LootPool.Builder add(LootPoolEntryContainer entry) {
        LootPool.Builder self = (LootPool.Builder) this;
        Sachets.entries(self).add(entry);
        return self;
    }

    /** Adds built entries. */
    default LootPool.Builder add(Collection<? extends LootPoolEntryContainer> entries) {
        LootPool.Builder self = (LootPool.Builder) this;
        Sachets.entries(self).addAll(entries);
        return self;
    }

    /** Adds a built condition. */
    default LootPool.Builder when(LootItemCondition condition) {
        return ((LootPool.Builder) this).when(Holder.direct(condition));
    }

    /** Adds built conditions. */
    default LootPool.Builder when(Collection<? extends LootItemCondition> conditions) {
        LootPool.Builder self = (LootPool.Builder) this;
        conditions.forEach(c -> self.when(Holder.direct(c)));
        return self;
    }

    /** Adds a built function. */
    default LootPool.Builder apply(LootItemFunction function) {
        return ((LootPool.Builder) this).apply(Holder.direct(function));
    }

    /** Adds built functions. */
    default LootPool.Builder apply(Collection<? extends LootItemFunction> functions) {
        LootPool.Builder self = (LootPool.Builder) this;
        functions.forEach(f -> self.apply(Holder.direct(f)));
        return self;
    }

    /** A builder with what the pool has: its rolls, bonus rolls, entries, condition and function. */
    static LootPool.Builder copyOf(LootPool pool) {
        LootPool.Builder builder = LootPool.lootPool();
        builder.setRolls(Sachets.rolls(pool));
        builder.setBonusRolls(Sachets.bonusRolls(pool));
        Sachets.entries(builder).addAll(Sachets.entries(pool));
        Sachets.condition(pool).ifPresent(builder::when);
        Sachets.modifier(pool).ifPresent(builder::apply);
        return builder;
    }
}
