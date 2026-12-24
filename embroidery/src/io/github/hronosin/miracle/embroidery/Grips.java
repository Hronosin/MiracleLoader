package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.block.BlockAttackInteractionAware;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.client.player.ClientHotbarScrollEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.BlockEvents;
import net.fabricmc.fabric.api.event.player.ItemEvents;
import net.fabricmc.fabric.api.event.player.PlayerPickItemEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.multiplayer.prediction.PredictiveAction;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromBlockPacket;
import net.minecraft.network.protocol.game.ServerboundPickItemFromEntityPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;

/**
 * Players' hands on the world, as Fabric's interaction events hear them: using blocks, items and
 * entities, hitting entities, picking (the middle click), and the fake player's refusals. What the
 * client alone does is in {@link Client}, so a dedicated server never loads it.
 */
public final class Grips {

    private Grips() {
    }

    /** AttackBlockCallback's first listener, Fabric's own: the block (its state first) that wants to hear the hit. */
    public static Event<AttackBlockCallback> aware(Event<AttackBlockCallback> event) {
        event.register((player, level, hand, pos, direction) -> {
            BlockState state = level.getBlockState(pos);
            if (state instanceof BlockAttackInteractionAware aware) {
                if (aware.onAttackInteraction(state, level, pos, player, hand, direction)) {
                    return InteractionResult.FAIL;
                }
            } else if (state.getBlock() instanceof BlockAttackInteractionAware aware
                    && aware.onAttackInteraction(state, level, pos, player, hand, direction)) {
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });
        return event;
    }

    /**
     * PlayerBlockBreakEvents.CANCELED's first listener, Fabric's own: the client may have broken
     * more than the one block (both halves of a door): the blocks around are sent back too.
     */
    public static void sendBackAround(Level level, Player player, BlockPos pos, BlockState state, BlockEntity blockEntity) {
        BlockPos corner = pos.offset(-1, -1, -1);
        for (int x = 0; x < 3; x++) {
            for (int y = 0; y < 3; y++) {
                for (int z = 0; z < 3; z++) {
                    ((ServerPlayer) player).connection.send(new ClientboundBlockUpdatePacket(level, corner.offset(x, y, z)));
                }
            }
        }
    }

    /** ServerPlayerGameMode.useItemOn, at its head: what it returns instead, or null to go on. */
    static InteractionResult useBlock(Object player, Object level, Object hand, Object hit) {
        InteractionResult r = UseBlockCallback.EVENT.invoker().interact((Player) player, (Level) level, (InteractionHand) hand, (BlockHitResult) hit);
        return r == InteractionResult.PASS ? null : r;
    }

    /** ServerPlayerGameMode.useItem, at its head: what it returns instead, or null to go on. */
    static InteractionResult useItem(Object player, Object level, Object hand) {
        InteractionResult r = UseItemCallback.EVENT.invoker().interact((Player) player, (Level) level, (InteractionHand) hand);
        return r == InteractionResult.PASS ? null : r;
    }

    /** BlockStateBase.useItemOn, at its head: what the block answers instead, or null for its own. */
    static InteractionResult blockUsedWith(Object state, Object stack, Object level, Object player, Object hand, Object hit) {
        BlockHitResult h = (BlockHitResult) hit;
        return BlockEvents.USE_ITEM_ON.invoker().useItemOn((ItemStack) stack, (BlockState) state, (Level) level, h.getBlockPos(),
                (Player) player, (InteractionHand) hand, h);
    }

    /** BlockStateBase.useWithoutItem, at its head: what the block answers instead, or null for its own. */
    static InteractionResult blockUsed(Object state, Object level, Object player, Object hit) {
        BlockHitResult h = (BlockHitResult) hit;
        return BlockEvents.USE_WITHOUT_ITEM.invoker().useWithoutItem((BlockState) state, (Level) level, h.getBlockPos(), (Player) player, h);
    }

    /** ItemStack.use, in place of its call to Item.use: a listener's answer, else null for the item's own. */
    static InteractionResult itemUsed(Object level, Object player, Object hand) {
        return ItemEvents.USE.invoker().use((Level) level, (Player) player, (InteractionHand) hand);
    }

    /** ItemStack.useOn, in place of its call to Item.useOn: a listener's answer, else null for the item's own. */
    static InteractionResult itemUsedOn(Object context) {
        return ItemEvents.USE_ON.invoker().useOn((net.minecraft.world.item.context.UseOnContext) context);
    }

    /** Player.attack, at its head: true to stop the attack (a server player's only; the client's is asked before it's sent). */
    static boolean attackOnServer(Object player, Object target) {
        if (!(player instanceof ServerPlayer p)) {
            return false;
        }
        return AttackEntityCallback.EVENT.invoker().interact(p, p.level(), InteractionHand.MAIN_HAND, (Entity) target, null)
                != InteractionResult.PASS;
    }

    /**
     * ServerGamePacketListenerImpl.handleInteract, where it takes the item in hand (the entity
     * found, in reach and inside the border): true to stop the use there.
     */
    static boolean useEntityOnServer(Object listener, Object packet, Object target) {
        ServerPlayer player = ((ServerGamePacketListenerImpl) listener).player;
        ServerboundInteractPacket p = (ServerboundInteractPacket) packet;
        Entity entity = (Entity) target;
        EntityHitResult hit = new EntityHitResult(entity, p.location().add(entity.getX(), entity.getY(), entity.getZ()));
        return UseEntityCallback.EVENT.invoker().interact(player, player.level(), p.hand(), entity, hit) != InteractionResult.PASS;
    }

    /**
     * ServerGamePacketListenerImpl.handlePickItemFromBlock, in place of its call to
     * BlockState.getCloneItemStack: a listener's stack is picked here (and the game's pick, given
     * nothing, stops); else the game's own.
     */
    static ItemStack pickBlock(Object listener, Object packet, Object state, java.util.function.Supplier<Object> own) {
        ServerGamePacketListenerImpl l = (ServerGamePacketListenerImpl) listener;
        ServerboundPickItemFromBlockPacket p = (ServerboundPickItemFromBlockPacket) packet;
        ItemStack s = PlayerPickItemEvents.BLOCK.invoker().onPickItemFromBlock(l.player, p.pos(), (BlockState) state, p.includeData());
        return picked(l, s, own);
    }

    /** handlePickItemFromEntity, in place of its call to Entity.getPickResult: as {@link #pickBlock}. */
    static ItemStack pickEntity(Object listener, Object packet, Object entity, java.util.function.Supplier<Object> own) {
        ServerGamePacketListenerImpl l = (ServerGamePacketListenerImpl) listener;
        ServerboundPickItemFromEntityPacket p = (ServerboundPickItemFromEntityPacket) packet;
        ItemStack s = PlayerPickItemEvents.ENTITY.invoker().onPickItemFromEntity(l.player, (Entity) entity, p.includeData());
        return picked(l, s, own);
    }

    private static ItemStack picked(ServerGamePacketListenerImpl l, ItemStack s, java.util.function.Supplier<Object> own) {
        if (s == null) {
            return (ItemStack) own.get();
        }
        if (!s.isEmpty()) {
            try {
                Reach.TRY_PICK.invoke(l, s);
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable t) {
                throw new IllegalStateException(t);
            }
        }
        return ItemStack.EMPTY;
    }

    /** PlayerAdvancements.setPlayer, at its head: a fake player never takes another's advancements. */
    static boolean keepsOwner(Object player) {
        return player instanceof FakePlayer;
    }

    /** PlayerAdvancements.award, at its head: true if it's a fake player's (who earns nothing). */
    static boolean fakeAward(Object advancements) {
        return Reach.ADVANCEMENTS_PLAYER.get(advancements) instanceof FakePlayer;
    }

    /** ServerPlayer.calculateGameModeForNewPlayer, at its head: a fake player's (survival), or null to go on. */
    static Object fakeGameMode(Object player) {
        return player instanceof FakePlayer ? net.minecraft.world.level.GameType.SURVIVAL : null;
    }

    /** What the game keeps private. */
    private static final class Reach {
        static final MethodHandle TRY_PICK;
        static final VarHandle ADVANCEMENTS_PLAYER;

        static {
            try {
                MethodHandles.Lookup l = MethodHandles.privateLookupIn(ServerGamePacketListenerImpl.class, MethodHandles.lookup());
                TRY_PICK = l.findVirtual(ServerGamePacketListenerImpl.class, "tryPickItem", MethodType.methodType(void.class, ItemStack.class));
                ADVANCEMENTS_PLAYER = MethodHandles.privateLookupIn(PlayerAdvancements.class, MethodHandles.lookup())
                        .findVarHandle(PlayerAdvancements.class, "player", ServerPlayer.class);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }
    }

    /** The client's side: never loaded on a dedicated server. */
    static final class Client {

        /** Whether this tick's attack was stopped by ClientPreAttackCallback (Minecraft's, one of it). */
        private static boolean attackCancelled;

        private Client() {
        }

        /**
         * MultiPlayerGameMode.startDestroyBlock where it first asks for the abilities (the game's
         * refusals said: an adventure player, the border), and continueDestroyBlock there in
         * creative: null to go on, else what it returns. An answer that consumes the action still
         * tells the server the block is hit.
         */
        static Boolean attackBlock(Object mode, Object pos, Object direction, boolean continuing) {
            Minecraft mc = Minecraft.getInstance();
            if (continuing && !mc.player.getAbilities().instabuild) {
                return null;
            }
            BlockPos p = (BlockPos) pos;
            Direction d = (Direction) direction;
            InteractionResult r = AttackBlockCallback.EVENT.invoker().interact(mc.player, mc.level, InteractionHand.MAIN_HAND, p, d);
            if (r == InteractionResult.PASS) {
                return null;
            }
            if (r.consumesAction()) {
                predict(mode, mc.level, id -> new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, p, d, id));
            }
            return r == InteractionResult.SUCCESS;
        }

        /** MultiPlayerGameMode.destroyBlock, where it calls Block.destroy: the block is gone here. */
        static void blockBroken(Object pos, Object oldState) {
            Minecraft mc = Minecraft.getInstance();
            ClientPlayerBlockBreakEvents.AFTER.invoker().afterBlockBreak(mc.level, mc.player, (BlockPos) pos, (BlockState) oldState);
        }

        /**
         * MultiPlayerGameMode.useItemOn, where it'd start predicting (carried item sent, in the
         * border): null to go on, else what it returns. Not a spectator's.
         */
        static InteractionResult useBlock(Object mode, Object player, Object hand, Object hit) {
            LocalPlayer p = (LocalPlayer) player;
            if (p.isSpectator()) {
                return null;
            }
            InteractionHand h = (InteractionHand) hand;
            BlockHitResult b = (BlockHitResult) hit;
            InteractionResult r = UseBlockCallback.EVENT.invoker().interact(p, p.level(), h, b);
            if (r == InteractionResult.PASS) {
                return null;
            }
            if (r.consumesAction()) {
                predict(mode, (ClientLevel) p.level(), id -> new ServerboundUseItemOnPacket(h, b, id));
            }
            return r;
        }

        /** MultiPlayerGameMode.useItem, before it sends the carried item: null to go on, else what it returns. */
        static InteractionResult useItem(Object mode, Object player, Object hand) {
            Player p = (Player) player;
            InteractionHand h = (InteractionHand) hand;
            InteractionResult r = UseItemCallback.EVENT.invoker().interact(p, p.level(), h);
            if (r == InteractionResult.PASS) {
                return null;
            }
            if (r == InteractionResult.SUCCESS) {
                predict(mode, (ClientLevel) p.level(), id -> new ServerboundUseItemPacket(h, id, p.getYRot(), p.getXRot()));
            }
            return r;
        }

        /** MultiPlayerGameMode.attack, before it sends the attack: true to stop it (SUCCESS still sends it). */
        static boolean attackEntity(Object player, Object target) {
            Player p = (Player) player;
            Entity e = (Entity) target;
            InteractionResult r = AttackEntityCallback.EVENT.invoker().interact(p, p.level(), InteractionHand.MAIN_HAND, e, null);
            if (r == InteractionResult.PASS) {
                return false;
            }
            if (r == InteractionResult.SUCCESS) {
                Minecraft.getInstance().getConnection().send(new ServerboundAttackPacket(e.getId()));
            }
            return true;
        }

        /**
         * Minecraft.startUseItem, where it'd ask the game mode to use the entity looked at: true
         * to stop there (a consuming answer still sent to the server, a predicted success swung).
         */
        static boolean useEntity(Object hand, Object swing, Object hit, Object target) {
            Minecraft mc = Minecraft.getInstance();
            InteractionHand h = (InteractionHand) hand;
            EntityHitResult ehr = (EntityHitResult) hit;
            Entity entity = (Entity) target;
            InteractionResult r = UseEntityCallback.EVENT.invoker().interact(mc.player, mc.player.level(), h, entity, ehr);
            if (r == InteractionResult.PASS) {
                return false;
            }
            if (r.consumesAction()) {
                Vec3 at = ehr.getLocation().subtract(entity.getX(), entity.getY(), entity.getZ());
                mc.getConnection().send(new ServerboundInteractPacket(entity.getId(), h, at, mc.player.isShiftKeyDown()));
            }
            if (r instanceof InteractionResult.Success s && s.swingSource() == InteractionResult.SwingSource.PREDICTED) {
                mc.player.swing(h, (SwingAnimation) swing, false);
            }
            return true;
        }

        /** Minecraft.handleKeybinds, before it first asks whether the player is using an item. */
        static void preAttack(Object minecraft) {
            Minecraft mc = (Minecraft) minecraft;
            KeyMapping attack = mc.options.keyAttack;
            int clicks = (int) Reach.CLICKS.get(attack);
            attackCancelled = (attack.isDown() || clicks != 0) && ClientPreAttackCallback.EVENT.invoker().onClientPlayerPreAttack(mc, mc.player, clicks);
        }

        /** Minecraft.startAttack, at its head: true if this tick's attack was stopped. */
        static boolean attackStopped() {
            return attackCancelled;
        }

        /** Minecraft.continueAttack, at its head: if this tick's attack was stopped, so is breaking, and true. */
        static boolean breakingStopped(Object minecraft) {
            if (!attackCancelled) {
                return false;
            }
            MultiPlayerGameMode mode = ((Minecraft) minecraft).gameMode;
            if (mode != null) {
                mode.stopDestroyBlock();
            }
            return true;
        }

        /** MouseHandler.onScroll, in place of its call to Inventory.setSelectedSlot. */
        static void scroll(Object inv, int slot, Object horizontalBoxed, Object verticalBoxed, java.util.function.IntConsumer select) {
            Inventory inventory = (Inventory) inv;
            double horizontal = (Double) horizontalBoxed;
            double vertical = (Double) verticalBoxed;
            int old = inventory.getSelectedSlot();
            if (!ClientHotbarScrollEvents.ALLOW.invoker().allowScroll(inventory, old, slot, horizontal, vertical)) {
                return;
            }
            ClientHotbarScrollEvents.BEFORE.invoker().beforeScroll(inventory, old, slot, horizontal, vertical);
            select.accept(slot);
            ClientHotbarScrollEvents.AFTER.invoker().afterScroll(inventory, old, slot, horizontal, vertical);
        }

        private static void predict(Object mode, ClientLevel level, PredictiveAction action) {
            try {
                Reach.START_PREDICTION.invoke((MultiPlayerGameMode) mode, level, action);
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable t) {
                throw new IllegalStateException(t);
            }
        }

        private static final class Reach {
            static final MethodHandle START_PREDICTION;
            static final VarHandle CLICKS;

            static {
                try {
                    START_PREDICTION = MethodHandles.privateLookupIn(MultiPlayerGameMode.class, MethodHandles.lookup())
                            .findVirtual(MultiPlayerGameMode.class, "startPrediction", MethodType.methodType(void.class, ClientLevel.class, PredictiveAction.class));
                    CLICKS = MethodHandles.privateLookupIn(KeyMapping.class, MethodHandles.lookup())
                            .findVarHandle(KeyMapping.class, "clickCount", int.class);
                } catch (ReflectiveOperationException e) {
                    throw new ExceptionInInitializerError(e);
                }
            }
        }
    }
}
