package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.rgct.Redirect;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;

import java.lang.reflect.Field;
import java.util.AbstractList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Screens, for Fabric API's screen events ({@link ScreenEvents}, {@link ScreenKeyboardEvents},
 * {@link ScreenMouseEvents}): each screen's own events, made anew when it's initialized, and its
 * widgets as one list ({@code Screens.getWidgets}). Its hooks are what {@link Stitches} stitches
 * into the game's {@code Screen}, {@code Gui}, {@code Minecraft}, {@code KeyboardHandler} and
 * {@code MouseHandler}.
 */
public final class Scenes {

    private static final Map<Screen, Scenes> ALL = new WeakHashMap<>();

    public final Event<ScreenEvents.Remove> remove = EventFactory.createArrayBacked(ScreenEvents.Remove.class,
            callbacks -> screen -> {
                for (ScreenEvents.Remove c : callbacks) {
                    c.onRemove(screen);
                }
            });
    public final Event<ScreenEvents.BeforeExtract> beforeExtract = beforeExtractEvent();
    public final Event<ScreenEvents.AfterBackground> afterBackground = afterBackgroundEvent();
    public final Event<ScreenEvents.AfterForeground> afterForeground = afterForegroundEvent();
    public final Event<ScreenEvents.AfterExtract> afterExtract = afterExtractEvent();
    public final Event<ScreenEvents.BeforeTick> beforeTick = EventFactory.createArrayBacked(ScreenEvents.BeforeTick.class,
            callbacks -> screen -> {
                for (ScreenEvents.BeforeTick c : callbacks) {
                    c.beforeTick(screen);
                }
            });
    public final Event<ScreenEvents.AfterTick> afterTick = EventFactory.createArrayBacked(ScreenEvents.AfterTick.class,
            callbacks -> screen -> {
                for (ScreenEvents.AfterTick c : callbacks) {
                    c.afterTick(screen);
                }
            });

    // the keyboard's, each as Fabric's ScreenEventFactory makes it: an Allow stops at the first no
    public final Event<ScreenKeyboardEvents.AllowKeyPress> allowKeyPress = EventFactory.createArrayBacked(
            ScreenKeyboardEvents.AllowKeyPress.class, callbacks -> (screen, event) -> {
                for (ScreenKeyboardEvents.AllowKeyPress c : callbacks) {
                    if (!c.allowKeyPress(screen, event)) {
                        return false;
                    }
                }
                return true;
            });
    public final Event<ScreenKeyboardEvents.BeforeKeyPress> beforeKeyPress = EventFactory.createArrayBacked(
            ScreenKeyboardEvents.BeforeKeyPress.class, callbacks -> (screen, event) -> {
                for (ScreenKeyboardEvents.BeforeKeyPress c : callbacks) {
                    c.beforeKeyPress(screen, event);
                }
            });
    public final Event<ScreenKeyboardEvents.AfterKeyPress> afterKeyPress = EventFactory.createArrayBacked(
            ScreenKeyboardEvents.AfterKeyPress.class, callbacks -> (screen, event) -> {
                for (ScreenKeyboardEvents.AfterKeyPress c : callbacks) {
                    c.afterKeyPress(screen, event);
                }
            });
    public final Event<ScreenKeyboardEvents.AllowKeyRelease> allowKeyRelease = EventFactory.createArrayBacked(
            ScreenKeyboardEvents.AllowKeyRelease.class, callbacks -> (screen, event) -> {
                for (ScreenKeyboardEvents.AllowKeyRelease c : callbacks) {
                    if (!c.allowKeyRelease(screen, event)) {
                        return false;
                    }
                }
                return true;
            });
    public final Event<ScreenKeyboardEvents.BeforeKeyRelease> beforeKeyRelease = EventFactory.createArrayBacked(
            ScreenKeyboardEvents.BeforeKeyRelease.class, callbacks -> (screen, event) -> {
                for (ScreenKeyboardEvents.BeforeKeyRelease c : callbacks) {
                    c.beforeKeyRelease(screen, event);
                }
            });
    public final Event<ScreenKeyboardEvents.AfterKeyRelease> afterKeyRelease = EventFactory.createArrayBacked(
            ScreenKeyboardEvents.AfterKeyRelease.class, callbacks -> (screen, event) -> {
                for (ScreenKeyboardEvents.AfterKeyRelease c : callbacks) {
                    c.afterKeyRelease(screen, event);
                }
            });
    public final Event<ScreenKeyboardEvents.AllowCharType> allowCharType = EventFactory.createArrayBacked(
            ScreenKeyboardEvents.AllowCharType.class, callbacks -> (screen, event) -> {
                for (ScreenKeyboardEvents.AllowCharType c : callbacks) {
                    if (!c.allowCharType(screen, event)) {
                        return false;
                    }
                }
                return true;
            });
    public final Event<ScreenKeyboardEvents.BeforeCharType> beforeCharType = EventFactory.createArrayBacked(
            ScreenKeyboardEvents.BeforeCharType.class, callbacks -> (screen, event) -> {
                for (ScreenKeyboardEvents.BeforeCharType c : callbacks) {
                    c.beforeCharType(screen, event);
                }
            });
    public final Event<ScreenKeyboardEvents.AfterCharType> afterCharType = EventFactory.createArrayBacked(
            ScreenKeyboardEvents.AfterCharType.class, callbacks -> (screen, event) -> {
                for (ScreenKeyboardEvents.AfterCharType c : callbacks) {
                    c.afterCharType(screen, event);
                }
            });

