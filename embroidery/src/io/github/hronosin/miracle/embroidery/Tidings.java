package io.github.hronosin.miracle.embroidery;

import com.mojang.authlib.GameProfile;
import io.github.hronosin.miracle.rgct.Redirect;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageDecoratorEvent;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.ChatDecorator;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.time.Instant;

/**
 * Messages, for Fabric API's message events: what the client is told to show and is about to send
 * ({@link ClientReceiveMessageEvents}, {@link ClientSendMessageEvents}), what the server broadcasts
 * ({@link ServerMessageEvents}) and how it decorates chat ({@link ServerMessageDecoratorEvent}). Its
 * hooks are what {@link Stitches} stitches where Fabric's mixins are: the client's
 * {@code ChatListener} and {@code ClientPacketListener}, the server's {@code PlayerList} and
 * {@code MinecraftServer}. Each asks, changes, then tells, or tells it was cancelled, in Fabric's order.
 */
public final class Tidings {

    private Tidings() {
    }

    // --- the server ------------------------------------------------------------------------------

    /** {@code PlayerList.broadcastChatMessage(message, player, bound)}, at its head: false to send nothing. */
    static boolean chatBroadcast(Object message, Object sender, Object bound) {
        PlayerChatMessage m = (PlayerChatMessage) message;
        ServerPlayer p = (ServerPlayer) sender;
        ChatType.Bound b = (ChatType.Bound) bound;
        if (!ServerMessageEvents.ALLOW_CHAT_MESSAGE.invoker().allowChatMessage(m, p, b)) {
            return false;
        }
        ServerMessageEvents.CHAT_MESSAGE.invoker().onChatMessage(m, p, b);
        return true;
    }

    /** {@code PlayerList.broadcastSystemMessage(message, forPlayer, overlay)}, at its head: false to send nothing. */
    static boolean gameBroadcast(Object playerList, Object message, Object overlay) {
        MinecraftServer server = ((net.minecraft.server.players.PlayerList) playerList).getServer();
        Component c = (Component) message;
        boolean o = (Boolean) overlay;
        if (!ServerMessageEvents.ALLOW_GAME_MESSAGE.invoker().allowGameMessage(server, c, o)) {
            return false;
        }
        ServerMessageEvents.GAME_MESSAGE.invoker().onGameMessage(server, c, o);
        return true;
    }

    /**
     * {@code PlayerList.broadcastChatMessage(message, source, bound)}, at its head: false to send
     * nothing. A command's message from a player is a chat message of that player's too, as Fabric's.
     */
    static boolean commandBroadcast(Object message, Object source, Object bound) {
        PlayerChatMessage m = (PlayerChatMessage) message;
        CommandSourceStack s = (CommandSourceStack) source;
        ChatType.Bound b = (ChatType.Bound) bound;
        if (!ServerMessageEvents.ALLOW_COMMAND_MESSAGE.invoker().allowCommandMessage(m, s, b)) {
            return false;
        }
        ServerMessageEvents.COMMAND_MESSAGE.invoker().onCommandMessage(m, s, b);
        ServerPlayer p = s.getPlayer();
        if (p == null) {
            return true;
        }
        return chatBroadcast(m, p, b);
    }

    /** {@code MinecraftServer.getChatDecorator()}'s answer: the mods' decorators, whatever the game's was (Fabric's too). */
    static Object decorator() {
        return (ChatDecorator) (sender, message) -> ServerMessageDecoratorEvent.EVENT.invoker().decorate(sender, message);
    }

    // --- the client: what it's told --------------------------------------------------------------

    /**
     * A chat message about to be shown ({@code ChatListener}, as it reaches the chat): whether it may
     * be. Told to {@code CHAT}, or to {@code CHAT_CANCELED} when a listener said no.
     */
    static boolean chat(Object decorated, Object signed, Object sender, Object bound, Object received) {
        Component c = (Component) decorated;
        PlayerChatMessage m = (PlayerChatMessage) signed;
        GameProfile g = (GameProfile) sender;
        ChatType.Bound b = (ChatType.Bound) bound;
        Instant at = (Instant) received;
        if (ClientReceiveMessageEvents.ALLOW_CHAT.invoker().allowReceiveChatMessage(c, m, g, b, at)) {
            ClientReceiveMessageEvents.CHAT.invoker().onReceiveChatMessage(c, m, g, b, at);
            return true;
        }
        ClientReceiveMessageEvents.CHAT_CANCELED.invoker().onReceiveChatMessageCanceled(c, m, g, b, at);
        return false;
    }

