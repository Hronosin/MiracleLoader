package io.github.hronosin.miracle.toolchain;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;

import java.util.function.Consumer;

/**
 * 26.4: a fluid is one Fluid, its states sources or not by a property of their own (no separate
 * flowing fluid), made from Fluid.Properties that name its bucket. Both halves of a Spring are
 * that one fluid here.
 */
public final class Spring {

    // declarations, for the file to compile: the real ones are the main class's
    Flow.Maker maker;
    Relic<Item> bucket;
    Relic<Block> block;
    int tickDelay;
    int dropOff;
    int spreadDistance;
    boolean infinite;
    Consumer<Entity> inside;
    private Flow source;
    private Flow flowing;

    public native Identifier id();

    public native FlowingFluid source();

    static native void register(Fluid fluid, Identifier id);

    void make() {
        source = Flow.make(maker, this, true);
        flowing = source;
        register(source, id());
    }

    /** The whole of the 26.4 Flow: what it overrides is 26.4's. */
    public static class Flow extends FlowingFluid {

        @FunctionalInterface
        public interface Maker {
            Flow make(Spring spring, boolean source);
        }

        protected final Spring spring;
        protected final boolean source;

        public Flow(Spring spring, boolean source) {
            super(Fluid.Properties.of()
                    .bucketItem(ResourceKey.create(Registries.ITEM, spring.bucket.id()))
                    .soundEvent(SoundEvents.BUCKET_FILL)
                    .explosionResistance(100f));
            this.spring = spring;
            this.source = source;
        }

        static Flow make(Maker maker, Spring spring, boolean source) {
            Flow f = maker.make(spring, source);
            if (f == null || f.spring != spring) {
                throw new IllegalStateException(spring + ": a Flow maker has to pass its spring on to Flow's constructor");
            }
            return f;
        }

        public Spring spring() {
            return spring;
        }

        @Override
        protected boolean canConvertToSource(ServerLevel level) {
            return spring.infinite;
        }

        @Override
        protected void beforeDestroyingBlock(LevelAccessor level, BlockPos pos, BlockState state) {
            Block.dropResources(state, level, pos, state.hasBlockEntity() ? level.getBlockEntity(pos) : null);
        }

        @Override
        protected int getSlopeFindDistance(LevelReader level) {
            return spring.spreadDistance;
        }

        @Override
        protected int getDropOff(LevelReader level) {
            return spring.dropOff;
        }

        @Override
        public int getTickDelay(LevelReader level) {
            return spring.tickDelay;
        }

        @Override
        protected boolean canBeReplacedWith(FluidState state, BlockGetter level, BlockPos pos, FluidState other, Direction direction) {
            return direction == Direction.DOWN && other.getType() != this;
        }

        @Override
        protected BlockState createLegacyBlock(FluidState state) {
            return spring.block.get().defaultBlockState().setValue(LiquidBlock.LEVEL, getLegacyLevel(state));
        }

        @Override
        protected void entityInside(Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects) {
            Consumer<Entity> h = spring.inside;
            if (h != null && !level.isClientSide()) {
                h.accept(entity);
            }
        }
    }
}
