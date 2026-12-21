package io.github.hronosin.miracle.toolchain;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * A fluid a mod created with {@link Creation#fluid}: its two halves (the source, and the flowing
 * fluid it spreads as), the block it stands in the world as, and its bucket. Like a
 * {@link Relic}, it's known by its id from the start and made when the game builds its registries.
 *
 * <pre>{@code
 * HOLY_WATER = Creation.fluid("holy_water").color(0xB8E0FF).light(6).inTab("tools_and_utilities");
 * ...
 * level.setBlock(pos, HOLY_WATER.block().get().defaultBlockState(), 3);
 * }</pre>
 *
 * <p>Ids: the source is {@code <namespace>:<name>}, the flowing fluid
 * {@code <namespace>:flowing_<name>} (as the game names its own), the block {@code <name>} and
 * the bucket {@code <name>_bucket}. By default it spreads like water: every 5 ticks, 4 blocks
 * looking for a way down, losing a level per block, and two sources make a third. Its look is
 * the game's water textures, tinted by {@link #color}, unless it has its own {@link #textures}.
 *
 * <p>How things move in it comes from the game's fluid tags, which are data: a fluid in
 * {@code minecraft:water} is swum in, in {@code minecraft:lava} it burns. {@code miracle scribe
 * fluid <name>} writes the tag (water), the bucket's look and the names.
 *
 * <p>For a fluid that behaves differently, make it from your own {@link Flow}:
 * {@code Creation.fluid("anti_water", MyFlow::new)}. Event Horizon's {@code Jet} is one.
 */
public final class Spring {

    final String namespace;
    final String path;
    final Flow.Maker maker;
    final Relic<Block> block;
    final Relic<Item> bucket;
    private volatile Flow source;
    private volatile Flow flowing;

    int color = -1;
    Identifier still;
    Identifier flow;
    int tickDelay = 5;
    int dropOff = 1;
    int spreadDistance = 4;
    boolean infinite = true;
    int light;
    Consumer<Entity> inside;

    Spring(String namespace, String path, Flow.Maker maker) {
        this.namespace = namespace;
        this.path = path;
        this.maker = maker;
        this.block = new Relic<>(namespace, path);
        this.bucket = new Relic<>(namespace, path + "_bucket");
    }

    /** {@code namespace:name}: the source's id. */
    public Identifier id() {
        return Identifier.fromNamespaceAndPath(namespace, path);
    }

    /** The source: what a bucket places, and what fills it again. Throws before the registries are built. */
    public FlowingFluid source() {
        return made(source);
    }

    /** The flowing fluid it spreads as. */
    public FlowingFluid flowing() {
        return made(flowing);
    }

    /** The block it stands in the world as. Placing its default state places a source. */
    public Relic<Block> block() {
        return block;
    }

    /** Its bucket. */
    public Relic<Item> bucket() {
        return bucket;
    }

    /** True once the game has made it. */
    public boolean exists() {
        return source != null;
    }

    // --- how it looks ---------------------------------------------------------------------------

    /** Tints its textures, as {@code 0xRRGGBB} (the game's water is {@code 0x3F76E4}). Default: none. */
    public Spring color(int rgb) {
        Creation.checkOpen("Spring.color");
        this.color = rgb & 0xFFFFFF;
        return this;
    }

    /**
     * Its own textures, as block textures ({@code "mymod:block/holy_water_still"}, a picture in
     * {@code assets/mymod/textures/block/}): the still one on top, the flowing one on the sides
     * and where it runs. Animated like any block texture, with a {@code .png.mcmeta}.
     */
    public Spring textures(String still, String flow) {
        Creation.checkOpen("Spring.textures");
        this.still = Identifier.parse(still);
        this.flow = Identifier.parse(flow);
        return this;
    }

    /** Block light it gives off, 0 to 15 (lava: 15). Default 0. */
    public Spring light(int level) {
        Creation.checkOpen("Spring.light");
        this.light = Math.clamp(level, 0, 15);
        return this;
    }

