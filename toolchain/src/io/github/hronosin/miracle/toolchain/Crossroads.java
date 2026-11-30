package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The crossroads before Multiplayer: when mods here change how the game plays, not only how it
 * looks ({@link Mods#gameplay()}), the first time the server list opens the player is asked
 * first. On a server that doesn't have those mods, its anti-cheat sees a player jumping higher or
 * running faster than it should: cheating, as far as it can tell. Asked once per game, and again
 * after "Back". {@code multiplayer_warning = false} in {@code config/miracle-toolchain.toml}
 * stops asking.
 */
final class Crossroads {

    static volatile boolean enabled = true;
    /** Asked and answered "go on": not again this game. */
    private static volatile boolean heard;
    /** Asking right now. */
    private static volatile boolean asking;

    private Crossroads() {
    }

    static void install(Rgct rgct) {
        // The server list ticks once it's shown: the warning goes in front of it then, from its own
        // tick, the way the game itself changes screens.
        rgct.target("net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen")
                .method("tick", "()V")
                .atReturn(self -> Sign.ask(self));
    }

    /** What the player reads: pure, for the self-test. */
    static String message(Map<String, List<String>> changes) {
        List<String> mods = new ArrayList<>(changes.keySet());
        return "These mods change the game itself, not only how it looks: " + String.join(", ", mods) + ".\n\n"
                + "On a server that doesn't have them (vanilla, 2b2t, Hypixel...), anti-cheats may see that as"
                + " cheating and kick or ban you, and many servers' rules forbid such mods. Read them first.\n\n"
                + "To stop asking: multiplayer_warning = false in config/miracle-toolchain.toml";
    }

    /** The screens: client classes, apart from the rest so the self-test can read the message without them. */
    private static final class Sign {

        static void ask(Object self) {
            if (!enabled || heard || asking) {
                return;
            }
            Map<String, List<String>> changes = Mods.gameplay();
            if (changes.isEmpty()) {
                heard = true;
                return;
            }
            asking = true;
            Screen list = (Screen) self;
            Minecraft mc = Minecraft.getInstance();
            Seer.display(mc, new ConfirmScreen(yes -> {
                asking = false;
                if (yes) {
                    heard = true;
                    Seer.display(mc, list);
                } else {
                    list.onClose();   // back where the player came from
                }
            }, Component.literal("Mods that change how you play"), Component.literal(message(changes)),
                    Component.literal("I understand, go on"), Component.literal("Back")));
        }
    }
}
