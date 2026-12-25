package io.github.hronosin.miracle.toolchain;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.permissions.PermissionCheck;

/**
 * {@code /smite [reason]}: crashes the server on purpose, with a crash report that blames the
 * heavens. Operators only (owner level). The only command in the library nobody needs; Forge
 * has a whole toolchain like that, we have one command.
 *
 * <p>Only the game's own server stops, the proper way: the next tick throws, the game writes
 * its crash report ({@code crash-reports/}) and shuts down. In singleplayer you land on the
 * title screen; the world is saved up to the last autosave, as with any crash. Turn it off with
 * {@code smite = false} in {@code config/miracle-toolchain.toml}.
 */
final class Smite {

    /** What the crash report shows as the cause. */
    static final class Smitten extends RuntimeException {
        Smitten(String reason) {
            super("Smitten by MiracleToolChain: " + reason);
        }
    }

    private static volatile String pending;

    private Smite() {
    }

    static void install(Rgct rgct) {
        // not a lambda: linking one makes Java load the game's types its method names, before the patches are in
        Sermons.onCommands(rgct, new Sermons.Pulpit() {
            @Override
            public void preach(com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack> dispatcher,
                               net.minecraft.commands.CommandBuildContext context) {
                register(dispatcher);
            }
        });
        rgct.target("net.minecraft.server.MinecraftServer")
                .method("tickServer", "(Ljava/util/function/BooleanSupplier;)V")
                .atReturn(self -> {
                    String reason = pending;
                    if (reason != null) {
                        pending = null;
                        throw new Smitten(reason);
                    }
                });
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        Altar.register(dispatcher);
    }

    /** The command itself, apart: Java checking it would load Brigadier's argument types with Smite, inside transform(). */
    private static final class Altar {
        static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
            dispatcher.register(Commands.literal("smite")
                    .requires(Commands.hasPermission(owners()))
                    .executes(c -> smite(c, "thou hast asked for it"))
                    .then(Commands.argument("reason", StringArgumentType.greedyString())
                            .executes(c -> smite(c, StringArgumentType.getString(c, "reason")))));
        }
    }

    /** Who may smite: the owners. Where the level is changes with the version: 26.4 has a fallback. */
    static PermissionCheck owners() {
        return Commands.LEVEL_OWNERS;
    }

    private static int smite(CommandContext<CommandSourceStack> c, String reason) {
        Sermons.reply(c.getSource(), "So be it. The server will fall on the next tick.");
        pending = reason;
        return 1;
    }
}