    // the mouse's: an After is told whether the screen, or a listener before it, consumed the input,
    // and the answer is whether any listener did (Fabric's: consumed |= after(..., consumed | given))
    public final Event<ScreenMouseEvents.AllowMouseClick> allowMouseClick = EventFactory.createArrayBacked(
            ScreenMouseEvents.AllowMouseClick.class, callbacks -> (screen, event) -> {
                for (ScreenMouseEvents.AllowMouseClick c : callbacks) {
                    if (!c.allowMouseClick(screen, event)) {
                        return false;
                    }
                }
                return true;
            });
    public final Event<ScreenMouseEvents.BeforeMouseClick> beforeMouseClick = EventFactory.createArrayBacked(
            ScreenMouseEvents.BeforeMouseClick.class, callbacks -> (screen, event) -> {
                for (ScreenMouseEvents.BeforeMouseClick c : callbacks) {
                    c.beforeMouseClick(screen, event);
                }
            });
    public final Event<ScreenMouseEvents.AfterMouseClick> afterMouseClick = EventFactory.createArrayBacked(
            ScreenMouseEvents.AfterMouseClick.class, callbacks -> (screen, event, consumed) -> {
                boolean result = false;
                for (ScreenMouseEvents.AfterMouseClick c : callbacks) {
                    result |= c.afterMouseClick(screen, event, result | consumed);
                }
                return result;
            });
    public final Event<ScreenMouseEvents.AllowMouseRelease> allowMouseRelease = EventFactory.createArrayBacked(
            ScreenMouseEvents.AllowMouseRelease.class, callbacks -> (screen, event) -> {
                for (ScreenMouseEvents.AllowMouseRelease c : callbacks) {
                    if (!c.allowMouseRelease(screen, event)) {
                        return false;
                    }
                }
                return true;
            });
    public final Event<ScreenMouseEvents.BeforeMouseRelease> beforeMouseRelease = EventFactory.createArrayBacked(
            ScreenMouseEvents.BeforeMouseRelease.class, callbacks -> (screen, event) -> {
                for (ScreenMouseEvents.BeforeMouseRelease c : callbacks) {
                    c.beforeMouseRelease(screen, event);
                }
            });
    public final Event<ScreenMouseEvents.AfterMouseRelease> afterMouseRelease = EventFactory.createArrayBacked(
            ScreenMouseEvents.AfterMouseRelease.class, callbacks -> (screen, event, consumed) -> {
                boolean result = false;
                for (ScreenMouseEvents.AfterMouseRelease c : callbacks) {
                    result |= c.afterMouseRelease(screen, event, result | consumed);
                }
                return result;
            });
    public final Event<ScreenMouseEvents.AllowMouseDrag> allowMouseDrag = EventFactory.createArrayBacked(
            ScreenMouseEvents.AllowMouseDrag.class, callbacks -> (screen, event, dx, dy) -> {
                for (ScreenMouseEvents.AllowMouseDrag c : callbacks) {
                    if (!c.allowMouseDrag(screen, event, dx, dy)) {
                        return false;
                    }
                }
                return true;
            });
    public final Event<ScreenMouseEvents.BeforeMouseDrag> beforeMouseDrag = EventFactory.createArrayBacked(
            ScreenMouseEvents.BeforeMouseDrag.class, callbacks -> (screen, event, dx, dy) -> {
                for (ScreenMouseEvents.BeforeMouseDrag c : callbacks) {
                    c.beforeMouseDrag(screen, event, dx, dy);
                }
            });
    public final Event<ScreenMouseEvents.AfterMouseDrag> afterMouseDrag = EventFactory.createArrayBacked(
            ScreenMouseEvents.AfterMouseDrag.class, callbacks -> (screen, event, dx, dy, consumed) -> {
                boolean result = false;
                for (ScreenMouseEvents.AfterMouseDrag c : callbacks) {
                    result |= c.afterMouseDrag(screen, event, dx, dy, result | consumed);
                }
                return result;
            });
    public final Event<ScreenMouseEvents.AllowMouseScroll> allowMouseScroll = EventFactory.createArrayBacked(
            ScreenMouseEvents.AllowMouseScroll.class, callbacks -> (screen, x, y, h, v) -> {
                for (ScreenMouseEvents.AllowMouseScroll c : callbacks) {
                    if (!c.allowMouseScroll(screen, x, y, h, v)) {
                        return false;
                    }
                }
                return true;
            });
    public final Event<ScreenMouseEvents.BeforeMouseScroll> beforeMouseScroll = EventFactory.createArrayBacked(
            ScreenMouseEvents.BeforeMouseScroll.class, callbacks -> (screen, x, y, h, v) -> {
                for (ScreenMouseEvents.BeforeMouseScroll c : callbacks) {
                    c.beforeMouseScroll(screen, x, y, h, v);
                }
            });
    public final Event<ScreenMouseEvents.AfterMouseScroll> afterMouseScroll = EventFactory.createArrayBacked(
            ScreenMouseEvents.AfterMouseScroll.class, callbacks -> (screen, x, y, h, v, consumed) -> {
                boolean result = false;
                for (ScreenMouseEvents.AfterMouseScroll c : callbacks) {
                    result |= c.afterMouseScroll(screen, x, y, h, v, result | consumed);
                }
                return result;
            });

