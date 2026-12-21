package net.fabricmc.fabric.api.client.command.v2;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * 26.4: the client's commands run with a SuggestionContext (SharedSuggestionProvider is gone), as
 * Fabric API's own source for 26.4 is. The whole interface, its header being another one.
 */
public interface FabricClientCommandSource extends SuggestionContext {

    default void sendFeedback(Component message) {
        getClient().gui.hud.getChat().addClientSystemMessage(message);
    }

    default void sendError(Component message) {
        sendFeedback(Component.empty().append(message).withStyle(ChatFormatting.RED));
    }

    default Minecraft getClient() {
        return Minecraft.getInstance();
    }

    default LocalPlayer getPlayer() {
        return getClient().player;
    }

    default Entity getEntity() {
        return getPlayer();
    }

    default Vec3 getPosition() {
        return getPlayer().position();
    }

    default Vec2 getRotation() {
        return getPlayer().getRotationVector();
    }

    default ClientLevel getLevel() {
        return getClient().level;
    }

    default Object getMeta(String key) {
        return null;
    }

    default boolean attended() {
        return true;
    }
}
