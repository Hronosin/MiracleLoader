package io.github.hronosin.miracle.toolchain;

import com.mojang.brigadier.CommandDispatcher;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;

/**
 * 26.4: Commands keeps no dispatcher; a command tree is built by handing a fresh one to
 * registerVanillaCommands(dispatcher, selection, context). Its arguments must be the game's own
 * types.
 */
public final class Sermons {

    /** The real one's. */
    public interface Pulpit {
        void preach(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context);
    }

    /** Brigadier's own argument types and mods' own suggestions, which 26.4's command trees refuse, as the game's: once, in the library's name. */
    static void onArguments(Rgct rgct) {
        rgct.target("net.minecraft.commands.arguments.SerializableArgument")
                .method("castOrThrow", "(Lcom/mojang/brigadier/arguments/ArgumentType;)"
                        + "Lnet/minecraft/commands/arguments/SerializableArgument$BrigadierWrapper;")
                .interceptHead(ctx -> {
                    Object theirs = Arguments.theirs(ctx.arg(0));
                    if (theirs != null) {
                        ctx.cancel(theirs);
                    }
                });
        rgct.target("net.minecraft.commands.suggestions.CustomSuggestion")
                .method("castOrThrow", "(Lcom/mojang/brigadier/suggestion/SuggestionProvider;)"
                        + "Lnet/minecraft/commands/suggestions/CustomSuggestion$BrigadierWrapper;")
                .interceptHead(ctx -> {
                    Object theirs = Arguments.suggestion(ctx.arg(0));
                    if (theirs != null) {
                        ctx.cancel(theirs);
                    }
                });
    }

    @SuppressWarnings("unchecked")
    static void onCommands(Rgct rgct, Pulpit then) {
        rgct.target("net.minecraft.commands.Commands")
                .method("registerVanillaCommands", "(Lcom/mojang/brigadier/CommandDispatcher;"
                        + "Lnet/minecraft/commands/Commands$CommandSelection;Lnet/minecraft/commands/CommandBuildContext;)V")
                .interceptReturn(ctx -> then.preach((CommandDispatcher<CommandSourceStack>) ctx.arg(0),
                        (CommandBuildContext) ctx.arg(2)));
    }
}
