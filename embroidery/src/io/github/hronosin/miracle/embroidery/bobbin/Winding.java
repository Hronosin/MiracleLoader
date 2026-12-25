package io.github.hronosin.miracle.embroidery.bobbin;

import net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes;
import net.fabricmc.fabric.api.transfer.v1.fluid.base.EmptyItemFluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.CombinedSlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SidedStorageBlockEntity;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.WorldlyContainerHolder;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.material.Fluids;

import java.lang.reflect.Field;
import java.util.List;

/** What Fabric API's transfer module registers at its start, in its order. */
final class Winding {

    private Winding() {
    }

    static void wind() {
        CauldronFluidContent.registerCauldron(Blocks.CAULDRON, Fluids.EMPTY, FluidConstants.BUCKET, null);
        CauldronFluidContent.registerCauldron(Blocks.WATER_CAULDRON, Fluids.WATER, FluidConstants.BOTTLE, LayeredCauldronBlock.LEVEL);
        CauldronFluidContent.registerCauldron(Blocks.LAVA_CAULDRON, Fluids.LAVA, FluidConstants.BUCKET, null);

        FluidStorage.SIDED.registerFallback((level, pos, state, be, side) -> be instanceof SidedStorageBlockEntity s ? s.getFluidStorage(side) : null);
        FluidStorage.ITEM.registerFallback((stack, context) -> FluidStorage.GENERAL_COMBINED_PROVIDER.invoker().find(context));
        FluidStorage.combinedItemApiProvider(Items.BUCKET).register(Vessels.EmptyBucket::new);
        FluidStorage.GENERAL_COMBINED_PROVIDER.register(Vessels::fullBucket);
        FluidStorage.combinedItemApiProvider(Items.GLASS_BOTTLE).register(context ->
                new EmptyItemFluidStorage(context, Vessels::waterBottle, Fluids.WATER, FluidConstants.BOTTLE));
        FluidStorage.combinedItemApiProvider(Items.POTION).register(Vessels.WaterPotion::find);
        FluidVariantAttributes.register(Fluids.WATER, new Vessels.Water());
        FluidVariantAttributes.register(Fluids.LAVA, new Vessels.Lava());

        ItemStorage.SIDED.registerForBlocks((level, pos, state, be, side) -> Hamper.composter(level, pos, side), Blocks.COMPOSTER);
        ItemStorage.SIDED.registerFallback((level, pos, state, be, side) -> be instanceof SidedStorageBlockEntity s ? s.getItemStorage(side) : null);
        ItemStorage.SIDED.registerFallback((level, pos, state, be, side) -> {
            Container wrap = null;
            if (state.getBlock() instanceof WorldlyContainerHolder holder) {
                WorldlyContainer first = holder.getContainer(state, level, pos);
                WorldlyContainer second = holder.getContainer(state, level, pos);
                // only a container that is the same each time is kept: the composter's isn't
                if (first == second && first != null) {
                    return ContainerStorage.of(first, side);
                }
            }
            if (be instanceof Container container) {
                if (be instanceof ChestBlockEntity && state.getBlock() instanceof ChestBlock chest) {
                    wrap = ChestBlock.getContainer(chest, state, level, pos, true);
                    if (wrap instanceof CompoundContainer both) {
                        return new CombinedSlottedStorage<>(List.of(ContainerStorage.of(half(both, "container1"), side),
                                ContainerStorage.of(half(both, "container2"), side)));
                    }
                } else {
                    wrap = container;
                }
            }
            return wrap != null ? ContainerStorage.of(wrap, side) : null;
        });

        ItemStorage.ITEM.registerForItems((stack, context) -> Hamper.containerContents(context, 27), Items.SHULKER_BOX);
        Items.DYED_SHULKER_BOX.forEach(box -> ItemStorage.ITEM.registerForItems((stack, context) -> Hamper.containerContents(context, 27), box));
        ItemStorage.ITEM.registerForItems((stack, context) -> Hamper.bundle(context), Items.BUNDLE);
        Items.DYED_BUNDLE.forEach(bundle -> ItemStorage.ITEM.registerForItems((stack, context) -> Hamper.bundle(context), bundle));
    }

    /** One half of a double chest (the game keeps them to itself). */
    private static Container half(CompoundContainer both, String which) {
        try {
            Field f = CompoundContainer.class.getDeclaredField(which);
            f.setAccessible(true);
            return (Container) f.get(both);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Embroidery: a double chest's halves can't be read", e);
        }
    }
}
