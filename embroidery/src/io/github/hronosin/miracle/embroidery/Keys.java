package io.github.hronosin.miracle.embroidery;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.resources.Identifier;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Mods' keys: put into the game's options as it loads them, so options.txt keeps their bindings;
 * and their contexts (since Embroidery 0.22), where a key works: in the game, in screens, in some of them.
 */
public final class Keys {

    private static final List<KeyMapping> KEYS = new ArrayList<>();
    private static Options options;

    /** The contexts keys were registered with. */
    private static volatile Map<KeyMapping, KeyMappingContext> contexts = new IdentityHashMap<>();
    /** The game's own keys that screens hear too: they conflict with every context. */
    private static volatile Map<KeyMapping, KeyMappingContext> everywhere = new IdentityHashMap<>();

    /** While the game hands on a press made in a screen: keys with a context had it from the screen already. */
    private static boolean fromScreen;
    private static boolean mouseInScreen;

    private Keys() {
    }

    public static synchronized KeyMapping register(KeyMapping key, KeyMappingContext context) {
        for (KeyMapping k : KEYS) {
            if (k == key) {
                throw new IllegalArgumentException("Attempted to register a key mapping twice: " + key.getName());
            }
            if (k.getName().equals(key.getName())) {
                throw new IllegalArgumentException("Attempted to register two key mappings with equal ID: " + key.getName() + "!");
            }
        }
        if (context != null) {
            if (contexts.isEmpty()) {
                hearScreens();
            }
            Map<KeyMapping, KeyMappingContext> more = new IdentityHashMap<>(contexts);
            more.put(key, context);
            contexts = more;
        }
        KEYS.add(key);
        if (options != null) {
            put(options);       // late: in the controls, but its binding wasn't read from options.txt
        }
        return key;
    }

    /** Every key registered, as they come: the list itself. */
    public static List<KeyMapping> all() {
        return KEYS;
    }

    public static InputConstants.Key bound(KeyMapping key) {
        return (InputConstants.Key) Reach.KEY.get(key);
    }

    /** Options.load(), at its head: ours join the array it reads bindings into. */
    static synchronized void load(Object self) {
        options = (Options) self;
        if (!contexts.isEmpty()) {
            everywhere = Reach.everywhere(options);
        }
        put(options);
    }

    private static void put(Options o) {
        if (KEYS.isEmpty()) {
            return;
        }
        try {
            List<KeyMapping> all = new ArrayList<>(List.of(o.keyMappings));
            for (KeyMapping k : KEYS) {
                if (!all.contains(k)) {
                    all.add(k);
                }
            }
            Reach.KEY_MAPPINGS.set(o, all.toArray(KeyMapping[]::new));
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Embroidery: can't put mods' keys into the game's options", e);
        }
    }

    /** A category registered: the game's first, as they were, then mods' by their ids. */
    static void sortCategories() {
        Reach.CATEGORIES.sort(Keys::compare);
    }

    static int compare(KeyMapping.Category a, KeyMapping.Category b) {
        boolean gameA = a.id().getNamespace().equals("minecraft");
        boolean gameB = b.id().getNamespace().equals("minecraft");
        if (gameA || gameB) {
            return Boolean.compare(gameB, gameA);
        }
        return Comparator.comparing(Identifier::getNamespace).thenComparing(Identifier::getPath).compare(a.id(), b.id());
    }

    // --- contexts ------------------------------------------------------------------------------------

    /** Whether {@code key} has a context, and it isn't on now. */
    public static boolean asleep(Object key) {
        KeyMappingContext c = contexts.get(key);
        return c != null && !c.isActive(Minecraft.getInstance());
    }

    /** What {@code key} conflicts by: its context, or where the game's own keys and those without one work. */
    public static KeyMappingContext conflictContext(KeyMapping key) {
        KeyMappingContext c = contexts.get(key);
        return c != null ? c : everywhere.getOrDefault(key, KeyMappingContext.IN_GAME);
    }

    static boolean conflict(Object a, Object b) {
        return KeyMappingContext.conflicts(conflictContext((KeyMapping) a), conflictContext((KeyMapping) b));
    }

    /** {@code what} the game does to each key pressed, for those awake only. */
    static Consumer<KeyMapping> active(Object what) {
        @SuppressWarnings("unchecked")
        Consumer<KeyMapping> each = (Consumer<KeyMapping>) what;
        boolean screen = fromScreen;
        return key -> {
            KeyMappingContext c = contexts.get(key);
            if (c == null || !screen && c.isActive(Minecraft.getInstance())) {
                each.accept(key);
            }
        };
    }