    private Scenes() {
    }

    /** The screen's events; a screen never initialized gets them now (Fabric would throw). */
    public static synchronized Scenes of(Screen screen) {
        return ALL.computeIfAbsent(screen, s -> new Scenes());
    }

    private static synchronized Scenes peek(Object screen) {
        return ALL.get(screen);
    }

    // --- the hooks -----------------------------------------------------------------------------------

    /** {@code Screen.init(II)} and {@code resize}, first: new events, then {@code BEFORE_INIT}. */
    static void beforeInit(Object screen, Object width, Object height) {
        synchronized (Scenes.class) {
            ALL.put((Screen) screen, new Scenes());
        }
        ScreenEvents.BEFORE_INIT.invoker().beforeInit(Minecraft.getInstance(), (Screen) screen, (Integer) width, (Integer) height);
    }

    /** ... and last: {@code AFTER_INIT}. */
    static void afterInit(Object screen, Object width, Object height) {
        ScreenEvents.AFTER_INIT.invoker().afterInit(Minecraft.getInstance(), (Screen) screen, (Integer) width, (Integer) height);
    }

    /** The screen being ticked: the one told before its tick is the one told after, as Fabric's {@code tickingScreen}. */
    private static Screen ticking;

    /**
     * Around the {@code Gui}'s tick of its screen, and the loading screen's in {@code doWorldLoad}:
     * before, the {@code Gui}'s screen of the moment; after, that same screen, whatever the tick did.
     */
    static void tick(Object gui, boolean before) {
        Screen screen;
        if (before) {
            screen = ((Gui) gui).screen();
            ticking = screen;
        } else {
            screen = ticking;
            ticking = null;
        }
        Scenes s = screen == null ? null : peek(screen);
        if (s != null) {
            if (before) {
                s.beforeTick.invoker().beforeTick(screen);
            } else {
                s.afterTick.invoker().afterTick(screen);
            }
        }
    }

