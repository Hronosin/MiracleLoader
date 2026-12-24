package net.fabricmc.fabric.api.event.player;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a player picks a block or an entity (the middle
 * click), on the server. The first listener answering other than null says what is picked, in
 * place of the game's: an empty stack picks nothing.
 */
public final class PlayerPickItemEvents {

    public static final Event<PickItemFromBlock> BLOCK = EventFactory.createArrayBacked(PickItemFromBlock.class,
            listeners -> (player, pos, state, includeData) -> {
                for (PickItemFromBlock l : listeners) {
                    ItemStack r = l.onPickItemFromBlock(player, pos, state, includeData);
                    if (r != null) {
                        return r;
                    }
                }
                return null;
            });

    public static final Event<PickItemFromEntity> ENTITY = EventFactory.createArrayBacked(PickItemFromEntity.class,
            listeners -> (player, entity, includeData) -> {
                for (PickItemFromEntity l : listeners) {
                    ItemStack r = l.onPickItemFromEntity(player, entity, includeData);
                    if (r != null) {
                        return r;
                    }
                }
                return null;
            });

    private PlayerPickItemEvents() {
    }

    @FunctionalInterface
    public interface PickItemFromBlock {
        ItemStack onPickItemFromBlock(ServerPlayer player, BlockPos pos, BlockState state, boolean includeData);
    }

    @FunctionalInterface
    public interface PickItemFromEntity {
        ItemStack onPickItemFromEntity(ServerPlayer player, Entity entity, boolean includeData);
    }
}
