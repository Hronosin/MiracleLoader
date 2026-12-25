package net.fabricmc.fabric.api.transfer.v1.fluid;

import io.github.hronosin.miracle.embroidery.bobbin.Bobbin;
import io.github.hronosin.miracle.embroidery.bobbin.Cauldrons;
import net.fabricmc.fabric.api.lookup.v1.custom.ApiProviderMap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

import java.util.Collection;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a cauldron block and the fluid it holds, how
 * much a level of it is, and how many levels it has. Each block, and each fluid, registered once;
 * a registered cauldron answers {@link FluidStorage#SIDED} with its contents.
 */
public final class CauldronFluidContent {

    private static final ApiProviderMap<Block, CauldronFluidContent> BLOCK_TO_CAULDRON = ApiProviderMap.create();
    private static final ApiProviderMap<Fluid, CauldronFluidContent> FLUID_TO_CAULDRON = ApiProviderMap.create();

    public final Block block;
    public final Fluid fluid;
    public final long amountPerLevel;
    public final int maxLevel;
    public final IntegerProperty levelProperty;

    static {
        Bobbin.wind();
    }

    private CauldronFluidContent(Block block, Fluid fluid, long amountPerLevel, int maxLevel, IntegerProperty levelProperty) {
        this.block = block;
        this.fluid = fluid;
        this.amountPerLevel = amountPerLevel;
        this.maxLevel = maxLevel;
        this.levelProperty = levelProperty;
    }

    public static CauldronFluidContent getForBlock(Block block) {
        return BLOCK_TO_CAULDRON.get(block);
    }

    public static CauldronFluidContent getForFluid(Fluid fluid) {
        return FLUID_TO_CAULDRON.get(fluid);
    }

    /**
     * Registers a cauldron: the block's registration if it has one; refused if the fluid has
     * another block. Without a level property the cauldron has one level, else 1 to its highest.
     */
    public static synchronized CauldronFluidContent registerCauldron(Block block, Fluid fluid, long amountPerLevel, IntegerProperty levelProperty) {
        CauldronFluidContent existing = BLOCK_TO_CAULDRON.get(block);
        if (existing != null) {
            return existing;
        }
        if (FLUID_TO_CAULDRON.get(fluid) != null) {
            throw new IllegalArgumentException("Fluid already has a mapping for a different block.");
        }
        CauldronFluidContent content;
        if (levelProperty == null) {
            content = new CauldronFluidContent(block, fluid, amountPerLevel, 1, null);
        } else {
            Collection<Integer> levels = levelProperty.getPossibleValues();
            if (levels.isEmpty()) {
                throw new RuntimeException("Cauldron should have at least one possible level.");
            }
            int min = Integer.MAX_VALUE;
            int max = 0;
            for (int level : levels) {
                min = Math.min(min, level);
                max = Math.max(max, level);
            }
            if (min != 1 || max < 1) {
                throw new IllegalStateException("Minimum level should be 1, and maximum level should be >= 1.");
            }
            content = new CauldronFluidContent(block, fluid, amountPerLevel, max, levelProperty);
        }
        BLOCK_TO_CAULDRON.putIfAbsent(block, content);
        FLUID_TO_CAULDRON.putIfAbsent(fluid, content);
        FluidStorage.SIDED.registerForBlocks((level, pos, state, blockEntity, context) -> Cauldrons.get(level, pos), block);
        return content;
    }

    /** The level of a state of this cauldron's block: 0 for the empty cauldron, 1 if it has no levels. */
    public int currentLevel(BlockState state) {
        if (fluid == Fluids.EMPTY) {
            return 0;
        }
        if (levelProperty == null) {
            return 1;
        }
        return state.getValue(levelProperty);
    }
}