    /** The {@code Gui}'s screen, just told it's removed: still the {@code Gui}'s, about to be replaced. */
    static void removed(Object gui) {
        Screen screen = ((Gui) gui).screen();
        Scenes s = screen == null ? null : peek(screen);
        if (s != null) {
            s.remove.invoker().onRemove(screen);
        }
    }

    // --- the keyboard and the mouse: around the KeyboardHandler's and MouseHandler's calls of the screen's own --------
    // As Fabric's: a screen that isn't null is asked its Allow (a no consumes the input: the screen isn't
    // called, the answer is true), then told Before; the screen's own answer; then After, to the screen
    // given, whatever the screen did meanwhile. A screen never initialized has no events (Fabric throws).

    static Object keyPressed(Object screen, Object event, Redirect.Call2<Object, Object, Object> original) {
        Scenes s = screen == null ? null : peek(screen);
        Screen sc = (Screen) screen;
        net.minecraft.client.input.KeyEvent e = (net.minecraft.client.input.KeyEvent) event;
        if (s != null) {
            if (!s.allowKeyPress.invoker().allowKeyPress(sc, e)) {
                return true;
            }
            s.beforeKeyPress.invoker().beforeKeyPress(sc, e);
        }
        Object r = original.call(screen, event);
        if (s != null) {
            s.afterKeyPress.invoker().afterKeyPress(sc, e);
        }
        return r;
    }

    static Object keyReleased(Object screen, Object event, Redirect.Call2<Object, Object, Object> original) {
        Scenes s = screen == null ? null : peek(screen);
        Screen sc = (Screen) screen;
        net.minecraft.client.input.KeyEvent e = (net.minecraft.client.input.KeyEvent) event;
        if (s != null) {
            if (!s.allowKeyRelease.invoker().allowKeyRelease(sc, e)) {
                return true;
            }
            s.beforeKeyRelease.invoker().beforeKeyRelease(sc, e);
        }
        Object r = original.call(screen, event);
        if (s != null) {
            s.afterKeyRelease.invoker().afterKeyRelease(sc, e);
        }
        return r;
    }

    static Object charTyped(Object screen, Object event, Redirect.Call2<Object, Object, Object> original) {
        Scenes s = screen == null ? null : peek(screen);
        Screen sc = (Screen) screen;
        net.minecraft.client.input.CharacterEvent e = (net.minecraft.client.input.CharacterEvent) event;
        if (s != null) {
            if (!s.allowCharType.invoker().allowCharType(sc, e)) {
                return true;
            }
            s.beforeCharType.invoker().beforeCharType(sc, e);
        }
        Object r = original.call(screen, event);
        if (s != null) {
            s.afterCharType.invoker().afterCharType(sc, e);
        }
        return r;
    }

