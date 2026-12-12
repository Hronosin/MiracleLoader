package net.fabricmc.fabric.api.client.command.v2;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

/**
 * Miracle Embroidery's stand-in for Fabric API's: who runs a client command. The client's own
 * suggestion provider is one (Embroidery makes it implement this), so each method here answers
 * from the client as it is now; a mod's own source overrides them, as under Fabric.
 */
public interface FabricClientCommandSource extends SharedSuggestionProvider {

    /** A line in the chat, as the client's own messages are. */
    default void sendFeedback(Component message) {
        getClient().gui.hud.getChat().addClientSystemMessage(message);
    }

    /** The same, in red. */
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

    /** Whether the player typed it (not a click on a message or a sign). */
    default boolean attended() {
        return true;
    }
}
