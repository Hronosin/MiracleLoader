package io.github.hronosin.miracle.embroidery;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandBox;

/**
 * 26.4: the server's commands arrive as a SuggestionBox (the game's dispatcher of
 * SuggestionContexts, inside), and a command build context needs only the features.
 */
public final class Typed {

    // a declaration, for the file to compile: the real one is the main class's
    private static CommandDispatcher<FabricClientCommandSource> dispatcher;

    static void made(ClientPacketListener connection) {
        CommandDispatcher<FabricClientCommandSource> d = new CommandDispatcher<>();
        ClientCommandRegistrationCallback.EVENT.invoker().register(d, CommandBuildContext.simple(connection.enabledFeatures()));
        dispatcher = d;
        mix(d, inside(connection.commandSuggestions()));
    }

    /** The field a CommandBox keeps its dispatcher in (a class of its own: a fallback's statics are its nested classes'). */
    private static final class Box {
        static final java.lang.reflect.Field DISPATCHER;

        static {
            try {
                DISPATCHER = CommandBox.class.getDeclaredField("dispatcher");
                DISPATCHER.setAccessible(true);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Miracle Embroidery: the game's CommandBox has no dispatcher", e);
            }
        }
    }

    /** The dispatcher a SuggestionBox keeps. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static CommandDispatcher inside(Object box) {
        try {
            return (CommandDispatcher) Box.DISPATCHER.get(box);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean sent(ClientPacketListener connection, String command) {
        CommandDispatcher<FabricClientCommandSource> d = dispatcher;
        if (d == null) {
            return false;
        }
        FabricClientCommandSource source = (FabricClientCommandSource) connection.getSuggestionsProvider();
        try {
            d.execute(command, source);
            return true;
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            com.mojang.brigadier.exceptions.BuiltInExceptionProvider builtIns = com.mojang.brigadier.exceptions.CommandSyntaxException.BUILT_IN_EXCEPTIONS;
            if (e.getType() == builtIns.dispatcherUnknownCommand() || e.getType() == builtIns.dispatcherParseException()) {
                return false;                       // not the client's: on to the server
            }
            source.sendError(net.minecraft.network.chat.ComponentUtils.fromMessage(e.getRawMessage()));
            return true;
        } catch (RuntimeException e) {
            source.sendError(net.minecraft.network.chat.Component.literal(String.valueOf(e.getMessage())));
            return true;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void mix(CommandDispatcher<FabricClientCommandSource> mine, CommandDispatcher server) {
        for (CommandNode<FabricClientCommandSource> node : mine.getRoot().getChildren()) {
            if (server.getRoot().getChild(node.getName()) == null) {
                server.getRoot().addChild((CommandNode) node);    // the context is a FabricClientCommandSource too
            }
        }
    }
}
