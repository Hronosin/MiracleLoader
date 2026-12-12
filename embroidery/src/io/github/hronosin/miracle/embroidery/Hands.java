package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayDeque;

/** Players' hands on blocks: hitting one (AttackBlockCallback), breaking one (PlayerBlockBreakEvents). */
final class Hands {

    /** A break under way: what was there before, for AFTER. Breaks can nest (a mod breaking more in a listener). */
    private record Breaking(Object mode, BlockPos pos, BlockState state, BlockEntity blockEntity) {
    }

    private static final ThreadLocal<ArrayDeque<Breaking>> BREAKING = ThreadLocal.withInitial(ArrayDeque::new);

    private Hands() {
    }

    /** ServerPlayerGameMode.handleBlockBreakAction, at its head: non-null to stop the hit there. */
    static boolean attackOnServer(Object mode, Object action, Object pos, Object direction) {
        if (action != ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK) {
            return false;
        }
        ServerPlayer player = Reach.player(mode);
        ServerLevel level = Reach.level(mode);
        InteractionResult r = AttackBlockCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND,
                (BlockPos) pos, (Direction) direction);
        if (r == InteractionResult.PASS) {
            return false;
        }
        player.connection.send(new ClientboundBlockUpdatePacket(level, (BlockPos) pos));     // the client thinks it's breaking
        return true;
    }

    /** MultiPlayerGameMode.startDestroyBlock, at its head: null to go on, else what it returns. */
    static Boolean attackOnClient(Object pos, Object direction) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return null;
        }
        InteractionResult r = AttackBlockCallback.EVENT.invoker().interact(mc.player, mc.level, InteractionHand.MAIN_HAND,
                (BlockPos) pos, (Direction) direction);
        return r == InteractionResult.PASS ? null : r == InteractionResult.SUCCESS;
    }

    /** ServerPlayerGameMode.destroyBlock, at its head: false to keep the block. */
    static boolean beforeBreak(Object mode, Object pos) {
        ServerPlayer player = Reach.player(mode);
        ServerLevel level = Reach.level(mode);
        BlockPos p = (BlockPos) pos;
        BlockState state = level.getBlockState(p);
        BlockEntity be = level.getBlockEntity(p);
        if (!PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, p, state, be)) {
            PlayerBlockBreakEvents.CANCELED.invoker().onBlockBreakCanceled(level, player, p, state, be);
            if (be != null) {
                var update = be.getUpdatePacket();
                if (update != null) {
                    player.connection.send(update);
                }
            }
            return false;
        }
        BREAKING.get().push(new Breaking(mode, p, state, be));
        return true;
    }

    /** ServerPlayerGameMode.destroyBlock, at its return. */
    static void afterBreak(Object mode, Object pos, Object broke) {
        ArrayDeque<Breaking> d = BREAKING.get();
        Breaking b = null;
        while (!d.isEmpty()) {
            Breaking top = d.pop();
            if (top.mode() == mode && top.pos().equals(pos)) {
                b = top;
                break;
            }
        }
        if (b != null && Boolean.TRUE.equals(broke)) {
            PlayerBlockBreakEvents.AFTER.invoker().afterBlockBreak(Reach.level(mode), Reach.player(mode), b.pos(), b.state(), b.blockEntity());
        }
    }

    /** ServerPlayerGameMode keeps its player and level protected. */
    private static final class Reach {
        static final VarHandle PLAYER;
        static final VarHandle LEVEL;

        static {
            try {
                MethodHandles.Lookup l = MethodHandles.privateLookupIn(ServerPlayerGameMode.class, MethodHandles.lookup());
                PLAYER = l.findVarHandle(ServerPlayerGameMode.class, "player", ServerPlayer.class);
                LEVEL = l.findVarHandle(ServerPlayerGameMode.class, "level", ServerLevel.class);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        static ServerPlayer player(Object mode) {
            return (ServerPlayer) PLAYER.get(mode);
        }

        static ServerLevel level(Object mode) {
            return (ServerLevel) LEVEL.get(mode);
        }
    }
}
