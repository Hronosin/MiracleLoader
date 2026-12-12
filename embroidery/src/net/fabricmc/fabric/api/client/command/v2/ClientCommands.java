package net.fabricmc.fabric.api.client.command.v2;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import io.github.hronosin.miracle.embroidery.Typed;

/** Miracle Embroidery's stand-in for Fabric API's: client commands' builders, and the dispatcher in use. */
public final class ClientCommands {

    private ClientCommands() {
    }

    /** The dispatcher of the world the client is in; null outside one. */
    public static CommandDispatcher<FabricClientCommandSource> getActiveDispatcher() {
        return Typed.dispatcher();
    }

    /** Makes the client's commands again and puts them back among the server's, for completions. */
    public static void refreshCommandCompletions() {
        Typed.refresh();
    }

    public static LiteralArgumentBuilder<FabricClientCommandSource> literal(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    public static <T> RequiredArgumentBuilder<FabricClientCommandSource, T> argument(String name, ArgumentType<T> type) {
        return RequiredArgumentBuilder.argument(name, type);
    }
}
