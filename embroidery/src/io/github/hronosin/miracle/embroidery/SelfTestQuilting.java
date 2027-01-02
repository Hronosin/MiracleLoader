package io.github.hronosin.miracle.embroidery;

import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.datafixers.util.Either;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.entity.event.v1.effect.EffectEventContext;
import net.fabricmc.fabric.api.entity.event.v1.effect.FabricMobEffect;
import net.fabricmc.fabric.api.entity.event.v1.effect.ServerMobEffectEvents;
import net.fabricmc.fabric.api.loot.v3.FabricLootPoolBuilder;
import net.fabricmc.fabric.api.loot.v3.FabricLootTableBuilder;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableSource;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.util.EventResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ConversionParams;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.EmptyLootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Fabric API's entity events (ServerLivingEntityEvents, EntitySleepEvents, ServerMobEffectEvents),
 * loot tables (loot-api-v3) and EntityTrackingEvents, as Architectury uses them. The shapes against
 * Fabric API 0.170.0's list; what the hooks' glue does, driven as the hooks drive it; and where the
 * hooks land in the game's own code, RGCT weaving the game's classes with the hooks as baked for
 * this game.
 */
final class SelfTestQuilting {

    private static BiConsumer<String, Boolean> check;

    private SelfTestQuilting() {
    }

    private static void check(String what, boolean ok) {
        check.accept(what, ok);
    }

    static void run(BiConsumer<String, Boolean> checker) throws IOException {
        check = checker;
        net.minecraft.server.Bootstrap.bootStrap();
        SelfTest.conformance("entity events, loot tables, entity tracking", FABRIC, 80);
        living();
        sleep();
        effects();
        tracking();
        loot();
        woven();
    }

