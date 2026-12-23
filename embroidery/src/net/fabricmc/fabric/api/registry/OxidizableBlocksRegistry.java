package net.fabricmc.fabric.api.registry;

import io.github.hronosin.miracle.embroidery.Sampler;
import net.minecraft.world.level.block.Block;

import java.util.Objects;

/**
 * Miracle Embroidery's stand-in for Fabric API's, its waxing half: a honeycomb waxes a block and
 * an axe scrapes the wax off, through MiracleToolChain's {@code Sacraments}. Weathering
 * ({@code registerNextStage}, {@code registerWeatheringCopperBlocks}) isn't here yet; OPWGB says so.
 */
public final class OxidizableBlocksRegistry {

    private OxidizableBlocksRegistry() {
    }

    /** A honeycomb makes {@code unwaxed} into {@code waxed}, keeping its properties, and an axe makes it back. */
    public static void registerWaxable(Block unwaxed, Block waxed) {
        Objects.requireNonNull(unwaxed, "Unwaxed block cannot be null!");
        Objects.requireNonNull(waxed, "Waxed block cannot be null!");
        Sampler.vicar("OxidizableBlocksRegistry.registerWaxable").wax(unwaxed, waxed);
    }
}
