package io.github.hronosin.miracle.embroidery.bobbin;

import com.google.common.collect.MapMaker;
import com.google.common.primitives.Ints;
import net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.TransactionContext;
import net.fabricmc.fabric.api.transfer.v1.transaction.base.SnapshotParticipant;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;

/**
 * Fabric API's cauldron storage: a registered cauldron's fluid, by whole levels. Changed quietly
 * inside a transaction (the block set without updates), and set again, with them, once committed.
 */
public final class Cauldrons extends SnapshotParticipant<BlockState> implements SingleSlotStorage<FluidVariant> {

    private record Place(Level level, BlockPos pos) {
        @Override
        public String toString() {
            return Hems.forGlobalPos(level, pos);
        }
    }

    private static final Map<Place, Cauldrons> CAULDRONS = new MapMaker().concurrencyLevel(1).weakValues().makeMap();

    private final Place place;
    private BlockState lastReleased;

    private Cauldrons(Place place) {
        this.place = place;
    }

    public static Cauldrons get(Level level, BlockPos pos) {
        return CAULDRONS.computeIfAbsent(new Place(level, pos.immutable()), Cauldrons::new);
    }

    private CauldronFluidContent current() {
        CauldronFluidContent content = CauldronFluidContent.getForBlock(createSnapshot().getBlock());
        if (content == null) {
            throw new IllegalStateException("Unexpected error: no cauldron at location " + place);
        }
        return content;
    }

    private void setLevel(CauldronFluidContent content, int level, TransactionContext transaction) {
        updateSnapshots(transaction);
        BlockState state = content.block.defaultBlockState();
        if (content.levelProperty != null) {
            state = state.setValue(content.levelProperty, level);
        }
        place.level().setBlock(place.pos(), state, 0);
    }

    @Override
    public long insert(FluidVariant resource, long maxAmount, TransactionContext transaction) {
        StoragePreconditions.notBlankNotNegative(resource, maxAmount);
        CauldronFluidContent into = CauldronFluidContent.getForFluid(resource.getFluid());
        if (into != null) {
            int maxLevels = Ints.saturatedCast(maxAmount / into.amountPerLevel);
            if (getAmount() == 0) {
                int levels = Math.min(maxLevels, into.maxLevel);
                if (levels > 0) {
                    setLevel(into, levels, transaction);
                }
                return levels * into.amountPerLevel;
            }
            CauldronFluidContent current = current();
            if (resource.isOf(current.fluid)) {
                int level = current.currentLevel(createSnapshot());
                int levels = Math.min(maxLevels, current.maxLevel - level);
                if (levels > 0) {
                    setLevel(current, level + levels, transaction);
                }
                return levels * current.amountPerLevel;
            }
        }
        return 0;
    }

    @Override
    public long extract(FluidVariant resource, long maxAmount, TransactionContext transaction) {
        StoragePreconditions.notBlankNotNegative(resource, maxAmount);
        CauldronFluidContent current = current();
        if (resource.isOf(current.fluid)) {
            int maxLevels = Ints.saturatedCast(maxAmount / current.amountPerLevel);
            int level = current.currentLevel(createSnapshot());
            int levels = Math.min(maxLevels, level);
            if (levels > 0) {
                if (levels == level) {
                    updateSnapshots(transaction);
                    place.level().setBlock(place.pos(), Blocks.CAULDRON.defaultBlockState(), 0);
                } else {
                    setLevel(current, level - levels, transaction);
                }
            }
            return levels * current.amountPerLevel;
        }
        return 0;
    }

    @Override
    public boolean isResourceBlank() {
        return getResource().isBlank();
    }

    @Override
    public FluidVariant getResource() {
        return FluidVariant.of(current().fluid);
    }

    @Override
    public long getAmount() {
        CauldronFluidContent current = current();
        return current.currentLevel(createSnapshot()) * current.amountPerLevel;
    }

    @Override
    public long getCapacity() {
        CauldronFluidContent current = current();
        return current.maxLevel * current.amountPerLevel;
    }

    @Override
    protected BlockState createSnapshot() {
        return place.level().getBlockState(place.pos());
    }

    @Override
    protected void readSnapshot(BlockState snapshot) {
        place.level().setBlock(place.pos(), snapshot, 0);
    }

    @Override
    protected void releaseSnapshot(BlockState snapshot) {
        lastReleased = snapshot;
    }

    @Override
    protected void onFinalCommit() {
        BlockState original = lastReleased;
        BlockState now = createSnapshot();
        if (original != now) {
            // back to what it was, quietly, then the change made for all to see
            place.level().setBlock(place.pos(), original, 0);
            place.level().setBlockAndUpdate(place.pos(), now);
        }
    }

    @Override
    public String toString() {
        return "CauldronStorage[" + place + "]";
    }
}
