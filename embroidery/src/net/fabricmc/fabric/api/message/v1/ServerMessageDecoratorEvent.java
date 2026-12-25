package net.fabricmc.fabric.api.message.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.network.chat.ChatDecorator;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.Objects;

/**
 * Miracle Embroidery's stand-in for Fabric API's: the server's chat decorator, made of the mods'
 * (the content's phase first, then the default, then the styling's), each given what the one before
 * made of the message. The game asks it through {@code MinecraftServer.getChatDecorator()}.
 */
public final class ServerMessageDecoratorEvent {

    public static final Identifier CONTENT_PHASE = Identifier.fromNamespaceAndPath("fabric", "content");
    public static final Identifier STYLING_PHASE = Identifier.fromNamespaceAndPath("fabric", "styling");
    public static final Event<ChatDecorator> EVENT = EventFactory.createWithPhases(ChatDecorator.class, decorators -> (sender, message) -> {
        Component decorated = message;
        for (ChatDecorator d : decorators) {
            decorated = handle(d.decorate(sender, decorated), d);
        }
        return decorated;
    }, CONTENT_PHASE, Event.DEFAULT_PHASE, STYLING_PHASE);

    private ServerMessageDecoratorEvent() {
    }

    private static <T extends Component> T handle(T decorated, ChatDecorator decorator) {
        return Objects.requireNonNull(decorated, "chat decorator %s returned null".formatted(decorator.getClass().getName()));
    }
}
