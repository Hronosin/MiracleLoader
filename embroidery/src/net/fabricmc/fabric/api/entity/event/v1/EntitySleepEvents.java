package net.fabricmc.fabric.api.entity.event.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.util.EventResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Miracle Embroidery's stand-in for Fabric API's: entities going to bed, sleeping and waking up. */
public final class EntitySleepEvents {

    /** Whether a player may start sleeping: a listener's problem stops them (the first one given); null lets them. */
    public static final Event<AllowSleeping> ALLOW_SLEEPING = EventFactory.create(AllowSleeping.class, EventFactory.Behavior.FIRST_NON_NULL);

    /** An entity started sleeping. */
    public static final Event<StartSleeping> START_SLEEPING = EventFactory.create(StartSleeping.class);

    /** An entity is waking up. */
    public static final Event<StopSleeping> STOP_SLEEPING = EventFactory.create(StopSleeping.class);

    /** Whether a block counts as a bed for a sleeping entity: the first listener not passing decides. */
    public static final Event<AllowBed> ALLOW_BED = EventFactory.createArrayBacked(AllowBed.class,
            EventFactory.invokerUntil(AllowBed.class, EventResult.PASS, EventFactory.ExceptionHandling.PROPAGATE));

    /** Whether monsters nearby keep a player from sleeping: the first listener not passing decides. */
    public static final Event<AllowNearbyMonsters> ALLOW_NEARBY_MONSTERS = EventFactory.createArrayBacked(AllowNearbyMonsters.class,
            EventFactory.invokerUntil(AllowNearbyMonsters.class, EventResult.PASS, EventFactory.ExceptionHandling.PROPAGATE));

    /** Whether a sleeping player counts for passing the night: any listener saying no keeps it. */
    public static final Event<AllowResettingTime> ALLOW_RESETTING_TIME = EventFactory.create(AllowResettingTime.class, EventFactory.Behavior.STOP_ON_FALSE);

    /** The direction a sleeping entity lies in, each listener given the last one's. */
    public static final Event<ModifySleepingDirection> MODIFY_SLEEPING_DIRECTION = EventFactory.create(ModifySleepingDirection.class, EventFactory.Behavior.CHAIN);

    /** Whether a player going to bed sets their spawn point there: any listener saying no keeps it. */
    public static final Event<AllowSettingSpawn> ALLOW_SETTING_SPAWN = EventFactory.create(AllowSettingSpawn.class, EventFactory.Behavior.STOP_ON_FALSE);

    /** A bed's occupied state about to change: a listener saying it has set it (true) keeps the game from doing so. */
    public static final Event<SetBedOccupationState> SET_BED_OCCUPATION_STATE = EventFactory.create(SetBedOccupationState.class, EventFactory.Behavior.STOP_ON_TRUE);

    /** Where an entity waking up stands, each listener given the last one's. */
    public static final Event<ModifyWakeUpPosition> MODIFY_WAKE_UP_POSITION = EventFactory.create(ModifyWakeUpPosition.class, EventFactory.Behavior.CHAIN);

    private EntitySleepEvents() {
    }

    @FunctionalInterface
    public interface AllowSleeping {
        Player.BedSleepingProblem allowSleep(Player player, BlockPos sleepingPos);
    }

    @FunctionalInterface
    public interface StartSleeping {
        void onStartSleeping(LivingEntity entity, BlockPos sleepingPos);
    }

    @FunctionalInterface
    public interface StopSleeping {
        void onStopSleeping(LivingEntity entity, BlockPos sleepingPos);
    }

    @FunctionalInterface
    public interface AllowBed {
        EventResult allowBed(LivingEntity entity, BlockPos sleepingPos, BlockState state, boolean vanillaResult);
    }

    @FunctionalInterface
    public interface AllowSleepTime {
        EventResult allowSleepTime(Player player, BlockPos sleepingPos, boolean vanillaResult);
    }

    @FunctionalInterface
    public interface AllowNearbyMonsters {
        EventResult allowNearbyMonsters(Player player, BlockPos sleepingPos, boolean vanillaResult);
    }

    @FunctionalInterface
    public interface AllowResettingTime {
        boolean allowResettingTime(Player player);
    }

    @FunctionalInterface
    public interface ModifySleepingDirection {
        Direction modifySleepDirection(LivingEntity entity, BlockPos sleepingPos, Direction sleepingDirection);
    }

    @FunctionalInterface
    public interface AllowSettingSpawn {
        boolean allowSettingSpawn(Player player, BlockPos sleepingPos);
    }

    @FunctionalInterface
    public interface SetBedOccupationState {
        boolean setBedOccupationState(LivingEntity entity, BlockPos sleepingPos, BlockState bedState, boolean occupied);
    }

    @FunctionalInterface
    public interface ModifyWakeUpPosition {
        Vec3 modifyWakeUpPosition(LivingEntity entity, BlockPos sleepingPos, BlockState bedState, Vec3 wakeUpPos);
    }
}
