package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.toolchain.Spring;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

/**
 * Jet (boring name: Upward fluid): a fluid that falls up, like the jets a black hole throws out
 * of its poles. It rises from its source until a ceiling stops it, then spreads along the ceiling
 * as other fluids spread along the floor, and carries whatever swims in it upward. Made with
 * MiracleToolChain's {@code Creation.fluid}, so it has its block, bucket, color and textures
 * like any created fluid:
 *
 * <pre>{@code
 * ANTI_WATER = Creation.fluid("anti_water", Jet::new).color(0xC070FF).light(4);  // onLaunch()
 * }</pre>
 *
 * <p>Its own way of spreading, simpler than the game's: no looking ahead for the way up, it
 * spreads evenly; two sources side by side under a ceiling make a third if its Spring is
 * {@code infinite}. It's drawn upside down ({@link JetLooks}): the game's own fluid drawing, its
 * surface at the bottom of a block, a sheet hanging from the ceiling, its flow running up the
 * sides. Things in it count as fully in it, however little of it there is. On 26.4 and 1.21.11
 * it's the same, through fallbacks (fluids and their drawing changed there).
 */
@Experimental
public class Jet extends Spring.Flow {

    /** How hard it pushes up, in blocks per tick per tick: a bit more than gravity. */
    private static final double LIFT = 0.1;

    public Jet(Spring spring, boolean source) {
        super(spring, source);
    }

    @Override
    public void tick(ServerLevel level, BlockPos pos, BlockState block, FluidState state) {
        if (!state.isSource()) {
            FluidState fed = fed(level, pos);
            if (fed.isEmpty()) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                return;
            }
            if (!fed.equals(state)) {
                state = fed;
                level.setBlock(pos, fed.createLegacyBlock(), Block.UPDATE_ALL);
            }
        }
        rise(level, pos, state);
    }

    /** What a flowing block here gets from its neighbors: a full column from below, or one less than the best beside it. */
    private FluidState fed(ServerLevel level, BlockPos pos) {
        FluidState below = level.getFluidState(pos.below());
        if (ours(below)) {
            return flowing(8, true);
        }
        int best = 0;
        int sources = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            FluidState n = level.getFluidState(pos.relative(d));
            if (!ours(n)) {
                continue;
            }
            if (n.isSource()) {
                sources++;
            }
            int amount = n.isSource() || falling(n) ? 8 : n.getAmount();
            best = Math.max(best, amount - getDropOff(level));
        }
        if (sources >= 2 && canConvertToSource(level)) {
            BlockState above = level.getBlockState(pos.above());
            if (above.isFaceSturdy(level, pos.above(), Direction.DOWN) || above.getFluidState().isSource() && ours(above.getFluidState())) {
                return sourceState();
            }
        }
        return best <= 0 ? Blocks.AIR.defaultBlockState().getFluidState() : flowing(Math.min(best, 7), false);
    }

    /** Up if it can, else along the ceiling. */
    private void rise(ServerLevel level, BlockPos pos, FluidState state) {
        BlockPos up = pos.above();
        if (fill(level, up, flowing(8, true), 8)) {
            return;
        }
        int amount = state.isSource() || falling(state) ? 8 : state.getAmount();
        int next = amount - getDropOff(level);
        if (next <= 0) {
            return;
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            fill(level, pos.relative(d), flowing(next, false), next);
        }
    }

    /** Puts {@code into} at {@code pos} if it's empty, replaceable, or less of this fluid. */
    private boolean fill(ServerLevel level, BlockPos pos, FluidState into, int amount) {
        BlockState there = level.getBlockState(pos);
        FluidState fluid = there.getFluidState();
        if (ours(fluid)) {
            if (fluid.isSource() || falling(fluid) || fluid.getAmount() >= amount) {
                return falling(fluid) || fluid.isSource(); // a column is already there: the way up is taken
            }
        } else if (!there.isAir() && !(there.canBeReplaced() && fluid.isEmpty())) {
            return false;
        } else if (!there.isAir()) {
            beforeDestroyingBlock(level, pos, there);
        }
        level.setBlock(pos, into.createLegacyBlock(), Block.UPDATE_ALL);
        level.scheduleTick(pos, into.getType(), getTickDelay(level));
        return true;
    }

    /** Whether a state is of this jet (either half). */
    private boolean ours(FluidState state) {
        return state.getType() instanceof Spring.Flow f && f.spring() == spring;
    }

    /** For what's in it, it fills its block: a sheet is as deep at the ceiling as on the floor. Its look keeps its levels. */
    @Override
    public float getHeight(FluidState state, BlockGetter level, BlockPos pos) {
        return 1f;
    }

    @Override
    protected void entityInside(Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects) {
        Vec3 v = entity.getDeltaMovement();
        if (v.y < 0.5) {
            entity.setDeltaMovement(v.x, Math.min(0.5, v.y + LIFT), v.z);
        }
        entity.resetFallDistance();
        super.entityInside(level, pos, entity, effects);
    }

    // what changed in 26.4 (one fluid with a source property, no falling one): its fallback replaces these

    /** A flowing state: {@code amount} 1 to 8, falling or not. */
    protected FluidState flowing(int amount, boolean falling) {
        return getFlowing(amount, falling);
    }

    /** The source state. */
    protected FluidState sourceState() {
        return getSource(false);
    }

    /** Whether a state of it is a falling (here: rising) column. */
    protected boolean falling(FluidState state) {
        return state.getValue(FALLING);
    }
}
