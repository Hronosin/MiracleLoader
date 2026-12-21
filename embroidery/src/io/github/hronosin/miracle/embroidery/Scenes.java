package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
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
 * Screens, for Fabric API's screen events ({@link ScreenEvents}): each screen's own events, made
 * anew when it's initialized, and its widgets as one list ({@code Screens.getWidgets}). Its hooks
 * are what {@link Stitches} stitches into the game's {@code Screen} and {@code Gui}.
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

    /** Around the {@code Gui}'s tick of its screen. */
    static void tick(Object gui, boolean before) {
        Screen screen = ((Gui) gui).screen();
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

    /** Drawing: 0 before, 1 after the background, 2 after the foreground, 3 after all. */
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

    /** One of the drawing events, {@code when} 0 to 3: before, after the background, after the foreground, after. */
    static void extract(int when, Object screen, Object graphics, Object x, Object y, Object delta) {
        Scenes s = peek(screen);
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

    private static final Field RENDERABLES = field("renderables");
    private static final Field CHILDREN = field("children");
    private static final Field NARRATABLES = field("narratables");

    private static Field field(String name) {
        try {
            Field f = Screen.class.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Miracle Embroidery: the game's Screen has no " + name, e);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> list(Field f, Screen screen) {
        try {
            return (List<T>) f.get(screen);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The screen's widgets as one list: what's drawn of them, in order; a change reaches all three of its lists. */
    public static List<AbstractWidget> widgets(Screen screen) {
        return new Widgets(list(RENDERABLES, screen), list(CHILDREN, screen), list(NARRATABLES, screen));
    }

    private static final class Widgets extends AbstractList<AbstractWidget> {
        private final List<Renderable> drawn;
        private final List<GuiEventListener> children;
        private final List<NarratableEntry> narrated;

        Widgets(List<Renderable> drawn, List<GuiEventListener> children, List<NarratableEntry> narrated) {
            this.drawn = drawn;
            this.children = children;
            this.narrated = narrated;
        }

        /** Where the index-th widget is among what's drawn; the end for one past the last. */
        private int at(int index) {
            int seen = 0;
            for (int i = 0; i < drawn.size(); i++) {
                if (drawn.get(i) instanceof AbstractWidget && seen++ == index) {
                    return i;
                }
            }
            if (index == seen) {
                return drawn.size();
            }
            throw new IndexOutOfBoundsException("a screen with " + seen + " widget(s) has no widget " + index);
        }

        @Override
        public AbstractWidget get(int index) {
            int i = at(index);
            if (i == drawn.size()) {
                throw new IndexOutOfBoundsException(index);
            }
            return (AbstractWidget) drawn.get(i);
        }

        @Override
        public int size() {
            int n = 0;
            for (Renderable r : drawn) {
                if (r instanceof AbstractWidget) {
                    n++;
                }
            }
            return n;
        }

        @Override
        public AbstractWidget set(int index, AbstractWidget widget) {
            int i = at(index);
            AbstractWidget old = (AbstractWidget) drawn.set(i, widget);
            swap(children, old, widget);
            swap(narrated, old, widget);
            return old;
        }

        @Override
        public void add(int index, AbstractWidget widget) {
            int i = at(index);
            AbstractWidget next = i < drawn.size() ? (AbstractWidget) drawn.get(i) : null;
            drawn.add(i, widget);
            insert(children, next, widget);
            insert(narrated, next, widget);
        }

        @Override
        public AbstractWidget remove(int index) {
            int i = at(index);
            AbstractWidget old = (AbstractWidget) drawn.remove(i);
            children.remove(old);
            narrated.remove(old);
            return old;
        }

        private static <T> void swap(List<T> list, Object old, T widget) {
            int k = list.indexOf(old);
            if (k >= 0) {
                list.set(k, widget);
            } else {
                list.add(widget);
            }
        }

        private static <T> void insert(List<T> list, Object before, T widget) {
            int k = before == null ? -1 : list.indexOf(before);
            if (k >= 0) {
                list.add(k, widget);
            } else {
                list.add(widget);
            }
        }
    }
}
