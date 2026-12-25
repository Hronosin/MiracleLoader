package net.fabricmc.fabric.api.client.message.v1;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;

import java.time.Instant;

/**
 * Miracle Embroidery's stand-in for Fabric API's: what the client is told to show, chat, game
 * (system and overlay) messages, titles and subtitles, each asked whether it's allowed (everyone is
 * asked; one no is enough), then changed, then told, or told it was cancelled.
 */
public final class ClientReceiveMessageEvents {

    public static final Event<AllowChat> ALLOW_CHAT = EventFactory.create(AllowChat.class, EventFactory.Behavior.ALL_TRUE);
    public static final Event<AllowGame> ALLOW_GAME = EventFactory.create(AllowGame.class, EventFactory.Behavior.ALL_TRUE);
    public static final Event<ModifyGame> MODIFY_GAME = EventFactory.create(ModifyGame.class, EventFactory.Behavior.CHAIN);
    public static final Event<Chat> CHAT = EventFactory.create(Chat.class);
    public static final Event<Game> GAME = EventFactory.create(Game.class);
    public static final Event<ChatCanceled> CHAT_CANCELED = EventFactory.create(ChatCanceled.class);
    public static final Event<GameCanceled> GAME_CANCELED = EventFactory.create(GameCanceled.class);
    public static final Event<AllowTitle> ALLOW_TITLE = EventFactory.create(AllowTitle.class, EventFactory.Behavior.ALL_TRUE);
    public static final Event<ModifyTitle> MODIFY_TITLE = EventFactory.create(ModifyTitle.class, EventFactory.Behavior.CHAIN);
    public static final Event<Title> TITLE = EventFactory.create(Title.class);
    public static final Event<TitleCanceled> TITLE_CANCELED = EventFactory.create(TitleCanceled.class);
    public static final Event<AllowSubtitle> ALLOW_SUBTITLE = EventFactory.create(AllowSubtitle.class, EventFactory.Behavior.ALL_TRUE);
    public static final Event<ModifySubtitle> MODIFY_SUBTITLE = EventFactory.create(ModifySubtitle.class, EventFactory.Behavior.CHAIN);
    public static final Event<Subtitle> SUBTITLE = EventFactory.create(Subtitle.class);
    public static final Event<SubtitleCanceled> SUBTITLE_CANCELED = EventFactory.create(SubtitleCanceled.class);
    public static final Event<ClearTitles> CLEAR_TITLES = EventFactory.create(ClearTitles.class);

    private ClientReceiveMessageEvents() {
    }

    @FunctionalInterface
    public interface AllowChat {
        boolean allowReceiveChatMessage(Component message, PlayerChatMessage signedMessage, GameProfile sender,
                                        ChatType.Bound params, Instant receptionTimestamp);
    }

    @FunctionalInterface
    public interface AllowGame {
        boolean allowReceiveGameMessage(Component message, boolean overlay);
    }

    @FunctionalInterface
    public interface ModifyGame {
        Component modifyReceivedGameMessage(Component message, boolean overlay);
    }

    @FunctionalInterface
    public interface Chat {
        void onReceiveChatMessage(Component message, PlayerChatMessage signedMessage, GameProfile sender,
                                  ChatType.Bound params, Instant receptionTimestamp);
    }

    @FunctionalInterface
    public interface Game {
        void onReceiveGameMessage(Component message, boolean overlay);
    }

    @FunctionalInterface
    public interface ChatCanceled {
        void onReceiveChatMessageCanceled(Component message, PlayerChatMessage signedMessage, GameProfile sender,
                                          ChatType.Bound params, Instant receptionTimestamp);
    }

    @FunctionalInterface
    public interface GameCanceled {
        void onReceiveGameMessageCanceled(Component message, boolean overlay);
    }

    @FunctionalInterface
    public interface AllowTitle {
        boolean allowReceiveTitle(Component title);
    }

    @FunctionalInterface
    public interface ModifyTitle {
        Component modifyReceivedTitle(Component title);
    }

    @FunctionalInterface
    public interface Title {
        void onReceiveTitle(Component title);
    }

    @FunctionalInterface
    public interface TitleCanceled {
        void onReceiveTitleCanceled(Component title);
    }

    @FunctionalInterface
    public interface AllowSubtitle {
        boolean allowReceiveSubtitle(Component subtitle);
    }

    @FunctionalInterface
    public interface ModifySubtitle {
        Component modifyReceivedSubtitle(Component subtitle);
    }

    @FunctionalInterface
    public interface Subtitle {
        void onReceiveSubtitle(Component subtitle);
    }

    @FunctionalInterface
    public interface SubtitleCanceled {
        void onReceiveSubtitleCanceled(Component subtitle);
    }

    @FunctionalInterface
    public interface ClearTitles {
        void onClearTitles(boolean resetTimes);
    }
}