    /** Fabric API 0.170.0's members of what's here, read off test-fixtures/fabric-api-members.txt. */
    private static final String FABRIC = """
            net/fabricmc/fabric/api/entity/event/v1/effect/EffectEventContext commandName()Ljava/lang/String;
            net/fabricmc/fabric/api/entity/event/v1/effect/EffectEventContext isFromCommand()Z
            net/fabricmc/fabric/api/entity/event/v1/effect/FabricMobEffect onEffectAdded(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/LivingEntity;)V
            net/fabricmc/fabric/api/entity/event/v1/effect/FabricMobEffect onEffectRemoved(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/LivingEntity;)V
            net/fabricmc/fabric/api/entity/event/v1/effect/FabricMobEffect onEffectStarted(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/LivingEntity;)V
            net/fabricmc/fabric/api/entity/event/v1/effect/ServerMobEffectEvents$AfterAdd afterAdd(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/LivingEntity;Lnet/fabricmc/fabric/api/entity/event/v1/effect/EffectEventContext;)V
            net/fabricmc/fabric/api/entity/event/v1/effect/ServerMobEffectEvents$AfterRemove afterRemove(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/LivingEntity;Lnet/fabricmc/fabric/api/entity/event/v1/effect/EffectEventContext;)V
            net/fabricmc/fabric/api/entity/event/v1/effect/ServerMobEffectEvents$AllowAdd allowAdd(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/LivingEntity;Lnet/fabricmc/fabric/api/entity/event/v1/effect/EffectEventContext;)Z
            net/fabricmc/fabric/api/entity/event/v1/effect/ServerMobEffectEvents$AllowEarlyRemove allowEarlyRemove(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/LivingEntity;Lnet/fabricmc/fabric/api/entity/event/v1/effect/EffectEventContext;)Z
            net/fabricmc/fabric/api/entity/event/v1/effect/ServerMobEffectEvents$BeforeAdd beforeAdd(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/LivingEntity;Lnet/fabricmc/fabric/api/entity/event/v1/effect/EffectEventContext;)V
            net/fabricmc/fabric/api/entity/event/v1/effect/ServerMobEffectEvents$BeforeRemove beforeRemove(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/LivingEntity;Lnet/fabricmc/fabric/api/entity/event/v1/effect/EffectEventContext;)V
            net/fabricmc/fabric/api/entity/event/v1/effect/ServerMobEffectEvents field AFTER_ADD Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/effect/ServerMobEffectEvents field AFTER_REMOVE Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/effect/ServerMobEffectEvents field ALLOW_ADD Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/effect/ServerMobEffectEvents field ALLOW_EARLY_REMOVE Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/effect/ServerMobEffectEvents field BEFORE_ADD Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/effect/ServerMobEffectEvents field BEFORE_REMOVE Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents$AllowBed allowBed(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/fabricmc/fabric/api/util/EventResult;
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents$AllowNearbyMonsters allowNearbyMonsters(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;Z)Lnet/fabricmc/fabric/api/util/EventResult;
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents$AllowResettingTime allowResettingTime(Lnet/minecraft/world/entity/player/Player;)Z
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents$AllowSettingSpawn allowSettingSpawn(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;)Z
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents$AllowSleeping allowSleep(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/entity/player/Player$BedSleepingProblem;
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents$AllowSleepTime allowSleepTime(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;Z)Lnet/fabricmc/fabric/api/util/EventResult;
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents$ModifySleepingDirection modifySleepDirection(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Lnet/minecraft/core/Direction;
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents$ModifyWakeUpPosition modifyWakeUpPosition(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/phys/Vec3;)Lnet/minecraft/world/phys/Vec3;
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents$SetBedOccupationState setBedOccupationState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Z
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents$StartSleeping onStartSleeping(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/core/BlockPos;)V
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents$StopSleeping onStopSleeping(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/core/BlockPos;)V
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents field ALLOW_BED Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents field ALLOW_NEARBY_MONSTERS Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents field ALLOW_RESETTING_TIME Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents field ALLOW_SETTING_SPAWN Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents field ALLOW_SLEEPING Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents field MODIFY_SLEEPING_DIRECTION Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents field MODIFY_WAKE_UP_POSITION Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents field SET_BED_OCCUPATION_STATE Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents field START_SLEEPING Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/EntitySleepEvents field STOP_SLEEPING Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/ServerLivingEntityEvents$AfterDamage afterDamage(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;FFZ)V
            net/fabricmc/fabric/api/entity/event/v1/ServerLivingEntityEvents$AfterDeath afterDeath(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;)V
            net/fabricmc/fabric/api/entity/event/v1/ServerLivingEntityEvents$AllowDamage allowDamage(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;F)Z
            net/fabricmc/fabric/api/entity/event/v1/ServerLivingEntityEvents$AllowDeath allowDeath(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/damagesource/DamageSource;F)Z
            net/fabricmc/fabric/api/entity/event/v1/ServerLivingEntityEvents$MobConversion onConversion(Lnet/minecraft/world/entity/Mob;Lnet/minecraft/world/entity/Mob;Lnet/minecraft/world/entity/ConversionParams;)V
            net/fabricmc/fabric/api/entity/event/v1/ServerLivingEntityEvents field AFTER_DAMAGE Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/ServerLivingEntityEvents field AFTER_DEATH Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/ServerLivingEntityEvents field ALLOW_DAMAGE Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/ServerLivingEntityEvents field ALLOW_DEATH Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/entity/event/v1/ServerLivingEntityEvents field MOB_CONVERSION Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/loot/v3/FabricLootPoolBuilder add(Ljava/util/Collection;)Lnet/minecraft/world/level/storage/loot/LootPool$Builder;
            net/fabricmc/fabric/api/loot/v3/FabricLootPoolBuilder add(Lnet/minecraft/world/level/storage/loot/entries/LootPoolEntryContainer;)Lnet/minecraft/world/level/storage/loot/LootPool$Builder;
            net/fabricmc/fabric/api/loot/v3/FabricLootPoolBuilder apply(Ljava/util/Collection;)Lnet/minecraft/world/level/storage/loot/LootPool$Builder;
            net/fabricmc/fabric/api/loot/v3/FabricLootPoolBuilder apply(Lnet/minecraft/world/level/storage/loot/functions/LootItemFunction;)Lnet/minecraft/world/level/storage/loot/LootPool$Builder;
            net/fabricmc/fabric/api/loot/v3/FabricLootPoolBuilder static copyOf(Lnet/minecraft/world/level/storage/loot/LootPool;)Lnet/minecraft/world/level/storage/loot/LootPool$Builder;
            net/fabricmc/fabric/api/loot/v3/FabricLootPoolBuilder when(Ljava/util/Collection;)Lnet/minecraft/world/level/storage/loot/LootPool$Builder;
            net/fabricmc/fabric/api/loot/v3/FabricLootPoolBuilder when(Lnet/minecraft/world/level/storage/loot/predicates/LootItemCondition;)Lnet/minecraft/world/level/storage/loot/LootPool$Builder;
            net/fabricmc/fabric/api/loot/v3/FabricLootTableBuilder apply(Ljava/util/Collection;)Lnet/minecraft/world/level/storage/loot/LootTable$Builder;
            net/fabricmc/fabric/api/loot/v3/FabricLootTableBuilder apply(Lnet/minecraft/world/level/storage/loot/functions/LootItemFunction;)Lnet/minecraft/world/level/storage/loot/LootTable$Builder;
            net/fabricmc/fabric/api/loot/v3/FabricLootTableBuilder modifyPools(Ljava/util/function/Consumer;)Lnet/minecraft/world/level/storage/loot/LootTable$Builder;
            net/fabricmc/fabric/api/loot/v3/FabricLootTableBuilder pool(Lnet/minecraft/world/level/storage/loot/LootPool;)Lnet/minecraft/world/level/storage/loot/LootTable$Builder;
            net/fabricmc/fabric/api/loot/v3/FabricLootTableBuilder pools(Ljava/util/Collection;)Lnet/minecraft/world/level/storage/loot/LootTable$Builder;
            net/fabricmc/fabric/api/loot/v3/FabricLootTableBuilder static copyOf(Lnet/minecraft/world/level/storage/loot/LootTable;)Lnet/minecraft/world/level/storage/loot/LootTable$Builder;
            net/fabricmc/fabric/api/loot/v3/LootTableEvents$Loaded onLootTablesLoaded(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/core/Registry;)V
            net/fabricmc/fabric/api/loot/v3/LootTableEvents$ModifyDrops modifyLootTableDrops(Lnet/minecraft/core/Holder;Lnet/minecraft/world/level/storage/loot/LootContext;Ljava/util/List;)V
            net/fabricmc/fabric/api/loot/v3/LootTableEvents$Modify modifyLootTable(Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/world/level/storage/loot/LootTable$Builder;Lnet/fabricmc/fabric/api/loot/v3/LootTableSource;Lnet/minecraft/core/HolderLookup$Provider;)V
            net/fabricmc/fabric/api/loot/v3/LootTableEvents$Replace replaceLootTable(Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/world/level/storage/loot/LootTable;Lnet/fabricmc/fabric/api/loot/v3/LootTableSource;Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/world/level/storage/loot/LootTable;
            net/fabricmc/fabric/api/loot/v3/LootTableEvents field ALL_LOADED Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/loot/v3/LootTableEvents field MODIFY_DROPS Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/loot/v3/LootTableEvents field MODIFY Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/loot/v3/LootTableEvents field REPLACE Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/loot/v3/LootTableSource field DATA_PACK Lnet/fabricmc/fabric/api/loot/v3/LootTableSource;
            net/fabricmc/fabric/api/loot/v3/LootTableSource field MOD Lnet/fabricmc/fabric/api/loot/v3/LootTableSource;
            net/fabricmc/fabric/api/loot/v3/LootTableSource field REPLACED Lnet/fabricmc/fabric/api/loot/v3/LootTableSource;
            net/fabricmc/fabric/api/loot/v3/LootTableSource field VANILLA Lnet/fabricmc/fabric/api/loot/v3/LootTableSource;
            net/fabricmc/fabric/api/loot/v3/LootTableSource isBuiltin()Z
            net/fabricmc/fabric/api/loot/v3/LootTableSource static valueOf(Ljava/lang/String;)Lnet/fabricmc/fabric/api/loot/v3/LootTableSource;
            net/fabricmc/fabric/api/loot/v3/LootTableSource static values()[Lnet/fabricmc/fabric/api/loot/v3/LootTableSource;
            net/fabricmc/fabric/api/networking/v1/EntityTrackingEvents$StartTracking onStartTracking(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/server/level/ServerPlayer;)V
            net/fabricmc/fabric/api/networking/v1/EntityTrackingEvents$StopTracking onStopTracking(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/server/level/ServerPlayer;)V
            net/fabricmc/fabric/api/networking/v1/EntityTrackingEvents field START_TRACKING Lnet/fabricmc/fabric/api/event/Event;
            net/fabricmc/fabric/api/networking/v1/EntityTrackingEvents field STOP_TRACKING Lnet/fabricmc/fabric/api/event/Event;
            """;