    // --- how it spreads -------------------------------------------------------------------------

    /** Ticks between steps of spreading: water 5, lava 30 (10 in the Nether). */
    public Spring tickDelay(int ticks) {
        Creation.checkOpen("Spring.tickDelay");
        this.tickDelay = Math.max(1, ticks);
        return this;
    }

    /** Levels lost per block it runs: water 1 (seven blocks), lava 2 (three blocks). */
    public Spring dropOff(int levels) {
        Creation.checkOpen("Spring.dropOff");
        this.dropOff = Math.clamp(levels, 1, 7);
        return this;
    }

    /** How far it looks for a way down before spreading evenly: water 4, lava 2. */
    public Spring spreadDistance(int blocks) {
        Creation.checkOpen("Spring.spreadDistance");
        this.spreadDistance = Math.clamp(blocks, 0, 8);
        return this;
    }

    /** Whether two sources next to each other make a third, like water (default) and unlike lava. */
    public Spring infinite(boolean infinite) {
        Creation.checkOpen("Spring.infinite");
        this.infinite = infinite;
        return this;
    }

    /** Runs on the server for every entity standing in it, once a tick. */
    public Spring whenInside(Consumer<Entity> handler) {
        Creation.checkOpen("Spring.whenInside");
        this.inside = handler;
        return this;
    }

    /** Shows its bucket in a creative tab, like {@link Relic#inTab}. */
    public Spring inTab(String tabId) {
        bucket.inTab(tabId);
        return this;
    }

    @Override
    public String toString() {
        return namespace + ":" + path;
    }

    /**
     * Made and registered in the Workshop, before the blocks (the block asks for its states):
     * both halves, each with its states numbered after the game's own, as the game does for its
     * fluids.
     */
    void make() {
        source = Flow.make(maker, this, true);
        flowing = Flow.make(maker, this, false);
        register(source, id());
        register(flowing, Identifier.fromNamespaceAndPath(namespace, "flowing_" + path));
    }

    /**
     * The fog color under a created fluid the camera is in: its color, darkened as the game's
     * water fog is (0xRRGGBB); -1 when the camera isn't in one, or it has no color. Here, not in
     * Fountain: Fountain is loaded at transform time, and this code names game classes.
     */
    static int fogColor(Object level, Object camera) {
        if (Creation.springs().isEmpty()) {
            return -1;
        }
        net.minecraft.world.level.Level l = (net.minecraft.world.level.Level) level;
        net.minecraft.world.phys.Vec3 at = ((net.minecraft.client.Camera) camera).position();
        net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(at);
        net.minecraft.world.level.material.FluidState f = l.getFluidState(pos);
        if (!(f.getType() instanceof Flow flow) || flow.spring().color < 0
                || at.y > pos.getY() + f.getHeight(l, pos)) {
            return -1;
        }
        int c = flow.spring().color;
        return (int) ((c >> 16 & 0xFF) * 0.22f) << 16 | (int) ((c >> 8 & 0xFF) * 0.22f) << 8 | (int) ((c & 0xFF) * 0.22f);
    }

