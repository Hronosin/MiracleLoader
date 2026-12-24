package net.fabricmc.fabric.api.event.client.player;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Miracle Embroidery's stand-in for Fabric API's: each tick the attack key is held or was clicked,
 * before the game reads it. Any listener answering true (the others then not asked) stops this
 * tick's attack: the click hits nothing, and a block being broken stops breaking.
 * {@code clickCount}: the clicks since the last tick.
 */
@FunctionalInterface
public interface ClientPreAttackCallback {

    Event<ClientPreAttackCallback> EVENT = EventFactory.createArrayBacked(ClientPreAttackCallback.class,
            listeners -> (client, player, clickCount) -> {
                for (ClientPreAttackCallback l : listeners) {
                    if (l.onClientPlayerPreAttack(client, player, clickCount)) {
                        return true;
                    }
                }
                return false;
            });

    boolean onClientPlayerPreAttack(Minecraft client, LocalPlayer player, int clickCount);
}
