package net.fabricmc.fabric.api.client.message.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;

/**
 * Miracle Embroidery's stand-in for Fabric API's: what the client is about to send, a chat message or
 * a command (without its slash), each asked whether it's allowed (the first no stops it), then
 * changed, then told, or told it was cancelled.
 */
public final class ClientSendMessageEvents {

    public static final Event<AllowChat> ALLOW_CHAT = EventFactory.create(AllowChat.class, EventFactory.Behavior.STOP_ON_FALSE);
    public static final Event<AllowCommand> ALLOW_COMMAND = EventFactory.create(AllowCommand.class, EventFactory.Behavior.STOP_ON_FALSE);
    public static final Event<ModifyChat> MODIFY_CHAT = EventFactory.create(ModifyChat.class, EventFactory.Behavior.CHAIN);
    public static final Event<ModifyCommand> MODIFY_COMMAND = EventFactory.create(ModifyCommand.class, EventFactory.Behavior.CHAIN);
    public static final Event<Chat> CHAT = EventFactory.create(Chat.class);
    public static final Event<Command> COMMAND = EventFactory.create(Command.class);
    public static final Event<ChatCanceled> CHAT_CANCELED = EventFactory.create(ChatCanceled.class);
    public static final Event<CommandCanceled> COMMAND_CANCELED = EventFactory.create(CommandCanceled.class);

    private ClientSendMessageEvents() {
    }

    @FunctionalInterface
    public interface AllowChat {
        boolean allowSendChatMessage(String message);
    }

    @FunctionalInterface
    public interface AllowCommand {
        boolean allowSendCommandMessage(String command);
    }

    @FunctionalInterface
    public interface ModifyChat {
        String modifySendChatMessage(String message);
    }

    @FunctionalInterface
    public interface ModifyCommand {
        String modifySendCommandMessage(String command);
    }

    @FunctionalInterface
    public interface Chat {
        void onSendChatMessage(String message);
    }

    @FunctionalInterface
    public interface Command {
        void onSendCommandMessage(String command);
    }

    @FunctionalInterface
    public interface ChatCanceled {
        void onSendChatMessageCanceled(String message);
    }

    @FunctionalInterface
    public interface CommandCanceled {
        void onSendCommandMessageCanceled(String command);
    }
}
