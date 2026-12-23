package net.fabricmc.fabric.api.registry;

import io.github.hronosin.miracle.embroidery.Sampler;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.WeatheringCopperCollection;

import java.util.Objects;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a honeycomb waxes a block and an axe scrapes the
 * wax off; a block of copper's kind ages into its next stage and an axe scrapes the age off;
 * through MiracleToolChain's {@code Sacraments} ({@code wax}, {@code weather}).
 */
public final class OxidizableBlocksRegistry {

    private OxidizableBlocksRegistry() {
    }

    /**
     * {@code less} ages into {@code more} as copper does (it must be of copper's kind, the game's
     * {@code WeatheringCopper}, to age at all), and an axe scrapes {@code more} back into {@code less}.
     */
    public static void registerNextStage(Block less, Block more) {
        Objects.requireNonNull(less, "Oxidizable block cannot be null!");
        Objects.requireNonNull(more, "Oxidizable block cannot be null!");
        Sampler.vicar("OxidizableBlocksRegistry.registerNextStage").weather(less, more);
    }

    /** A honeycomb makes {@code unwaxed} into {@code waxed}, keeping its properties, and an axe makes it back. */
    public static void registerWaxable(Block unwaxed, Block waxed) {
        Objects.requireNonNull(unwaxed, "Unwaxed block cannot be null!");
        Objects.requireNonNull(waxed, "Waxed block cannot be null!");
        Sampler.vicar("OxidizableBlocksRegistry.registerWaxable").wax(unwaxed, waxed);
    }

    /** A family of copper's kind: each stage ages into the next, and each unwaxed block waxes into its waxed one. */
    public static void registerWeatheringCopperBlocks(WeatheringCopperCollection<Block> copperBlocks) {
        Objects.requireNonNull(copperBlocks, "copperBlocks cannot be null!");
        // the mod is the caller here: the family calls back from the game's own code
        var vicar = Sampler.vicar("OxidizableBlocksRegistry.registerWeatheringCopperBlocks");
        copperBlocks.weathering().progressMapping(vicar::weather);
        copperBlocks.zipUnwaxedWaxed(vicar::wax);
    }
}