    static Object mouseClicked(Object screen, Object event, Object doubleClick, Redirect.Call3<Object, Object, Object, Object> original) {
        Scenes s = screen == null ? null : peek(screen);
        Screen sc = (Screen) screen;
        net.minecraft.client.input.MouseButtonEvent e = (net.minecraft.client.input.MouseButtonEvent) event;
        if (s != null) {
            if (!s.allowMouseClick.invoker().allowMouseClick(sc, e)) {
                return true;
            }
            s.beforeMouseClick.invoker().beforeMouseClick(sc, e);
        }
        boolean consumed = (Boolean) original.call(screen, event, doubleClick);
        if (s != null) {
            consumed |= s.afterMouseClick.invoker().afterMouseClick(sc, e, consumed);
        }
        return consumed;
    }

    static Object mouseReleased(Object screen, Object event, Redirect.Call2<Object, Object, Object> original) {
        Scenes s = screen == null ? null : peek(screen);
        Screen sc = (Screen) screen;
        net.minecraft.client.input.MouseButtonEvent e = (net.minecraft.client.input.MouseButtonEvent) event;
        if (s != null) {
            if (!s.allowMouseRelease.invoker().allowMouseRelease(sc, e)) {
                return true;
            }
            s.beforeMouseRelease.invoker().beforeMouseRelease(sc, e);
        }
        boolean consumed = (Boolean) original.call(screen, event);
        if (s != null) {
            consumed |= s.afterMouseRelease.invoker().afterMouseRelease(sc, e, consumed);
        }
        return consumed;
    }

    static Object mouseDragged(Object screen, Object event, Object dx, Object dy,
                               Redirect.Call4<Object, Object, Object, Object, Object> original) {
        Scenes s = screen == null ? null : peek(screen);
        Screen sc = (Screen) screen;
        net.minecraft.client.input.MouseButtonEvent e = (net.minecraft.client.input.MouseButtonEvent) event;
        double x = (Double) dx;
        double y = (Double) dy;
        if (s != null) {
            if (!s.allowMouseDrag.invoker().allowMouseDrag(sc, e, x, y)) {
                return true;
            }
            s.beforeMouseDrag.invoker().beforeMouseDrag(sc, e, x, y);
        }
        boolean consumed = (Boolean) original.call(screen, event, dx, dy);
        if (s != null) {
            consumed |= s.afterMouseDrag.invoker().afterMouseDrag(sc, e, x, y, consumed);
        }
        return consumed;
    }

    static Object mouseScrolled(Object screen, Object mx, Object my, Object h, Object v,
                                Redirect.Call5<Object, Object, Object, Object, Object, Object> original) {
        Scenes s = screen == null ? null : peek(screen);
        Screen sc = (Screen) screen;
        double x = (Double) mx;
        double y = (Double) my;
        double horizontal = (Double) h;
        double vertical = (Double) v;
        if (s != null) {
            if (!s.allowMouseScroll.invoker().allowMouseScroll(sc, x, y, horizontal, vertical)) {
                return true;
            }
            s.beforeMouseScroll.invoker().beforeMouseScroll(sc, x, y, horizontal, vertical);
        }
        boolean consumed = (Boolean) original.call(screen, mx, my, h, v);
        if (s != null) {
            consumed |= s.afterMouseScroll.invoker().afterMouseScroll(sc, x, y, horizontal, vertical, consumed);
        }
        return consumed;
    }

    // The drawing events, made by methods of their own: their shapes change with the game (26.4's
    // lose the mouse and the tick delta, as the game's screens did), and a fallback makes 26.4's.

    private static Event<ScreenEvents.BeforeExtract> beforeExtractEvent() {
        return EventFactory.createArrayBacked(ScreenEvents.BeforeExtract.class,
                callbacks -> (screen, g, x, y, delta) -> {
                    for (ScreenEvents.BeforeExtract c : callbacks) {
                        c.beforeExtract(screen, g, x, y, delta);
                    }
                });
    }

    private static Event<ScreenEvents.AfterBackground> afterBackgroundEvent() {
        return EventFactory.createArrayBacked(ScreenEvents.AfterBackground.class,
                callbacks -> (screen, g, x, y, delta) -> {
                    for (ScreenEvents.AfterBackground c : callbacks) {
                        c.afterBackground(screen, g, x, y, delta);
                    }
                });
    }

