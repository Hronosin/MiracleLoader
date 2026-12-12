package com.example.hallelujah;

import io.github.hronosin.miracle.toolchain.Sanctuary;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * The mod's things, made here rather than in {@link Hallelujah}: Java checks a class's code when it
 * loads it, and a {@code new Sanctuary(...)} returned as a {@code Block} there would have it load
 * the game's {@code Block} (an item, {@code Item}) right away, before RGCT and the mods that patch
 * those classes are ready. Here, they load when the things are made.
 */
final class Made {

    private Made() {
    }

    static Block sanctuary(BlockBehaviour.Properties p, float strength) {
        return new Sanctuary(p.strength(strength));
    }

    static Item holyWater(Item.Properties p) {
        return new HolyWaterItem(p.stacksTo(16));
    }
}
