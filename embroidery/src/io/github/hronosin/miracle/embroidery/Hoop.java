package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The HUD, as an embroidery hoop holds it: mods' elements stitched under everything, over
 * everything, or right before or after an element (the game's, or another mod's, which then
 * brings its own along).
 */
public final class Hoop {

    private record Stitch(Identifier id, HudElement element) {
    }

    private static final List<Stitch> FIRST = new CopyOnWriteArrayList<>();
    private static final List<Stitch> LAST = new CopyOnWriteArrayList<>();
    private static final Map<Identifier, List<Stitch>> BEFORE = new ConcurrentHashMap<>();
    private static final Map<Identifier, List<Stitch>> AFTER = new ConcurrentHashMap<>();
    private static final Set<Identifier> IDS = new HashSet<>();

    private Hoop() {
    }

    /** {@code anchor} null: first ({@code before}) or last. */
    public static synchronized void add(Identifier id, HudElement element, Identifier anchor, boolean before) {
        if (id == null || element == null) {
            throw new NullPointerException("a HUD element needs an id and itself");
        }
        if (!IDS.add(id)) {
            throw new IllegalArgumentException("A HUD element " + id + " is there already");
        }
        Stitch s = new Stitch(id, element);
        if (anchor == null) {
            (before ? FIRST : LAST).add(s);
        } else {
            (before ? BEFORE : AFTER).computeIfAbsent(anchor, k -> new CopyOnWriteArrayList<>()).add(s);
        }
    }

    static void first(Object graphics) {
        all(FIRST, (GuiGraphicsExtractor) graphics);
    }

    static void last(Object graphics) {
        all(LAST, (GuiGraphicsExtractor) graphics);
    }

    private static final Map<String, Identifier> VANILLA = new ConcurrentHashMap<>();

    private static Identifier vanilla(String path) {
        return VANILLA.computeIfAbsent(path, Identifier::withDefaultNamespace);
    }

    /** Before the game's element {@code minecraft:<path>} is drawn. */
    static void before(String path, Object graphics) {
        List<Stitch> l = BEFORE.get(vanilla(path));
        if (l != null) {
            all(l, (GuiGraphicsExtractor) graphics);
        }
    }

    static void after(String path, Object graphics) {
        List<Stitch> l = AFTER.get(vanilla(path));
        if (l != null) {
            all(l, (GuiGraphicsExtractor) graphics);
        }
    }

    private static void all(List<Stitch> stitches, GuiGraphicsExtractor g) {
        if (stitches.isEmpty()) {
            return;
        }
        var delta = Minecraft.getInstance().getDeltaTracker();
        for (Stitch s : stitches) {
            List<Stitch> b = BEFORE.get(s.id());
            if (b != null) {
                all(b, g);
            }
            draw(s.element(), g, delta);
            List<Stitch> a = AFTER.get(s.id());
            if (a != null) {
                all(a, g);
            }
        }
    }

    /** One element drawn. 26.4's HudElement updates with the delta and draws without it: a fallback. */
    private static void draw(HudElement element, GuiGraphicsExtractor g, net.minecraft.client.DeltaTracker delta) {
        element.extractRenderState(g, delta);
    }

    /** What's in the hoop: for the log. */
    static List<String> ids() {
        List<String> out = new ArrayList<>();
        synchronized (Hoop.class) {
            IDS.forEach(i -> out.add(i.toString()));
        }
        return out;
    }
}