    private static Object made(Class<?> type) {
        return SelfTest.made(type);
    }

    /** An entity made without its constructor, in a server level made the same way (its fields as given). */
    private static <T extends Entity> T entity(Class<T> type) {
        @SuppressWarnings("unchecked")
        T e = (T) made(type);
        set(Entity.class, e, "level", made(ServerLevel.class));
        if (e instanceof LivingEntity) {
            set(LivingEntity.class, e, "activeEffects", new HashMap<>());
        }
        return e;
    }

    private static void set(Class<?> owner, Object o, String field, Object value) {
        try {
            java.lang.reflect.Field f = owner.getDeclaredField(field);
            f.setAccessible(true);
            f.set(o, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void living() {
        List<String> heard = new ArrayList<>();
        Zombie zombie = entity(Zombie.class);
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((e, s, a) -> {
            heard.add("first " + a);
            return a < 5;
        });
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((e, s, a) -> {
            heard.add("second " + a);
            return true;
        });
        boolean small = Quilting.allowDamage(zombie, null, 2f);
        boolean big = Quilting.allowDamage(zombie, null, 9f);
        check("ALLOW_DAMAGE: every listener asked until one says no, then none (Fabric's STOP_ON_FALSE): " + heard,
                small && !big && heard.equals(List.of("first 2.0", "second 2.0", "first 9.0")));
        heard.clear();
        // a player's own ALLOW_DEATH listeners are asked through the living entity's event, as Fabric's ServerPlayerEvents registers
        ServerPlayerEvents.ALLOW_DEATH.register((p, s, a) -> {
            heard.add("player " + a);
            return a != 7f;
        });
        ServerLivingEntityEvents.ALLOW_DEATH.register((e, s, a) -> {
            heard.add(e.getClass().getSimpleName() + " " + a);
            return a != 8f;
        });
        ServerPlayer player = (ServerPlayer) made(ServerPlayer.class);
        boolean playerDies = Selvage.dying(player, true, null, 7f);
        boolean zombieDies = Selvage.dying(zombie, true, null, 7f);
        boolean zombieKept = Selvage.dying(zombie, true, null, 8f);
        boolean notDying = Selvage.dying(zombie, false, null, 8f);
        check("ALLOW_DEATH: any living entity's death asked, a player's own listeners among them (ServerPlayerEvents listens): "
                        + heard,
                !playerDies && zombieDies && !zombieKept && !notDying && heard.contains("player 7.0") && !heard.contains("player 8.0")
                        && heard.contains("Zombie 7.0") && heard.contains("Zombie 8.0"));
        heard.clear();
        Zombie other = entity(Zombie.class);
        ConversionParams params = (ConversionParams) made(ConversionParams.class);
        ServerLivingEntityEvents.MOB_CONVERSION.register((from, to, p) -> heard.add((from == zombie) + " " + (to == other) + " " + (p == params)));
        Object converted = Quilting.converted(zombie, other, params);
        check("MOB_CONVERSION: told with the old mob, the new one and the conversion's parameters; the new one goes on",
                converted == other && heard.equals(List.of("true true true")));
        heard.clear();
        ServerLivingEntityEvents.AFTER_DEATH.register((e, s) -> heard.add("died " + (e == zombie)));
        Quilting.died(zombie, null);
        check("AFTER_DEATH: told", heard.equals(List.of("died true")));
    }

    private static void sleep() {
        List<String> heard = new ArrayList<>();
        Zombie zombie = entity(Zombie.class);
        BlockPos pos = new BlockPos(1, 2, 3);
        BlockState stone = Blocks.STONE.defaultBlockState();
        EntitySleepEvents.ALLOW_BED.register((e, p, st, vanilla) -> {
            heard.add("bed " + vanilla);
            return st == stone ? EventResult.ALLOW : EventResult.PASS;
        });
        Object asBed = Quilting.bedState(zombie, pos, stone);
        BlockState dirt = Blocks.DIRT.defaultBlockState();
        Object notBed = Quilting.bedState(zombie, pos, dirt);
        check("ALLOW_BED: a block a listener says is a bed is read as one (a red bed), one nobody does as it is: " + heard,
                asBed == Blocks.BED.red().defaultBlockState() && notBed == dirt && heard.equals(List.of("bed false", "bed false")));
        heard.clear();
        Player player = (Player) made(ServerPlayer.class);
        EntitySleepEvents.ALLOW_SLEEPING.register((p, at) -> {
            heard.add("sleep? " + at.getX());
            return at.getX() == 1 ? Player.BedSleepingProblem.NOT_SAFE : null;
        });
        Object stopped = Quilting.allowSleeping(player, pos);
        Object let = Quilting.allowSleeping(player, BlockPos.ZERO);
        check("ALLOW_SLEEPING: a listener's problem stops the player (Either.left), none lets the game go on",
                stopped instanceof Either<?, ?> e && e.left().orElse(null) == Player.BedSleepingProblem.NOT_SAFE && let == null
                        && heard.equals(List.of("sleep? 1", "sleep? 0")));
        heard.clear();
        EntitySleepEvents.ALLOW_RESETTING_TIME.register(p -> {
            heard.add("time");
            return false;
        });
        boolean notLong = Quilting.resettingTime(player, false);
        boolean kept = Quilting.resettingTime(player, true);
        check("ALLOW_RESETTING_TIME: asked only of a player asleep long enough; a no keeps the night",
                !notLong && !kept && heard.equals(List.of("time")));
        heard.clear();
        EntitySleepEvents.ALLOW_NEARBY_MONSTERS.register((p, at, vanilla) -> at.getX() == 1 ? EventResult.ALLOW : EventResult.PASS);
        check("ALLOW_NEARBY_MONSTERS: a listener's answer before the game's, the game's if all pass",
                Quilting.noMonsters(player, pos, false) && !Quilting.noMonsters(player, BlockPos.ZERO, false)
                        && Quilting.noMonsters(player, BlockPos.ZERO, true));
        EntitySleepEvents.MODIFY_SLEEPING_DIRECTION.register((e, at, d) -> d == null ? null : d.getClockWise());
        EntitySleepEvents.MODIFY_SLEEPING_DIRECTION.register((e, at, d) -> d == null ? null : d.getClockWise());
        check("MODIFY_SLEEPING_DIRECTION: each listener given the last one's (Fabric's CHAIN)",
                Quilting.sleepDirection(zombie, pos, Direction.NORTH) == Direction.SOUTH);
        BlockState bed = Blocks.BED.red().defaultBlockState();
        check("the server's sleeping direction: a bed's facing turned by the listeners; a block with none gives them null, and the player is stopped",
                Quilting.bedFacing(player, pos, bed, net.minecraft.world.level.block.BedBlock.FACING, () -> Direction.EAST) == Direction.WEST
                        && Quilting.bedFacing(player, pos, stone, net.minecraft.world.level.block.BedBlock.FACING, () -> {
                            throw new AssertionError("asked a block without a facing");
                        }) == null
                        && Quilting.noDirection() instanceof Either<?, ?> e && e.left().orElse(null) == Player.BedSleepingProblem.OTHER_PROBLEM);
        EntitySleepEvents.START_SLEEPING.register((e, at) -> heard.add("start " + at.getY()));
        Quilting.startedSleeping(zombie, pos, false);
        Quilting.startedSleeping(zombie, pos, true);
        check("START_SLEEPING: told only if the entity did start", heard.equals(List.of("start 2")));
    }

    private static void effects() {
        List<String> heard = new ArrayList<>();
        Zombie zombie = entity(Zombie.class);
        EffectEventContext none = Quilting.context();
        check("an effect's context outside any command: not from one, no name", !none.isFromCommand() && none.commandName() == null);
        LiteralCommandNode<Object> effect = com.mojang.brigadier.builder.LiteralArgumentBuilder.literal("effect").build();
        LiteralCommandNode<Object> give = com.mojang.brigadier.builder.LiteralArgumentBuilder.literal("give").build();
        String inside = Quilting.inCommand(effect, () -> {
            EffectEventContext c = Quilting.context();
            String nested = Quilting.inCommand(give, () -> Quilting.context().commandName());
            String notWord = Quilting.inCommand(com.mojang.brigadier.builder.RequiredArgumentBuilder.argument("x",
                    com.mojang.brigadier.arguments.IntegerArgumentType.integer()).build(), () -> Quilting.context().commandName());
            return c.isFromCommand() + " " + c.commandName() + " " + nested + " " + notWord + " " + Quilting.context().commandName();
        });
        check("an effect's context in a command: its first word, the innermost command's, gone when it's done: " + inside,
                inside.equals("true effect give effect effect") && Quilting.context() == none);
        boolean[] threw = {false};
        try {
            Quilting.inCommand(effect, () -> {
                throw new IllegalStateException("boom");
            });
        } catch (IllegalStateException e) {
            threw[0] = true;
        }
        check("an effect's context: gone even when the command throws", threw[0] && Quilting.context() == none);
        // an effect that hears for itself (FabricMobEffect), as ServerMobEffectEvents' own listeners tell it, first
        class Heard extends MobEffect implements FabricMobEffect {
            Heard() {
                super(MobEffectCategory.BENEFICIAL, 0);
            }

            @Override
            public void onEffectAdded(MobEffectInstance instance, LivingEntity entity) {
                heard.add("effect added");
            }

            @Override
            public void onEffectStarted(MobEffectInstance instance, LivingEntity entity) {
                heard.add("effect started");
            }

            @Override
            public void onEffectRemoved(MobEffectInstance instance, LivingEntity entity) {
                heard.add("effect removed");
            }
        }
        Holder<MobEffect> holder = Holder.direct(new Heard());
        MobEffectInstance instance = new MobEffectInstance(holder, 100);
        ServerMobEffectEvents.ALLOW_ADD.register((i, e, c) -> {
            heard.add("allow add " + c.isFromCommand());
            return i.getDuration() != 7;
        });
        ServerMobEffectEvents.BEFORE_ADD.register((i, e, c) -> heard.add("before add"));
        ServerMobEffectEvents.AFTER_ADD.register((i, e, c) -> heard.add("after add " + c.commandName()));
        boolean added = Quilting.canBeAffected(zombie, instance, () -> {
            heard.add("game asked");
            return true;
        });
        boolean refused = Quilting.canBeAffected(zombie, new MobEffectInstance(holder, 7), () -> {
            heard.add("game asked");
            return true;
        });
        check("ALLOW_ADD: the listeners first, then the game; a no keeps the effect off, the game not asked: " + heard,
                added && !refused && heard.equals(List.of("allow add false", "game asked", "allow add false")));
        heard.clear();
        Quilting.beforeAdd(zombie, instance);
        Quilting.inCommand(effect, () -> {
            Quilting.afterAdd(zombie, instance);
            return null;
        });
        check("BEFORE_ADD, AFTER_ADD: the effect hears first (FabricMobEffect's onEffectAdded, onEffectStarted), then the listeners, with the command: "
                + heard, heard.equals(List.of("effect added", "before add", "effect started", "after add effect")));
        heard.clear();
        @SuppressWarnings("unchecked")
        Map<Holder<MobEffect>, MobEffectInstance> active = (Map<Holder<MobEffect>, MobEffectInstance>) field(LivingEntity.class, zombie, "activeEffects");
        ServerMobEffectEvents.ALLOW_EARLY_REMOVE.register((i, e, c) -> {
            heard.add("allow remove " + i.getDuration());
            return i.getDuration() != 9;
        });
        ServerMobEffectEvents.BEFORE_REMOVE.register((i, e, c) -> heard.add("before remove " + i.getDuration()));
        ServerMobEffectEvents.AFTER_REMOVE.register((i, e, c) -> heard.add("after remove " + i.getDuration()));
        boolean absent = Quilting.removeEffect(zombie, holder, () -> {
            heard.add("game removes");
            return false;
        });
        check("removeEffect of an effect the entity hasn't: the game's alone, nobody asked", !absent && heard.equals(List.of("game removes")));
        heard.clear();
        active.put(holder, instance);
        boolean removed = Quilting.removeEffect(zombie, holder, () -> {
            heard.add("game removes");
            return true;
        });
        active.put(holder, new MobEffectInstance(holder, 9));
        boolean kept = Quilting.removeEffect(zombie, holder, () -> {
            heard.add("game removes");
            return true;
        });
        check("ALLOW_EARLY_REMOVE, BEFORE_REMOVE: asked first; a no keeps the effect, the game not asked; else the effect and the listeners told, then the game: "
                        + heard,
                removed && !kept && heard.equals(List.of("allow remove 100", "effect removed", "before remove 100", "game removes", "allow remove 9")));
        heard.clear();
        Holder<MobEffect> second = Holder.direct(new Heard());
        active.clear();
        active.put(holder, new MobEffectInstance(holder, 9));
        active.put(second, new MobEffectInstance(second, 4));
        Quilting.removeAll(zombie, active, active::clear);
        check("removeAllEffects: each told it's going (the effect itself first), all cleared, the one a listener keeps put back",
                active.size() == 1 && active.get(holder) != null && active.get(holder).getDuration() == 9
                        && heard.size() == 6 && heard.get(0).equals("effect removed") && heard.get(2).equals("effect removed")
                        && java.util.Set.of(heard.get(1), heard.get(3)).equals(java.util.Set.of("before remove 9", "before remove 4"))
                        && java.util.Set.of(heard.get(4), heard.get(5)).equals(java.util.Set.of("allow remove 9", "allow remove 4")));
        heard.clear();
        Quilting.afterRemove(zombie, List.of(new MobEffectInstance(holder, 3), new MobEffectInstance(second, 5)));
        check("AFTER_REMOVE: each effect gone told", heard.equals(List.of("after remove 3", "after remove 5")));
        heard.clear();
        set(ServerLevel.class.getSuperclass(), field(Entity.class, zombie, "level"), "isClientSide", true);
        boolean client = Quilting.canBeAffected(zombie, new MobEffectInstance(holder, 7), () -> true);
        Quilting.beforeAdd(zombie, instance);
        Quilting.afterRemove(zombie, List.of(instance));
        check("a client's entity: nothing asked nor told, the game's say", client && heard.isEmpty());
    }

    private static Object field(Class<?> owner, Object o, String name) {
        try {
            java.lang.reflect.Field f = owner.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(o);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void tracking() {
        List<String> heard = new ArrayList<>();
        Zombie zombie = entity(Zombie.class);
        ServerEntity se = (ServerEntity) made(ServerEntity.class);
        set(ServerEntity.class, se, "entity", zombie);
        ServerPlayer player = (ServerPlayer) made(ServerPlayer.class);
        EntityTrackingEvents.START_TRACKING.register((e, p) -> heard.add("start " + (e == zombie) + " " + (p == player)));
        EntityTrackingEvents.STOP_TRACKING.register((e, p) -> heard.add("stop " + (e == zombie) + " " + (p == player)));
        Quilting.startTracking(se, player);
        Quilting.stopTracking(se, player);
        check("START_TRACKING, STOP_TRACKING: told with the tracked entity and the player", heard.equals(List.of("start true true", "stop true true")));
    }

    private static void loot() {
        List<String> heard = new ArrayList<>();
        check("LootTableSource: built in but for a data pack's", LootTableSource.VANILLA.isBuiltin() && LootTableSource.MOD.isBuiltin()
                && !LootTableSource.DATA_PACK.isBuiltin() && LootTableSource.REPLACED.isBuiltin());
        LootTable.Builder b = LootTable.lootTable();
        LootPool pool = LootPool.lootPool().add(EmptyLootItem.emptyItem()).when(LootItemRandomChanceCondition.randomChance(0.5f)).build();
        Sachets.pools(b).add(pool);
        b.setRandomSequence(Identifier.fromNamespaceAndPath("selftest", "sequence"));
        LootTable table = b.build();
        LootTable.Builder copy = FabricLootTableBuilder.copyOf(table);
        LootTable again = copy.build();
        check("FabricLootTableBuilder.copyOf: the table's parameter set, pools and random sequence",
                Sachets.pools(again).equals(List.of(pool)) && again.getParamSet() == table.getParamSet()
                        && Sachets.randomSequence(again).equals(Sachets.randomSequence(table)) && Sachets.modifier(again).isEmpty());
        LootPool poolAgain = FabricLootPoolBuilder.copyOf(pool).build();
        check("FabricLootPoolBuilder.copyOf: the pool's rolls, bonus rolls, entries and condition",
                Sachets.rolls(poolAgain) == Sachets.rolls(pool) && Sachets.bonusRolls(poolAgain) == Sachets.bonusRolls(pool)
                        && Sachets.entries(poolAgain).equals(Sachets.entries(pool)) && Sachets.condition(poolAgain).isPresent()
                        && Sachets.condition(poolAgain).get().value() == Sachets.condition(pool).get().value());
        Sachets.repool(copy, List.of(poolAgain, pool));
        check("a loot table builder's pools replaced (what modifyPools does)", Sachets.pools(copy.build()).equals(List.of(poolAgain, pool)));
        ResourceKey<LootTable> chest = ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("selftest", "chest"));
        ResourceKey<LootTable> other = ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath("selftest", "other"));
        LootTable replacement = LootTable.lootTable().build();
        LootTableEvents.REPLACE.register((key, original, source, registries) -> {
            heard.add("replace " + key.identifier().getPath() + " " + source);
            return key == chest ? replacement : null;
        });
        LootTableEvents.MODIFY.register((key, builder, source, registries) -> {
            heard.add("modify " + key.identifier().getPath() + " " + source);
            Sachets.pools(builder).add(pool);
        });
        LootTable replaced = Sachets.modify(chest, table, LootTableSource.VANILLA, null);
        LootTable changed = Sachets.modify(other, table, LootTableSource.DATA_PACK, null);
        check("REPLACE, MODIFY: the replaced table changed, told as REPLACED; one nobody replaces changed as it came: " + heard,
                heard.equals(List.of("replace chest VANILLA", "modify chest REPLACED", "replace other DATA_PACK", "modify other DATA_PACK"))
                        && Sachets.pools(replaced).equals(List.of(pool)) && Sachets.pools(changed).equals(List.of(pool, pool))
                        && replaced != replacement && changed != table);
    }

    private static List<String> calls(byte[] bytes, String method) {
        int paren = method.indexOf('(');
        String name = paren < 0 ? method : method.substring(0, paren);
        String desc = paren < 0 ? null : method.substring(paren);
        java.lang.classfile.ClassModel cm = ClassFile.of().parse(bytes);
        for (java.lang.classfile.MethodModel m : cm.methods()) {
            if (m.methodName().equalsString(name) && (desc == null || m.methodType().equalsString(desc))) {
                String dispatch = "io/github/hronosin/miracle/rgct/HookDispatch";
                List<String> out = new ArrayList<>();
                for (var e : m.code().orElseThrow()) {
                    if (e instanceof java.lang.classfile.instruction.InvokeInstruction i) {
                        String owner = i.owner().asInternalName();
                        if (owner.equals(dispatch)) {
                            out.add("HOOK");
                        } else {
                            out.add(owner.substring(owner.lastIndexOf('/') + 1) + "." + i.name().stringValue());
                        }
                    } else if (e instanceof java.lang.classfile.instruction.InvokeDynamicInstruction i
                            && i.bootstrapMethod().owner().descriptorString().equals("L" + dispatch + ";")) {
                        out.add(i.bootstrapMethod().methodName().equals("bootstrapWrap") ? "WRAPPED" : "HOOK");
                    } else if (e instanceof java.lang.classfile.instruction.ReturnInstruction) {
                        out.add("return");
                    }
                }
                return out;
            }
        }
        return List.of();
    }

    /** A jar whose one class names what's given (classes, and fields as Owner.NAME), for Embroidery's pattern. */
    private static Path naming(List<String> names) throws IOException {
        byte[] cls = ClassFile.of().build(ClassDesc.of("selftest.Names"), cb -> cb.withMethodBody("names", MethodTypeDesc.of(ConstantDescs.CD_void),
                ClassFile.ACC_STATIC, code -> {
                    for (String n : names) {
                        int dot = n.indexOf('.');
                        if (dot < 0) {
                            code.ldc(ClassDesc.ofInternalName(n)).pop();
                        } else {
                            code.getstatic(ClassDesc.ofInternalName(n.substring(0, dot)), n.substring(dot + 1), ConstantDescs.CD_Object).pop();
                        }
                    }
                    code.return_();
                }));
        Path jar = Files.createTempFile("embroidery-pattern", ".jar");
        jar.toFile().deleteOnExit();
        try (OutputStream out = Files.newOutputStream(jar); ZipOutputStream z = new ZipOutputStream(out)) {
            z.putNextEntry(new ZipEntry("selftest/Names.class"));
            z.write(cls);
            z.closeEntry();
        }
        return jar;
    }

    /**
     * Where the hooks land in the game's code: RGCT weaves the game's classes as in a game, with
     * Embroidery's hooks as baked for this game, for a mod naming every event here.
     */
    private static void woven() throws IOException {
        String ev = "net/fabricmc/fabric/api/entity/event/v1/";
        List<String> names = new ArrayList<>();
        for (String f : List.of("ALLOW_DAMAGE", "AFTER_DAMAGE", "ALLOW_DEATH", "AFTER_DEATH", "MOB_CONVERSION")) {
            names.add(ev + "ServerLivingEntityEvents." + f);
        }
        for (String f : List.of("ALLOW_SLEEPING", "START_SLEEPING", "STOP_SLEEPING", "ALLOW_BED", "ALLOW_NEARBY_MONSTERS", "ALLOW_RESETTING_TIME",
                "MODIFY_SLEEPING_DIRECTION", "ALLOW_SETTING_SPAWN", "SET_BED_OCCUPATION_STATE", "MODIFY_WAKE_UP_POSITION")) {
            names.add(ev + "EntitySleepEvents." + f);
        }
        names.add(ev + "effect/ServerMobEffectEvents.ALLOW_ADD");
        names.add("net/fabricmc/fabric/api/networking/v1/EntityTrackingEvents.START_TRACKING");
        names.add("net/fabricmc/fabric/api/networking/v1/EntityTrackingEvents.STOP_TRACKING");
        for (String f : List.of("REPLACE", "MODIFY", "ALL_LOADED", "MODIFY_DROPS")) {
            names.add("net/fabricmc/fabric/api/loot/v3/LootTableEvents." + f);
        }
        ClassLoader game = LivingEntity.class.getClassLoader();
        String version = SelfTest.gameVersion();
        ClassLoader baked = new SelfTest.Baked(SelfTest.class.getClassLoader(), "META-INF/miracle/baked/" + version + "/");
        io.github.hronosin.miracle.rgct.TransformRegistry registry = new io.github.hronosin.miracle.rgct.TransformRegistry();
        List<String> done = new ArrayList<>();
        try {
            Class<?> pattern = Class.forName(Pattern.class.getName(), true, baked);
            java.lang.reflect.Method of = pattern.getDeclaredMethod("of", List.class);
            of.setAccessible(true);
            Object p = of.invoke(null, List.of(naming(names)));
            Class<?> stitches = Class.forName(Stitches.class.getName(), true, baked);
            for (String m : List.of("quilting", "sachets")) {
                java.lang.reflect.Method hooks = stitches.getDeclaredMethod(m, io.github.hronosin.miracle.rgct.Rgct.class, pattern, List.class);
                hooks.setAccessible(true);
                hooks.invoke(null, registry.viewFor("miracle-embroidery"), p, done);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        String at = "Minecraft " + version + ", ";
        check(at + "a mod naming them all: " + done, done.equals(List.of("living entities hurt, dying, converted", "sleep", "mob effects",
                "entity tracking", "loot tables loaded", "loot tables replaced, changed", "loot drops")));
        java.util.function.BiFunction<String, String, List<String>> shape = (cm, anchors) -> {
            int sp = cm.indexOf(' ');
            String c = cm.substring(0, sp);
            List<String> out = new ArrayList<>();
            try {
                byte[] b = registry.transform(c.replace('/', '.'), SelfTest.gameBytes(game, c), game);
                for (String call : calls(b == null ? SelfTest.gameBytes(game, c) : b, cm.substring(sp + 1))) {
                    if (call.equals("HOOK") || call.equals("WRAPPED") || call.equals("return")) {
                        out.add(call);
                    } else {
                        for (String a : anchors.isEmpty() ? new String[0] : anchors.split(",")) {
                            if (call.equals(a)) {
                                out.add(a);
                            }
                        }
                    }
                }
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            return out;
        };
        String le = "net/minecraft/world/entity/LivingEntity ";
        String sp = "net/minecraft/server/level/ServerPlayer ";
        SHAPES.forEach((what, where) -> {
            List<String> got = shape.apply(where[0], where[1]);
            check(at + what + ": " + got, String.valueOf(got).equals(where[2]));
        });
    }

    /** What's checked of the woven code: what it says; the class and method; the calls kept; what's expected. */
    private static final Map<String, String[]> SHAPES = new java.util.LinkedHashMap<>();

    static {
        SHAPES.put("hurtServer: the damage asked right before isSleeping() (a no returns false there), each return hooked for after the damage (told at the last, as Fabric's TAIL)", new String[]{"net/minecraft/world/entity/LivingEntity hurtServer",
                "LivingEntity.isSleeping,LivingEntity.isDeadOrDying", "[HOOK, return, LivingEntity.isDeadOrDying, HOOK, return, HOOK, return, HOOK, return, LivingEntity.isSleeping, HOOK, return, LivingEntity.isDeadOrDying, HOOK, return]"});
        SHAPES.put("LivingEntity.die: the death told right before the level hears of it (Fabric's LivingEntityMixin)", new String[]{"net/minecraft/world/entity/LivingEntity die",
                "Level.broadcastEntityEvent", "[return, HOOK, return, Level.broadcastEntityEvent, return]"});
        SHAPES.put("ServerPlayer.die: the death told at its end (Fabric's ServerPlayerMixin TAIL)", new String[]{"net/minecraft/server/level/ServerPlayer die",
                "ServerPlayer.getKillCredit", "[ServerPlayer.getKillCredit, HOOK, return]"});
        SHAPES.put("Mob.convertTo: the new mob changed on its way into the level (Fabric's MobMixin)", new String[]{"net/minecraft/world/entity/Mob convertTo(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/entity/ConversionParams;Lnet/minecraft/world/entity/EntitySpawnReason;Lnet/minecraft/world/entity/ConversionParams$AfterConversion;)Lnet/minecraft/world/entity/Mob;",
                "ServerLevel.addFreshEntity", "[return, return, WRAPPED, return]"});
        SHAPES.put("startSleeping: the bed's block read the listeners' way, its occupied state set theirs, the start told at each return", new String[]{"net/minecraft/world/entity/LivingEntity startSleeping",
                "Level.getBlockState,Level.setBlockAndUpdate", "[WRAPPED, HOOK, return, HOOK, return, WRAPPED, HOOK, return]"});
        SHAPES.put("stopSleeping: waking up told first thing", new String[]{"net/minecraft/world/entity/LivingEntity stopSleeping",
                "LivingEntity.clearSleepingPos", "[HOOK, return, LivingEntity.clearSleepingPos, return]"});
        SHAPES.put("checkBedExists: the listeners' say at its return", new String[]{"net/minecraft/world/entity/LivingEntity checkBedExists",
                "", "[HOOK, return]"});
        SHAPES.put("waking up (stopSleeping's lambda): the bed's block read, its occupied state set and the stand-up position found the listeners' way", new String[]{"net/minecraft/world/entity/LivingEntity lambda$stopSleeping$0",
                "Level.getBlockState,Level.setBlockAndUpdate,AbstractBedBlock.findStandUpPosition", "[WRAPPED, WRAPPED, WRAPPED, return]"});
        SHAPES.put("getBedOrientation: the bed's facing turned by the listeners", new String[]{"net/minecraft/world/entity/LivingEntity getBedOrientation",
                "BedBlock.getBedOrientation", "[WRAPPED, return]"});
        SHAPES.put("Player.startSleepInBed: the listeners asked first thing (Fabric's PlayerMixin)", new String[]{"net/minecraft/world/entity/player/Player startSleepInBed",
                "", "[HOOK, return, return, return]"});
        SHAPES.put("isSleepingLongEnough: the listeners' say at its return", new String[]{"net/minecraft/world/entity/player/Player isSleepingLongEnough",
                "Player.isSleeping", "[Player.isSleeping, HOOK, return]"});
        SHAPES.put("ServerPlayer.startSleepInBed: the facing the listeners', none stopping the player before anything else; the monsters nearby and the spawn point theirs", new String[]{"net/minecraft/server/level/ServerPlayer startSleepInBed",
                "BlockState.getValue,ServerPlayer.isSleeping,List.isEmpty,ServerPlayer.setRespawnPosition,Player.startSleepInBed", "[WRAPPED, HOOK, return, ServerPlayer.isSleeping, return, return, return, WRAPPED, return, WRAPPED, return, Player.startSleepInBed, return]"});
        SHAPES.put("canBeAffected: wrapped whole (Fabric's @WrapMethod)", new String[]{"net/minecraft/world/entity/LivingEntity canBeAffected",
                "", "[WRAPPED, return]"});
        SHAPES.put("addEffect: before the effect is added, once the entity can have it", new String[]{"net/minecraft/world/entity/LivingEntity addEffect(Lnet/minecraft/world/effect/MobEffectInstance;Lnet/minecraft/world/entity/Entity;)Z",
                "LivingEntity.canBeAffected,Map.get,LivingEntity.onEffectAdded", "[LivingEntity.canBeAffected, return, HOOK, return, Map.get, LivingEntity.onEffectAdded, return]"});
        SHAPES.put("forceAddEffect: before the effect is added, right after canBeAffected (Fabric's shift AFTER)", new String[]{"net/minecraft/world/entity/LivingEntity forceAddEffect",
                "LivingEntity.canBeAffected,Map.put", "[LivingEntity.canBeAffected, HOOK, return, return, Map.put, return]"});
        SHAPES.put("onEffectAdded: after the effect is added, at its return", new String[]{"net/minecraft/world/entity/LivingEntity onEffectAdded",
                "LivingEntity.sendEffectToPassengers", "[LivingEntity.sendEffectToPassengers, HOOK, return]"});
        SHAPES.put("removeEffect: wrapped whole (Fabric's @WrapMethod)", new String[]{"net/minecraft/world/entity/LivingEntity removeEffect",
                "", "[WRAPPED, return]"});
        SHAPES.put("tickEffects: an effect run out told before the iterator lets it go", new String[]{"net/minecraft/world/entity/LivingEntity tickEffects",
                "Iterator.remove,LivingEntity.onEffectsRemoved", "[HOOK, return, Iterator.remove, LivingEntity.onEffectsRemoved, return]"});
        SHAPES.put("removeAllEffects: the effects' clearing wrapped", new String[]{"net/minecraft/world/entity/LivingEntity removeAllEffects",
                "Map.clear,LivingEntity.onEffectsRemoved", "[return, return, WRAPPED, LivingEntity.onEffectsRemoved, return]"});
        SHAPES.put("onEffectsRemoved: each effect gone told at its returns", new String[]{"net/minecraft/world/entity/LivingEntity onEffectsRemoved",
                "LivingEntity.refreshDirtyAttributes", "[HOOK, return, LivingEntity.refreshDirtyAttributes, HOOK, return]"});
        SHAPES.put("CommandQueueEntry.execute: wrapped whole, for the command's name", new String[]{"net/minecraft/commands/execution/CommandQueueEntry execute",
                "", "[WRAPPED, return]"});
        SHAPES.put("brigadier's ContextChain.runExecutable: wrapped whole, for the command's name", new String[]{"com/mojang/brigadier/context/ContextChain runExecutable",
                "", "[WRAPPED, return]"});
        SHAPES.put("ServerEntity.addPairing: the tracking's start told at its end, the spawn packet sent", new String[]{"net/minecraft/server/level/ServerEntity addPairing",
                "ServerEntity.sendPairingData", "[ServerEntity.sendPairingData, HOOK, return]"});
        SHAPES.put("ServerEntity.removePairing: the tracking's end told first thing", new String[]{"net/minecraft/server/level/ServerEntity removePairing",
                "Entity.stopSeenByPlayer", "[HOOK, return, Entity.stopSeenByPlayer, return]"});
        SHAPES.put("ReloadableServerRegistries.reload: the reloadable registries' loading wrapped (Fabric's ReloadableServerRegistriesMixin)", new String[]{"net/minecraft/server/ReloadableServerRegistries reload",
                "RegistryDataLoader.load,CompletableFuture.thenApplyAsync", "[WRAPPED, CompletableFuture.thenApplyAsync, return]"});
        SHAPES.put("a registry entry read from a resource: the read wrapped (Fabric's ResourceManagerRegistryLoadTaskMixin)", new String[]{"net/minecraft/resources/ResourceManagerRegistryLoadTask lambda$load$2",
                "RegistryLoadTask$PendingRegistration.loadFromResource", "[WRAPPED, return]"});
        SHAPES.put("LootTable.getRandomItemsRaw: wrapped whole (Fabric's LootTableMixin @WrapMethod)", new String[]{"net/minecraft/world/level/storage/loot/LootTable getRandomItemsRaw(Lnet/minecraft/world/level/storage/loot/LootContext;Ljava/util/function/Consumer;)V",
                "", "[WRAPPED, return]"});
    }
}