    static void register(Fluid fluid, Identifier id) {
        net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.FLUID,
                net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.FLUID, id), fluid);
        for (FluidState state : fluid.getStateDefinition().getPossibleStates()) {
            Fluid.FLUID_STATE_REGISTRY.add(state);
        }
    }

    private FlowingFluid made(Flow f) {
        if (f == null) {
            throw new IllegalStateException(this + " is made when the game builds its registries; it's too early to ask for it.");
        }
        return f;
    }

    /**
     * The block: the game's liquid block (its constructor is protected, hence the braces), with
     * water's properties (no collision, replaceable, washed away by pistons...) under its own id.
     */
    static Block block(Spring s) {
        int light = s.light;
        return new LiquidBlock(s.source(), net.minecraft.world.level.block.state.BlockBehaviour.Properties
                .ofFullCopy(net.minecraft.world.level.block.Blocks.WATER)
                .setId(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.BLOCK, s.block.id()))
                .lightLevel(st -> light)) {
        };
    }

    /**
     * A half of a fluid: what the game ticks, spreads and draws. Spreads like water, with the
     * numbers its {@link Spring} was given. Extend it for a fluid that does more; the methods are
     * the game's own {@link FlowingFluid} ones, so anything it lets a fluid override, a Flow can.
     */
    public static class Flow extends FlowingFluid {

        /** How a mod makes its own: usually a constructor, {@code MyFlow::new}. */
        @FunctionalInterface
        public interface Maker {
            Flow make(Spring spring, boolean source);
        }

        /**
         * Which half the constructor running now makes. The game asks a fluid for its properties
         * from inside its own constructor, before a subclass has set any field.
         */
        private static final ThreadLocal<Boolean> MAKING_SOURCE = new ThreadLocal<>();

        protected final Spring spring;
        protected final boolean source;

        @SuppressWarnings("this-escape") // as the game's own fluids do: the state is the class's own
        public Flow(Spring spring, boolean source) {
            super();
            this.spring = spring;
            this.source = source;
            registerDefaultState(source ? getStateDefinition().any()
                    : getStateDefinition().any().setValue(LEVEL, 7));
        }

        static Flow make(Maker maker, Spring spring, boolean source) {
            MAKING_SOURCE.set(source);
            try {
                Flow f = maker.make(spring, source);
                if (f == null || f.source != source || f.spring != spring) {
                    throw new IllegalStateException(spring + ": a Flow maker has to pass its spring and source on to Flow's constructor");
                }
                return f;
            } finally {
                MAKING_SOURCE.remove();
            }
        }

        /** The spring this half belongs to. */
        public Spring spring() {
            return spring;
        }

        @Override
        protected void createFluidStateDefinition(StateDefinition.Builder<Fluid, FluidState> builder) {
            super.createFluidStateDefinition(builder);
            if (!Boolean.TRUE.equals(MAKING_SOURCE.get())) {
                builder.add(LEVEL);
            }
        }

        @Override
        public Fluid getFlowing() {
            return spring.flowing();
        }

        @Override
        public Fluid getSource() {
            return spring.source();
        }

        @Override
        public Item getBucket() {
            return spring.bucket.exists() ? spring.bucket.get() : Items.AIR;
        }

        @Override
        protected boolean canConvertToSource(ServerLevel level) {
            return spring.infinite;
        }

        @Override
        protected void beforeDestroyingBlock(LevelAccessor level, BlockPos pos, BlockState state) {
            // what it washes away drops, as with water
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
        protected boolean canBeReplacedWith(FluidState state, BlockGetter level, BlockPos pos, Fluid other, Direction direction) {
            return direction == Direction.DOWN && !other.isSame(this);
        }

        @Override
        protected float getExplosionResistance() {
            return 100f;
        }

        @Override
        protected BlockState createLegacyBlock(FluidState state) {
            return spring.block.get().defaultBlockState().setValue(LiquidBlock.LEVEL, getLegacyLevel(state));
        }

        @Override
        public boolean isSame(Fluid fluid) {
            return fluid instanceof Flow f && f.spring == spring;
        }

        @Override
        public boolean isSource(FluidState state) {
            return source;
        }

        @Override
        public int getAmount(FluidState state) {
            return source ? 8 : state.getValue(LEVEL);
        }

        @Override
        protected void entityInside(Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects) {
            Consumer<Entity> h = spring.inside;
            if (h != null && !level.isClientSide()) {
                h.accept(entity);
            }
        }

        @Override
        public Optional<SoundEvent> getPickupSound() {
            return Optional.of(SoundEvents.BUCKET_FILL);
        }
    }
}
