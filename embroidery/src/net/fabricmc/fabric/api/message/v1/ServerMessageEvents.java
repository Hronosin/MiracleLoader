package net.fabricmc.fabric.api.message.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Miracle Embroidery's stand-in for Fabric API's: what the server broadcasts, a player's chat, a
 * game (system) message, or a command's message ({@code /say}, {@code /me}, {@code /msg}...),
 * asked whether it's allowed (the first no stops it), then told.
 */
public final class ServerMessageEvents {

    public static final Event<AllowChatMessage> ALLOW_CHAT_MESSAGE = EventFactory.create(AllowChatMessage.class, EventFactory.Behavior.STOP_ON_FALSE);
    public static final Event<AllowGameMessage> ALLOW_GAME_MESSAGE = EventFactory.create(AllowGameMessage.class, EventFactory.Behavior.STOP_ON_FALSE);
    public static final Event<AllowCommandMessage> ALLOW_COMMAND_MESSAGE = EventFactory.create(AllowCommandMessage.class, EventFactory.Behavior.STOP_ON_FALSE);
    public static final Event<ChatMessage> CHAT_MESSAGE = EventFactory.create(ChatMessage.class);
    public static final Event<GameMessage> GAME_MESSAGE = EventFactory.create(GameMessage.class);
    public static final Event<CommandMessage> COMMAND_MESSAGE = EventFactory.create(CommandMessage.class);

    private ServerMessageEvents() {
    }

    @FunctionalInterface
    public interface AllowChatMessage {
        boolean allowChatMessage(PlayerChatMessage message, ServerPlayer sender, ChatType.Bound params);
    }

    @FunctionalInterface
    public interface AllowGameMessage {
        boolean allowGameMessage(MinecraftServer server, Component message, boolean overlay);
    }

    @FunctionalInterface
    public interface AllowCommandMessage {
        boolean allowCommandMessage(PlayerChatMessage message, CommandSourceStack source, ChatType.Bound params);
    }

    @FunctionalInterface
    public interface ChatMessage {
        void onChatMessage(PlayerChatMessage message, ServerPlayer sender, ChatType.Bound params);
    }

    @FunctionalInterface
    public interface GameMessage {
        void onGameMessage(MinecraftServer server, Component message, boolean overlay);
    }

    @FunctionalInterface
    public interface CommandMessage {
        void onCommandMessage(PlayerChatMessage message, CommandSourceStack source, ChatType.Bound params);
    }
}
