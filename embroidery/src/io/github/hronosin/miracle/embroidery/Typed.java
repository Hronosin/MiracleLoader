package io.github.hronosin.miracle.embroidery;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.BuiltInExceptionProvider;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.CommandNode;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.network.chat.ComponentUtils;

/**
 * Client commands, as Fabric API has them: made when the server's commands arrive, put among
 * them for completions, and run on the client when the player sends one, the server never seeing it.
 */
public final class Typed {

    private static volatile CommandDispatcher<FabricClientCommandSource> dispatcher;

    private Typed() {
    }

    public static CommandDispatcher<FabricClientCommandSource> dispatcher() {
        return dispatcher;
    }

    /** The server's commands have arrived (or the client asks again): the client's are made and added among them. */
    static void made(ClientPacketListener connection) {
        CommandDispatcher<FabricClientCommandSource> d = new CommandDispatcher<>();
        ClientCommandRegistrationCallback.EVENT.invoker().register(d,
                CommandBuildContext.simple(connection.registryAccess(), connection.enabledFeatures()));
        dispatcher = d;
        mix(d, connection.getCommands());
    }

    public static void refresh() {
        ClientPacketListener c = Minecraft.getInstance().getConnection();
        if (c != null) {
            made(c);
        }
    }

    /** The client's commands among the server's, for completions: each one the server hasn't got itself. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void mix(CommandDispatcher<FabricClientCommandSource> mine, CommandDispatcher<ClientSuggestionProvider> server) {
        for (CommandNode<FabricClientCommandSource> node : mine.getRoot().getChildren()) {
            if (server.getRoot().getChild(node.getName()) == null) {
                server.getRoot().addChild((CommandNode) node);    // the provider is a FabricClientCommandSource too
            }
        }
    }

    /** A command the player sends: true when it was the client's, and ran (or failed) here. */
    static boolean sent(ClientPacketListener connection, String command) {
        CommandDispatcher<FabricClientCommandSource> d = dispatcher;
        if (d == null) {
            return false;
        }
        FabricClientCommandSource source = (FabricClientCommandSource) connection.getSuggestionsProvider();
        try {
            d.execute(command, source);
            return true;
        } catch (CommandSyntaxException e) {
            BuiltInExceptionProvider builtIns = CommandSyntaxException.BUILT_IN_EXCEPTIONS;
            if (e.getType() == builtIns.dispatcherUnknownCommand() || e.getType() == builtIns.dispatcherParseException()) {
                return false;                       // not the client's: on to the server
            }
            source.sendError(ComponentUtils.fromMessage(e.getRawMessage()));
            return true;
        } catch (RuntimeException e) {
            source.sendError(net.minecraft.network.chat.Component.literal(String.valueOf(e.getMessage())));
            return true;
        }
    }
}