    /** The game hands a press on to its keys; {@code screen}, whether one was open when it was made. */
    static void pressed(boolean screen, Runnable hand) {
        boolean was = fromScreen;
        fromScreen = screen;
        try {
            hand.run();
        } finally {
            fromScreen = was;
        }
    }

    static boolean held(Object key) {
        return (boolean) Reach.IS_DOWN.get((KeyMapping) key);
    }

    /** KeyboardHandler.keyPress: a key let go in a screen, which the game wouldn't tell its keys. */
    static void keyHeard(int action, Object event) {
        if (action == InputConstants.RELEASE && Minecraft.getInstance().gui.screen() != null) {
            inScreen(InputConstants.getKey((KeyEvent) event), false);
        }
    }

    /** MouseHandler.onButton, the same; and whether the button was pressed in a screen, which may be closed before the keys hear. */
    static void buttonHeard(Object button, int action) {
        mouseInScreen = Minecraft.getInstance().gui.screen() != null;
        if (action == InputConstants.RELEASE && mouseInScreen) {
            inScreen(InputConstants.Type.MOUSE.getOrCreate(((MouseButtonInfo) button).button()), false);
        }
    }

    static boolean mouseInScreen() {
        return mouseInScreen;
    }

    /** Presses in screens go to the keys whose context is on, before any mod's own listener hears them. */
    private static void hearScreens() {
        Identifier first = Identifier.fromNamespaceAndPath("fabric", "key_mappings");
        ScreenEvents.BEFORE_INIT.addPhaseOrdering(first, Event.DEFAULT_PHASE);
        ScreenEvents.BEFORE_INIT.register(first, (client, screen, width, height) -> {
            ScreenKeyboardEvents.beforeKeyPress(screen).register((s, event) -> pressedIn(s, InputConstants.getKey(event)));
            ScreenMouseEvents.beforeMouseClick(screen).register((s, event) -> pressedIn(s, InputConstants.Type.MOUSE.getOrCreate(event.button())));
        });
    }

    private static void pressedIn(Screen screen, InputConstants.Key key) {
        if (!(screen instanceof KeyBindsScreen binds && binds.selectedKey != null)) {      // being bound, not pressed
            inScreen(key, true);
        }
    }

    private static void inScreen(InputConstants.Key key, boolean down) {
        for (KeyMapping k : KEYS) {
            KeyMappingContext c = contexts.get(k);
            if (c == null || !k.matches(key) || down && !c.isActive(Minecraft.getInstance())) {
                continue;
            }
            k.setDown(down);
            if (down) {
                Reach.CLICKS.set(k, (int) Reach.CLICKS.get(k) + 1);
            }
        }
    }

    /** What's private, protected or final in the game, reached once. */
    private static final class Reach {
        static final VarHandle KEY;
        static final VarHandle IS_DOWN;
        static final VarHandle CLICKS;
        static final Field KEY_MAPPINGS;
        static final List<KeyMapping.Category> CATEGORIES;

        /** The game's keys that its screens, or anything anywhere, hear (Fabric's list; not every version has each). */
        private static final List<String> EVERYWHERE = List.of("keyInventory", "keyDrop", "keyPickItem", "keySwapOffhand", "keyChat",
                "keyFriends", "keyOtherPlayers", "keyScreenshot", "keyFullscreen", "keyAdvancements", "keyDebugOverlay", "keyDebugModifier",
                "keyHotbarSlots", "debugKeys");

        static {
            try {
                MethodHandles.Lookup in = MethodHandles.privateLookupIn(KeyMapping.class, MethodHandles.lookup());
                KEY = in.findVarHandle(KeyMapping.class, "key", InputConstants.Key.class);
                IS_DOWN = in.findVarHandle(KeyMapping.class, "isDown", boolean.class);
                CLICKS = in.findVarHandle(KeyMapping.class, "clickCount", int.class);
                KEY_MAPPINGS = Options.class.getDeclaredField("keyMappings");
                KEY_MAPPINGS.setAccessible(true);
                Field order = KeyMapping.Category.class.getDeclaredField("SORT_ORDER");
                order.setAccessible(true);
                @SuppressWarnings("unchecked")
                List<KeyMapping.Category> categories = (List<KeyMapping.Category>) order.get(null);
                CATEGORIES = categories;
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        static Map<KeyMapping, KeyMappingContext> everywhere(Options o) {
            Map<KeyMapping, KeyMappingContext> out = new IdentityHashMap<>();
            for (Field f : Options.class.getFields()) {
                if (!EVERYWHERE.contains(f.getName())) {
                    continue;
                }
                try {
                    Object v = f.get(o);
                    for (KeyMapping k : v instanceof KeyMapping[] many ? many : new KeyMapping[]{(KeyMapping) v}) {
                        out.put(k, KeyMappingContext.ALL);
                    }
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
            return out;
        }
    }
}
