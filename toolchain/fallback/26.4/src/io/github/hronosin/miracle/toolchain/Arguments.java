package io.github.hronosin.miracle.toolchain;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.github.hronosin.miracle.Log;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.DoubleArgument;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.LongArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.CustomSuggestion;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.server.MinecraftServer;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * 26.4 only: Brigadier's own argument types as the game's, which say the same to the client.
 * Parsing on the server stays Brigadier's: the values are the same Strings, Integers... that
 * {@code StringArgumentType.getString} and the like read. A mod's own suggestions
 * ({@code .suggests((c, b) -> ...)}) are asked of the server, as before 26.4; they get a context
 * whose source is the game's suggestion context, not a CommandSourceStack: one that needs the
 * latter suggests nothing, said once.
 */
final class Arguments {

    private static final Map<ArgumentType<?>, ArgumentType<?>> MADE = Collections.synchronizedMap(new IdentityHashMap<>());

    private Arguments() {
    }

    /** The game's argument type standing for this Brigadier one, or null if it's no Brigadier type. */
    static Object theirs(Object type) {
        if (!(type instanceof ArgumentType<?> t) || !t.getClass().getName().startsWith("com.mojang.brigadier.arguments.")) {
            return null;
        }
        ArgumentType<?> made = MADE.computeIfAbsent(t, Arguments::make);
        return made == null ? null : net.minecraft.commands.arguments.SerializableArgument.castOrThrow(made);
    }

    private static final Map<SuggestionProvider<?>, Object> ASKED = Collections.synchronizedMap(new IdentityHashMap<>());
    private static volatile boolean warned;

    /** The game's custom suggestion standing for a mod's own suggestion provider, or null if it's the game's already. */
    static Object suggestion(Object provider) {
        if (!(provider instanceof SuggestionProvider<?> p) || provider instanceof CustomSuggestion.BrigadierWrapper<?>) {
            return null;
        }
        return ASKED.computeIfAbsent(p, Arguments::ask);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object ask(SuggestionProvider<?> theirs) {
        ServerOnlyCustomSuggestion ours = new ServerOnlyCustomSuggestion() {
            @Override
            public CompletableFuture<Suggestions> generate(MinecraftServer server, CommandContext<? extends SuggestionContext> context,
                                                           SuggestionsBuilder builder) {
                try {
                    return ((SuggestionProvider) theirs).getSuggestions((CommandContext) context, builder);
                } catch (ClassCastException | com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                    if (!warned) {
                        warned = true;
                        Log.warn("MiracleToolChain: a command's suggestions need what 26.4 no longer gives them (" + e
                                + "); they suggest nothing.");
                    }
                    return builder.buildFuture();
                }
            }
        };
        return CustomSuggestion.castOrThrow(ours.toBrigadier());
    }

    private static ArgumentType<?> make(ArgumentType<?> t) {
        return switch (t) {
            case StringArgumentType s -> switch (s.getType()) {
                case SINGLE_WORD -> StringArgument.word();
                case QUOTABLE_PHRASE -> StringArgument.string();
                case GREEDY_PHRASE -> StringArgument.greedyString();
            };
            case IntegerArgumentType i -> IntegerArgument.integer(i.getMinimum(), i.getMaximum());
            case LongArgumentType l -> LongArgument.longArg(l.getMinimum(), l.getMaximum());
            case FloatArgumentType f -> FloatArgument.floatArg(f.getMinimum(), f.getMaximum());
            case DoubleArgumentType d -> DoubleArgument.doubleArg(d.getMinimum(), d.getMaximum());
            case BoolArgumentType b -> BooleanArgument.bool();
            default -> null;
        };
    }
}