    private static Event<ScreenEvents.AfterForeground> afterForegroundEvent() {
        return EventFactory.createArrayBacked(ScreenEvents.AfterForeground.class,
                callbacks -> (screen, g, x, y, delta) -> {
                    for (ScreenEvents.AfterForeground c : callbacks) {
                        c.afterForeground(screen, g, x, y, delta);
                    }
                });
    }

    private static Event<ScreenEvents.AfterExtract> afterExtractEvent() {
        return EventFactory.createArrayBacked(ScreenEvents.AfterExtract.class,
                callbacks -> (screen, g, x, y, delta) -> {
                    for (ScreenEvents.AfterExtract c : callbacks) {
                        c.afterExtract(screen, g, x, y, delta);
                    }
                });
    }

    /**
     * One of the drawing events, {@code when} 0 to 3: before, after the background, after the foreground,
     * after; 4, after the foreground as the screen's own drawing says it, which a container screen doesn't (it
     * says so inside its own, after its contents: Fabric's ScreenMixin and AbstractContainerScreenMixin).
     * A screen never initialized has none (Fabric would throw); nor has the game's null.
     */
    static void extract(int when, Object screen, Object graphics, Object x, Object y, Object delta) {
        if (when == 4) {
            // the screen's own drawing's foreground: a container screen's is told inside its drawing (Fabric's too)
            if (screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen) {
                return;
            }
            when = 2;
        }
        Scenes s = screen == null ? null : peek(screen);
        if (s == null) {
            return;
        }
        Screen sc = (Screen) screen;
        GuiGraphicsExtractor g = (GuiGraphicsExtractor) graphics;
        int mx = (Integer) x;
        int my = (Integer) y;
        float d = (Float) delta;
        switch (when) {
            case 0 -> s.beforeExtract.invoker().beforeExtract(sc, g, mx, my, d);
            case 1 -> s.afterBackground.invoker().afterBackground(sc, g, mx, my, d);
            case 2 -> s.afterForeground.invoker().afterForeground(sc, g, mx, my, d);
            default -> s.afterExtract.invoker().afterExtract(sc, g, mx, my, d);
        }
    }

    // --- the widgets ---------------------------------------------------------------------------------

    private static final Field RENDERABLES = field("renderables", true);
    private static final Field CHILDREN = field("children", true);
    private static final Field NARRATABLES = field("narratables", true);
    /** What's ticked of the screen's widgets: 26.4's screens have it, 26.3's don't. */
    private static final Field UPDATABLES = field("updatables", false);
    private static final Field MINECRAFT = field("minecraft", true);

