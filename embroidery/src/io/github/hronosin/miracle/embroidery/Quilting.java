package io.github.hronosin.miracle.embroidery;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.datafixers.util.Either;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.effect.EffectEventContext;
import net.fabricmc.fabric.api.entity.event.v1.effect.ServerMobEffectEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.util.EventResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ConversionParams;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * What Embroidery's hooks call for living entities' events (Fabric API's entity-events mixins)
 * and for players tracking entities (its networking ServerEntityMixin): hurt and killed, mobs
 * converted, beds and sleep, mob effects added and removed (with the command that did it), as
 * Fabric's mixins fire them.
 */
final class Quilting {

    private Quilting() {
    }

    // ---- damage and death

    /** {@code hurtServer}, where it asks whether the entity sleeps: whether the damage may be taken at all. */
    static boolean allowDamage(Object entity, Object source, Object amount) {
        return ServerLivingEntityEvents.ALLOW_DAMAGE.invoker().allowDamage((LivingEntity) entity, (DamageSource) source, (Float) amount);
    }

    /** {@code hurtServer}'s last return: the damage taken (or blocked), if the entity lives. */
    static void afterDamage(Object entity, Object source, Object baseDamageTaken, Object damageTaken, Object blocked) {
        LivingEntity e = (LivingEntity) entity;
        if (!e.isDeadOrDying()) {
            ServerLivingEntityEvents.AFTER_DAMAGE.invoker().afterDamage(e, (DamageSource) source, (Float) baseDamageTaken,
                    (Float) damageTaken, (Boolean) blocked);
        }
    }

    /** {@code die}: the entity died. */
    static void died(Object entity, Object source) {
        ServerLivingEntityEvents.AFTER_DEATH.invoker().afterDeath((LivingEntity) entity, (DamageSource) source);
    }

    /** {@code Mob.convertTo}, the new mob on its way into the level: the conversion told. */
    static Object converted(Object previous, Object converted, Object params) {
        ServerLivingEntityEvents.MOB_CONVERSION.invoker().onConversion((Mob) previous, (Mob) converted, (ConversionParams) params);
        return converted;
    }

    // ---- sleep

    /** {@code startSleeping}'s return: it started, if it says so. */
    static void startedSleeping(Object entity, Object pos, boolean started) {
        if (started) {
            EntitySleepEvents.START_SLEEPING.invoker().onStartSleeping((LivingEntity) entity, (BlockPos) pos);
        }
    }

    /** {@code stopSleeping}'s head: waking up, from where it sleeps (if it does). */
    static void stoppingSleeping(Object entity) {
        LivingEntity e = (LivingEntity) entity;
        BlockPos pos = e.getSleepingPos().orElse(null);
        if (pos != null) {
            EntitySleepEvents.STOP_SLEEPING.invoker().onStopSleeping(e, pos);
        }
    }

    /** {@code checkBedExists}' return: whether the bed still is one, a listener's answer instead of the game's; null: the game's. */
    static Boolean bedExists(Object entity, boolean vanilla) {
        LivingEntity e = (LivingEntity) entity;
        BlockPos pos = e.getSleepingPos().orElse(null);
        if (pos == null) {
            return null;
        }
        BlockState state = e.level().getBlockState(pos);
        EventResult r = EntitySleepEvents.ALLOW_BED.invoker().allowBed(e, pos, state, vanilla);
        return r == EventResult.PASS ? null : r.allowAction();
    }

    /** The block a sleeper's bed is, as going to sleep and waking up read it: a bed (a red one) if a listener says it is one. */
    static Object bedState(Object entity, Object pos, Object state) {
        BlockState s = (BlockState) state;
        EventResult r = EntitySleepEvents.ALLOW_BED.invoker().allowBed((LivingEntity) entity, (BlockPos) pos, s,
                s.getBlock() instanceof AbstractBedBlock);
        return r.allowAction(false) ? Blocks.BED.red().defaultBlockState() : s;
    }

    /** The bed's occupied state set, going to sleep or waking up: a listener may set it itself; a block that isn't a bed is left be. */
    static boolean occupy(Object entity, Object level, Object pos, Object state, Setter original) {
        Level world = (Level) level;
        BlockPos at = (BlockPos) pos;
        BlockState was = world.getBlockState(at);
        boolean occupied = ((BlockState) state).getValue(AbstractBedBlock.OCCUPIED);
        if (EntitySleepEvents.SET_BED_OCCUPATION_STATE.invoker().setBedOccupationState((LivingEntity) entity, at, was, occupied)) {
            return true;
        }
        if (was.hasProperty(AbstractBedBlock.OCCUPIED)) {
            return original.set(world, at, was.setValue(AbstractBedBlock.OCCUPIED, occupied));
        }
        return false;
    }

    /** {@code Level.setBlockAndUpdate}, as a hook has it. */
    @FunctionalInterface
    interface Setter {
        boolean set(Object level, Object pos, Object state);
    }

    /** Where a sleeper stands up: the game's (if its bed still is one), then the listeners'. */
    static Object wakeUpPosition(Object entity, Object pos, Supplier<Object> original) {
        LivingEntity e = (LivingEntity) entity;
        BlockPos at = (BlockPos) pos;
        BlockState bed = e.level().getBlockState(at);
        @SuppressWarnings("unchecked")
        Optional<Vec3> vanilla = bed.getBlock() instanceof AbstractBedBlock ? (Optional<Vec3>) original.get() : Optional.empty();
        return Optional.ofNullable(EntitySleepEvents.MODIFY_WAKE_UP_POSITION.invoker().modifyWakeUpPosition(e, at, bed, vanilla.orElse(null)));
    }

    /** The direction a sleeper lies in, the listeners' way. */
    static Object sleepDirection(Object entity, Object pos, Object direction) {
        return EntitySleepEvents.MODIFY_SLEEPING_DIRECTION.invoker().modifySleepDirection((LivingEntity) entity, (BlockPos) pos, (Direction) direction);
    }

    /** {@code ServerPlayer.startSleepInBed}'s facing of the bed: the bed's (if it has one), then the listeners'; null stops the player. */
    static Object bedFacing(Object player, Object pos, Object state, Object property, Supplier<Object> original) {
        Object initial = ((BlockState) state).hasProperty((Property<?>) property) ? original.get() : null;
        return sleepDirection(player, pos, initial);
    }

    /** {@code Player.startSleepInBed}'s head: a listener's problem stops the player; null lets the game go on. */
    static Object allowSleeping(Object player, Object pos) {
        Player.BedSleepingProblem problem = EntitySleepEvents.ALLOW_SLEEPING.invoker().allowSleep((Player) player, (BlockPos) pos);
        return problem == null ? null : Either.left(problem);
    }

    /** What stops a player whose sleeping direction a listener took away. */
    static Object noDirection() {
        return Either.left(Player.BedSleepingProblem.OTHER_PROBLEM);
    }

    /** {@code isSleepingLongEnough}: a player asleep long enough counts if every listener lets them. */
    static boolean resettingTime(Object player, boolean vanilla) {
        return vanilla ? EntitySleepEvents.ALLOW_RESETTING_TIME.invoker().allowResettingTime((Player) player) : vanilla;
    }

    /** Whether going to bed sets the player's spawn there. */
    static boolean allowSettingSpawn(Object player, Object config) {
        return EntitySleepEvents.ALLOW_SETTING_SPAWN.invoker().allowSettingSpawn((Player) player,
                ((ServerPlayer.RespawnConfig) config).respawnData().pos());
    }

    /** Whether no monster nearby keeps the player from sleeping, a listener's word before the game's. */
    static boolean noMonsters(Object player, Object pos, boolean vanilla) {
        return EntitySleepEvents.ALLOW_NEARBY_MONSTERS.invoker().allowNearbyMonsters((Player) player, (BlockPos) pos, vanilla).allowAction(vanilla);
    }

    // ---- mob effects

    /** What caused an effect event: a command (its name), or nothing said (Fabric's EffectEventContextImpl). */
    private record Cause(boolean isFromCommand, String commandName) implements EffectEventContext {
    }

    private static final EffectEventContext NO_COMMAND = new Cause(false, null);

    /** The commands running on this thread, innermost last (Fabric's MobEffectUtil). */
    private static final ThreadLocal<Deque<EffectEventContext>> COMMANDS = ThreadLocal.withInitial(ArrayDeque::new);

    static EffectEventContext context() {
        EffectEventContext c = COMMANDS.get().peekLast();
        return c == null ? NO_COMMAND : c;
    }

    /** Runs a command's piece with its name as the effects' context, if its first node is a word. */
    static <T> T inCommand(Object node, Supplier<T> run) {
        if (!(node instanceof LiteralCommandNode<?> literal)) {
            return run.get();
        }
        Deque<EffectEventContext> stack = COMMANDS.get();
        stack.addLast(new Cause(true, literal.getName()));
        try {
            return run.get();
        } finally {
            stack.removeLast();
        }
    }

    /** A command context's first node (ContextChain.runExecutable's). */
    static Object firstNode(Object context) {
        return ((CommandContext<?>) context).getNodes().getFirst().getNode();
    }

    /** A queued command entry's first node, if it's a top-level one (CommandQueueEntry.execute's); null otherwise. */
    static Object queuedNode(Object action) {
        if (!TOP_LEVEL.isInstance(action)) {
            return null;
        }
        CommandNode<?> node = ((com.mojang.brigadier.context.ContextChain<?>) CHAIN.get(action)).getTopContext().getNodes().getFirst().getNode();
        return node;
    }

    private static final Class<?> TOP_LEVEL;
    private static final VarHandle CHAIN;

    static {
        try {
            ClassLoader game = LivingEntity.class.getClassLoader();
            Class<?> build = Class.forName("net.minecraft.commands.execution.tasks.BuildContexts", false, game);
            TOP_LEVEL = Class.forName("net.minecraft.commands.execution.tasks.BuildContexts$TopLevel", false, game);
            CHAIN = MethodHandles.privateLookupIn(build, MethodHandles.lookup())
                    .findVarHandle(build, "command", com.mojang.brigadier.context.ContextChain.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static boolean client(Object entity) {
        return ((Entity) entity).level().isClientSide();
    }

    /** {@code canBeAffected}: an effect every listener lets on, then the game's say. */
    static boolean canBeAffected(Object entity, Object effect, Supplier<Boolean> original) {
        if (client(entity)) {
            return original.get();
        }
        if (!ServerMobEffectEvents.ALLOW_ADD.invoker().allowAdd((MobEffectInstance) effect, (LivingEntity) entity, context())) {
            return false;
        }
        return original.get();
    }

    static void beforeAdd(Object entity, Object effect) {
        if (!client(entity)) {
            ServerMobEffectEvents.BEFORE_ADD.invoker().beforeAdd((MobEffectInstance) effect, (LivingEntity) entity, context());
        }
    }

    static void afterAdd(Object entity, Object effect) {
        if (!client(entity)) {
            ServerMobEffectEvents.AFTER_ADD.invoker().afterAdd((MobEffectInstance) effect, (LivingEntity) entity, context());
        }
    }

    /** {@code removeEffect}: an effect on the entity goes only if every listener lets it, the before-removal told first. */
    @SuppressWarnings("unchecked")
    static boolean removeEffect(Object entity, Object holder, Supplier<Boolean> original) {
        if (client(entity)) {
            return original.get();
        }
        LivingEntity e = (LivingEntity) entity;
        MobEffectInstance instance = e.getEffect((Holder<MobEffect>) holder);
        if (instance == null) {
            return original.get();
        }
        if (!ServerMobEffectEvents.ALLOW_EARLY_REMOVE.invoker().allowEarlyRemove(instance, e, context())) {
            return false;
        }
        beforeRemove(entity, instance);
        return original.get();
    }

    static void beforeRemove(Object entity, Object effect) {
        if (!client(entity)) {
            ServerMobEffectEvents.BEFORE_REMOVE.invoker().beforeRemove((MobEffectInstance) effect, (LivingEntity) entity, context());
        }
    }

    /**
     * {@code removeAllEffects}' clearing of the effects: each one told it's going, all cleared, then
     * the ones a listener keeps put back (the removal told of them all, as Fabric's).
     */
    @SuppressWarnings("unchecked")
    static void removeAll(Object entity, Object effects, Runnable clear) {
        if (client(entity)) {
            clear.run();
            return;
        }
        LivingEntity e = (LivingEntity) entity;
        for (MobEffectInstance i : e.getActiveEffects()) {
            ServerMobEffectEvents.BEFORE_REMOVE.invoker().beforeRemove(i, e, context());
        }
        Map<Holder<MobEffect>, MobEffectInstance> map = (Map<Holder<MobEffect>, MobEffectInstance>) effects;
        Set<Map.Entry<Holder<MobEffect>, MobEffectInstance>> was = Set.copyOf(map.entrySet());
        clear.run();
        for (Map.Entry<Holder<MobEffect>, MobEffectInstance> en : was) {
            if (!ServerMobEffectEvents.ALLOW_EARLY_REMOVE.invoker().allowEarlyRemove(en.getValue(), e, context())) {
                map.put(en.getKey(), en.getValue());
            }
        }
    }

    /** {@code onEffectsRemoved}' return: each effect gone told. */
    @SuppressWarnings("unchecked")
    static void afterRemove(Object entity, Object effects) {
        if (client(entity)) {
            return;
        }
        for (MobEffectInstance i : (Collection<MobEffectInstance>) effects) {
            ServerMobEffectEvents.AFTER_REMOVE.invoker().afterRemove(i, (LivingEntity) entity, context());
        }
    }

    // ---- entity tracking

    private static final VarHandle TRACKED;

    static {
        try {
            TRACKED = MethodHandles.privateLookupIn(ServerEntity.class, MethodHandles.lookup())
                    .findVarHandle(ServerEntity.class, "entity", Entity.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /** {@code ServerEntity.addPairing}'s end: the player tracks the entity now. */
    static void startTracking(Object serverEntity, Object player) {
        EntityTrackingEvents.START_TRACKING.invoker().onStartTracking((Entity) TRACKED.get(serverEntity), (ServerPlayer) player);
    }

    /** {@code ServerEntity.removePairing}'s head: the player stops tracking the entity. */
    static void stopTracking(Object serverEntity, Object player) {
        EntityTrackingEvents.STOP_TRACKING.invoker().onStopTracking((Entity) TRACKED.get(serverEntity), (ServerPlayer) player);
    }
}