    /** The bound chat type's decoration of a message (for the filtered and the disguised ones, as Fabric's). */
    static Object decorate(Object bound, Object message) {
        return ((ChatType.Bound) bound).decorate((Component) message);
    }

    /**
     * A game message about to be handled ({@code handleSystemMessage}, or {@code handleOverlay} for
     * the overlay): what it's to be, as the mods changed it, or null when a listener said no.
     */
    static Object game(Object message, boolean overlay) {
        Component c = (Component) message;
        if (ClientReceiveMessageEvents.ALLOW_GAME.invoker().allowReceiveGameMessage(c, overlay)) {
            c = ClientReceiveMessageEvents.MODIFY_GAME.invoker().modifyReceivedGameMessage(c, overlay);
            ClientReceiveMessageEvents.GAME.invoker().onReceiveGameMessage(c, overlay);
            return c;
        }
        ClientReceiveMessageEvents.GAME_CANCELED.invoker().onReceiveGameMessageCanceled(c, overlay);
        return null;
    }

    /** Around the {@code Hud}'s {@code setTitle} in {@code setTitleText}: set as the mods changed it, or not at all. */
    static void title(Object hud, Object title, Redirect.Do2<Object, Object> original) {
        Component c = (Component) title;
        if (ClientReceiveMessageEvents.ALLOW_TITLE.invoker().allowReceiveTitle(c)) {
            c = ClientReceiveMessageEvents.MODIFY_TITLE.invoker().modifyReceivedTitle(c);
            ClientReceiveMessageEvents.TITLE.invoker().onReceiveTitle(c);
            original.call(hud, c);
        } else {
            ClientReceiveMessageEvents.TITLE_CANCELED.invoker().onReceiveTitleCanceled(c);
        }
    }

    /** Around the {@code Hud}'s {@code setSubtitle} in {@code setSubtitleText}. */
    static void subtitle(Object hud, Object subtitle, Redirect.Do2<Object, Object> original) {
        Component c = (Component) subtitle;
        if (ClientReceiveMessageEvents.ALLOW_SUBTITLE.invoker().allowReceiveSubtitle(c)) {
            c = ClientReceiveMessageEvents.MODIFY_SUBTITLE.invoker().modifyReceivedSubtitle(c);
            ClientReceiveMessageEvents.SUBTITLE.invoker().onReceiveSubtitle(c);
            original.call(hud, c);
        } else {
            ClientReceiveMessageEvents.SUBTITLE_CANCELED.invoker().onReceiveSubtitleCanceled(c);
        }
    }

    /** {@code handleTitlesClear}, before the {@code Hud} clears them. */
    static void titlesCleared(Object packet) {
        boolean reset = ((net.minecraft.network.protocol.game.ClientboundClearTitlesPacket) packet).shouldResetTimes();
        ClientReceiveMessageEvents.CLEAR_TITLES.invoker().onClearTitles(reset);
    }

    // --- the client: what it sends -----------------------------------------------------------------

    /** {@code ClientPacketListener.sendChat}, at its head: what to send, as the mods changed it, or null to send nothing. */
    static String sendChat(Object message) {
        String m = (String) message;
        if (ClientSendMessageEvents.ALLOW_CHAT.invoker().allowSendChatMessage(m)) {
            m = ClientSendMessageEvents.MODIFY_CHAT.invoker().modifySendChatMessage(m);
            ClientSendMessageEvents.CHAT.invoker().onSendChatMessage(m);
            return m;
        }
        ClientSendMessageEvents.CHAT_CANCELED.invoker().onSendChatMessageCanceled(m);
        return null;
    }

    /** {@code ClientPacketListener.sendCommand}, at its head: the command to send, or null to send nothing. */
    static String sendCommand(Object command) {
        String c = (String) command;
        if (ClientSendMessageEvents.ALLOW_COMMAND.invoker().allowSendCommandMessage(c)) {
            c = ClientSendMessageEvents.MODIFY_COMMAND.invoker().modifySendCommandMessage(c);
            ClientSendMessageEvents.COMMAND.invoker().onSendCommandMessage(c);
            return c;
        }
        ClientSendMessageEvents.COMMAND_CANCELED.invoker().onSendCommandMessageCanceled(c);
        return null;
    }
}