    private static Field field(String name, boolean needed) {
        try {
            Field f = Screen.class.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (NoSuchFieldException e) {
            if (!needed) {
                return null;
            }
            throw new IllegalStateException("Miracle Embroidery: the game's Screen has no " + name, e);
        } catch (RuntimeException e) {
            throw new IllegalStateException("Miracle Embroidery: the game's Screen's " + name + " can't be read", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> list(Field f, Screen screen) {
        try {
            return f == null ? null : (List<T>) f.get(screen);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The screen's own Minecraft (Fabric's accessor of its field): null only for a screen made without one. */
    public static Minecraft minecraft(Screen screen) {
        try {
            return (Minecraft) MINECRAFT.get(screen);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The screen's widgets: one list until the screen is initialized again (Fabric's, made anew then too). */
    private List<AbstractWidget> widgets;

    /** The screen's widgets as one list: what's drawn of them, in order; a change reaches all of its lists. */
    public static List<AbstractWidget> widgets(Screen screen) {
        Scenes s = of(screen);
        synchronized (s) {
            if (s.widgets == null) {
                s.widgets = new Widgets(list(RENDERABLES, screen), list(NARRATABLES, screen), list(CHILDREN, screen),
                        list(UPDATABLES, screen));
            }
            return s.widgets;
        }
    }

    /**
     * Fabric API's ButtonList, read from its jar and done the same way: the widgets among what's drawn;
     * a widget set, added or removed goes into (or out of) what's drawn, narrated, listened to and ticked
     * (an {@code Updatable}, where the game ticks them), next to the widget it's put before.
     */
    private static final class Widgets extends AbstractList<AbstractWidget> {
        private final List<Renderable> renderables;
        private final List<NarratableEntry> narratables;
        private final List<GuiEventListener> children;
        private final List<Object> updatables;

        Widgets(List<Renderable> renderables, List<NarratableEntry> narratables, List<GuiEventListener> children, List<Object> updatables) {
            this.renderables = renderables;
            this.narratables = narratables;
            this.children = children;
            this.updatables = updatables;
        }

        @Override
        public AbstractWidget get(int index) {
            int left = index;
            for (Renderable r : renderables) {
                if (r instanceof AbstractWidget w) {
                    if (left == 0) {
                        return w;
                    }
                    left--;
                }
            }
            throw new IndexOutOfBoundsException(String.format("Index: %d, Size: %d", index, size()));
        }

        @Override
        public AbstractWidget set(int index, AbstractWidget widget) {
            AbstractWidget old = get(index);
            renderables.set(renderables.indexOf(old), widget);
            int n = narratables.indexOf(old);
            if (n >= 0) {
                narratables.set(n, widget);
            }
            int c = children.indexOf(old);
            if (c < 0) {
                return old;
            }
            children.set(c, widget);
            if (updatables != null) {
                if (isUpdatable(old)) {
                    updatables.remove(old);
                }
                if (isUpdatable(widget)) {
                    updatables.add(widget);
                }
            }
            return old;
        }

        @Override
        public void add(int index, AbstractWidget widget) {
            int at = indexOfWidget(widget);
            if (at >= 0) {
                renderables.remove(widget);
                if (at < index) {
                    index--;
                }
            }
            if (index > size()) {
                throw new IndexOutOfBoundsException(String.format("Index: %d, Size: %d", index, size()));
            }
            narratables.remove(widget);
            children.remove(widget);
            if (updatables != null) {
                updatables.remove(widget);
            }
            if (index == size()) {
                renderables.add(widget);
                narratables.add(widget);
                children.add(widget);
            } else {
                AbstractWidget next = get(index);
                renderables.add(at(renderables, next), widget);
                narratables.add(at(narratables, next), widget);
                children.add(at(children, next), widget);
            }
            if (updatables != null && isUpdatable(widget)) {
                updatables.add(widget);
            }
        }

        private static int at(List<?> list, Object next) {
            int k = list.indexOf(next);
            return k >= 0 ? k : list.size();
        }

        private int indexOfWidget(AbstractWidget widget) {
            int i = 0;
            for (Renderable r : renderables) {
                if (r instanceof AbstractWidget w) {
                    if (w == widget) {
                        return i;
                    }
                    i++;
                }
            }
            return -1;
        }

        @Override
        public AbstractWidget remove(int index) {
            AbstractWidget old = get(index);
            renderables.remove(old);
            narratables.remove(old);
            children.remove(old);
            if (updatables != null) {
                updatables.remove(old);
            }
            return old;
        }

        @Override
        public int size() {
            int n = 0;
            for (Renderable r : renderables) {
                if (r instanceof AbstractWidget) {
                    n++;
                }
            }
            return n;
        }

        /** The game's Updatable, where it has one (26.4): 26.3's screens tick no widgets of theirs. */
        private static boolean isUpdatable(Object widget) {
            return UPDATABLE != null && UPDATABLE.isInstance(widget);
        }
    }

    private static final Class<?> UPDATABLE = updatable();

    private static Class<?> updatable() {
        try {
            return Class.forName("net.minecraft.client.gui.components.Updatable", false, Screen.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            return null;
        }
    }
}
