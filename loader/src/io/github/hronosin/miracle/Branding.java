package io.github.hronosin.miracle;

import io.github.hronosin.miracle.api.Marginalia;
import io.github.hronosin.miracle.api.Mods;
import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;
import io.github.hronosin.miracle.rgct.TransformRegistry;

/**
 * What the game says it runs (since 1.42): its brand is {@code miracle}, the client's and the
 * server's, as Fabric's is {@code fabric}, so a client knows the server isn't vanilla (JEI asks).
 * Installed before the mods' transforms, under the name {@code miracle}.
 * {@code -Dmiracle.brand=vanilla} (or any word) for another.
 *
 * <p>The title screen's bottom lines (since 1.53.0), a column at the left, from the top: Mojang's
 * copyright (moved from the bottom right, still the button for the credits), the game's own version
 * line as it draws it, MiracleLoader's version, and a line for each thing running alongside (OPWGB:
 * "FabricMC via OPWGB", see {@link Mods#alongside}). The bottom right corner is {@link Marginalia}'s.
 * Before 1.53.0 all of it was one line, which ran into the copyright on a narrow window.
 */
@io.github.hronosin.miracle.api.Internal
public final class Branding {

    static final String ID = "miracle";

    private Branding() {
    }

    /** The brand: {@code miracle}, unless {@code -Dmiracle.brand} says. */
    public static String brand() {
        return System.getProperty("miracle.brand", ID);
    }

    /** One line of the title screen's text, in its pixels. */
    static final int LINE = 10;

    /** The lines under the game's version line, top to bottom: ours, then each thing alongside. */
    public static java.util.List<String> below() {
        java.util.List<String> lines = new java.util.ArrayList<>();
        lines.add("MiracleLoader " + MiracleMain.VERSION);
        lines.addAll(Mods.alongside());
        return lines;
    }

    private static java.lang.ref.WeakReference<Object> screen = new java.lang.ref.WeakReference<>(null);
    private static java.lang.ref.WeakReference<Object> copyright = new java.lang.ref.WeakReference<>(null);
    private static volatile int copyrightWidth;
    private static volatile Layout layout;

    /** {@code init} runs when a title screen opens and again on each resize: a new screen asks Marginalia again. */
    static void opened(Object titleScreen) {
        if (screen.get() != titleScreen) {
            screen = new java.lang.ref.WeakReference<>(titleScreen);
            Marginalia.refresh();
        }
        layout = null;
    }

    /** The copyright button as {@code init} makes it: kept, to be moved where the layout puts it. */
    static Object copyrightMade(Object button, int width) {
        copyright = new java.lang.ref.WeakReference<>(button);
        copyrightWidth = width;
        layout = null;
        return button;
    }

    /** A widget's box, in the screen's pixels. */
    record Box(int x, int y, int right, int bottom) {
    }

    /**
     * Where everything goes. {@code left} bottom row first (null: the row is free on the left);
     * {@code copyrightRow} the left column's row of the copyright, or -1 for the bottom right;
     * {@code note} the corner's lines, top first, whose bottom one is in row {@code noteRow}.
     */
    record Layout(Object key, java.util.List<String> left, int copyrightRow, java.util.List<String> note, int noteRow) {
    }

    /**
     * The layout for a screen of {@code width} by {@code height} whose widgets are {@code boxes}:
     * the first of these whose lines all fit beside the widgets, each line in its own row, 10
     * pixels apart from the bottom. As drawn, from the top: (1) the copyright, the game's line,
     * ours, what's alongside; (2) the same without the copyright, which stays at the bottom right
     * where the game put it; (3) the game's line at the bottom and ours over it, where a narrow
     * window leaves room beside the buttons only for shorter lines; (4) all of it in one line.
     * The corner's note then gets the rows on the right that are free, from the bottom (over the
     * copyright when it's there), four at most, each at least 40 pixels wide. Public for the tests.
     */
    public static Layout layout(int width, int height, java.util.List<Box> boxes, java.util.function.ToIntFunction<String> textWidth,
                                String game, java.util.List<String> below, String copyrightText, int copyrightWidth, String note) {
        java.util.function.IntUnaryOperator leftLimit = row -> {
            int top = height - LINE - LINE * row;
            int limit = width;
            for (Box b : boxes) {
                if (b.y() < top + LINE - 1 && b.bottom() > top - 1) {
                    limit = Math.min(limit, b.x() - 4);
                }
            }
            return limit;
        };
        java.util.function.IntUnaryOperator rightStart = row -> {
            int top = height - LINE - LINE * row;
            int start = 0;
            for (Box b : boxes) {
                if (b.y() < top + LINE - 1 && b.bottom() > top - 1) {
                    start = Math.max(start, b.right() + 4);
                }
            }
            return start;
        };
        java.util.List<String> reversed = new java.util.ArrayList<>(below);
        java.util.Collections.reverse(reversed);
        java.util.List<java.util.List<String>> tries = new java.util.ArrayList<>();
        java.util.List<String> full = new java.util.ArrayList<>(reversed);
        full.add(game);
        java.util.List<String> withCopyright = new java.util.ArrayList<>(full);
        withCopyright.add(copyrightText);
        java.util.List<String> gameFirst = new java.util.ArrayList<>();
        gameFirst.add(game);
        gameFirst.addAll(below);
        tries.add(withCopyright);
        tries.add(full);
        tries.add(gameFirst);
        java.util.List<String> left = null;
        int copyrightRow = -1;
        int copyrightLeft = width - copyrightWidth - 2; // where the game put it
        for (int t = 0; t < tries.size() && left == null; t++) {
            java.util.List<String> lines = tries.get(t);
            boolean ok = true;
            for (int row = 0; row < lines.size() && ok; row++) {
                String line = lines.get(row);
                int w = line == copyrightText ? copyrightWidth : textWidth.applyAsInt(line);
                ok = 2 + w <= leftLimit.applyAsInt(row) && (t == 0 || row > 0 || 2 + w + 4 <= copyrightLeft);
            }
            if (ok) {
                left = lines;
                copyrightRow = t == 0 ? lines.size() - 1 : -1;
            }
        }
        if (left == null) {
            left = java.util.List.of(game + " · " + String.join(" · ", below));
        }
        int noteRow = copyrightRow >= 0 ? 0 : 1;
        java.util.List<Integer> room = new java.util.ArrayList<>();
        for (int row = noteRow; row < noteRow + 4; row++) {
            int leftEdge = 0;
            if (row < left.size()) {
                String line = left.get(row);
                leftEdge = 2 + (row == copyrightRow ? copyrightWidth : textWidth.applyAsInt(line)) + 12;
            }
            int avail = Math.min(width - 2 - Math.max(leftEdge, rightStart.applyAsInt(row)), width / 2 - 4);
            if (avail < 40) {
                break;
            }
            room.add(avail);
        }
        java.util.List<String> noteLines = java.util.List.of();
        if (note != null && !room.isEmpty()) {
            int narrowest = Integer.MAX_VALUE;
            for (int k = 1; k <= room.size(); k++) {
                narrowest = Math.min(narrowest, room.get(k - 1));
                java.util.List<String> lines = wrap(note, narrowest, textWidth, k);
                noteLines = lines;
                if (!lines.get(lines.size() - 1).endsWith("...") || lines.size() < k) {
                    break;
                }
            }
        }
        return new Layout(null, left, copyrightRow, noteLines, noteRow);
    }

    /**
     * The game's version line and all the rest, drawn through the game's own
     * {@code text(Font, String, x, y, color)} with its colour (the title screen fades in); the
     * copyright button moved where the layout puts it.
     */
    static void lines(Object graphics, Object font, String game, Integer x, Integer y, Integer color,
                      Redirect.Do6<Object, Object, String, Integer, Integer, Integer> text) {
        int width = ((Number) call(graphics, "guiWidth")).intValue();
        int height = y + LINE;
        java.util.List<String> below = below();
        String note = Marginalia.shown();
        Object button = copyright.get();
        Object key = java.util.List.of(System.identityHashCode(screen.get()), width, height, game, below, String.valueOf(note),
                System.identityHashCode(button));
        Layout l = layout;
        if (l == null || !l.key().equals(key)) {
            java.util.List<Box> boxes = new java.util.ArrayList<>();
            Object s = screen.get();
            Object children = s == null ? null : call(s, "children");
            if (children instanceof java.util.List<?> list) {
                for (Object w : list) {
                    if (w == button || !visible(w)) {
                        continue;
                    }
                    Object wx = call(w, "getX");
                    Object wy = call(w, "getY");
                    Object wr = call(w, "getRight");
                    Object wb = call(w, "getBottom");
                    if (wx instanceof Integer && wy instanceof Integer && wr instanceof Integer && wb instanceof Integer) {
                        boxes.add(new Box((Integer) wx, (Integer) wy, (Integer) wr, (Integer) wb));
                    }
                }
            }
            String copyrightText = button == null ? "" : String.valueOf(call(call(button, "getMessage"), "getString"));
            Layout made = layout(width, height, boxes, t -> width(font, t), game, below, copyrightText,
                    button == null ? 0 : copyrightWidth, note);
            l = new Layout(key, made.left(), made.copyrightRow(), made.note(), made.noteRow());
            layout = l;
            if (button != null) {
                boolean moved = l.copyrightRow() >= 0;
                call(button, "setX", moved ? x : width - copyrightWidth - 2);
                call(button, "setY", moved ? y - LINE * l.copyrightRow() : y);
            }
        }
        for (int row = 0; row < l.left().size(); row++) {
            if (row != l.copyrightRow()) {
                text.call(graphics, font, l.left().get(row), x, y - LINE * row, color);
            }
        }
        // yellow as a splash text, in the same fade
        int yellow = (color & 0xFF000000) | 0xFFFF55;
        java.util.List<String> noteLines = l.note();
        for (int i = 0; i < noteLines.size(); i++) {
            String line = noteLines.get(noteLines.size() - 1 - i);
            text.call(graphics, font, line, width - 2 - width(font, line), y - LINE * (l.noteRow() + i), yellow);
        }
    }

    private static boolean visible(Object widget) {
        Object v = call(widget, "isVisible");
        if (v instanceof Boolean b) {
            return b;
        }
        try {
            java.lang.reflect.Field f = widget.getClass().getField("visible");
            return f.getBoolean(widget);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return true;
        }
    }

    /**
     * Words in lines no wider than {@code max} (a word wider than that broken where it must), at
     * most {@code most} lines, the last ending in "..." when more didn't fit. Public for the tests.
     */
    public static java.util.List<String> wrap(String text, int max, java.util.function.ToIntFunction<String> width, int most) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.strip().split("\\s+")) {
            String tried = line.isEmpty() ? word : line + " " + word;
            if (width.applyAsInt(tried) <= max) {
                line.setLength(0);
                line.append(tried);
                continue;
            }
            if (!line.isEmpty()) {
                lines.add(line.toString());
                line.setLength(0);
            }
            while (width.applyAsInt(word) > max && word.length() > 1) {
                int cut = word.length() - 1;
                while (cut > 1 && width.applyAsInt(word.substring(0, cut)) > max) {
                    cut--;
                }
                lines.add(word.substring(0, cut));
                word = word.substring(cut);
            }
            line.append(word);
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        if (lines.size() > most) {
            lines = new java.util.ArrayList<>(lines.subList(0, most));
            String last = lines.get(most - 1);
            while (!last.isEmpty() && width.applyAsInt(last + "...") > max) {
                last = last.substring(0, last.length() - 1);
            }
            lines.set(most - 1, last.stripTrailing() + "...");
        }
        return lines;
    }

    /** The game's {@code Font.width(String)}; 0 if this game's font has none. */
    static int width(Object font, String s) {
        Object w = call(font, "width", s);
        return w instanceof Integer i ? i : 0;
    }

    private static final ClassValue<java.util.Map<String, java.util.Optional<java.lang.reflect.Method>>> METHODS = new ClassValue<>() {
        @Override
        protected java.util.Map<String, java.util.Optional<java.lang.reflect.Method>> computeValue(Class<?> type) {
            return new java.util.concurrent.ConcurrentHashMap<>();
        }
    };

    /** A public method of the game's by name and argument count (ints as int, the rest by class), or null if none. */
    static Object call(Object self, String name, Object... args) {
        if (self == null) {
            return null;
        }
        java.util.Optional<java.lang.reflect.Method> m = METHODS.get(self.getClass()).computeIfAbsent(name + "/" + args.length, k -> {
            for (java.lang.reflect.Method c : self.getClass().getMethods()) {
                if (c.getName().equals(name) && c.getParameterCount() == args.length && matches(c.getParameterTypes(), args)) {
                    return java.util.Optional.of(c);
                }
            }
            return java.util.Optional.empty();
        });
        if (m.isEmpty()) {
            return null;
        }
        try {
            return m.get().invoke(self, args);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static boolean matches(Class<?>[] types, Object[] args) {
        for (int i = 0; i < types.length; i++) {
            Class<?> t = types[i] == int.class ? Integer.class : types[i];
            if (args[i] != null && !t.isInstance(args[i])) {
                return false;
            }
        }
        return true;
    }

    /** Only on classes this game has: a dedicated server has no client's, and an obfuscated title screen isn't named so. */
    static void install(TransformRegistry registry, java.util.function.Predicate<String> has) {
        Rgct rgct = registry.viewFor(ID);
        // both kept by name in every version, obfuscated or not
        if (has.test("net.minecraft.client.ClientBrandRetriever")) {
            rgct.target("net.minecraft.client.ClientBrandRetriever").method("getClientModName", "()Ljava/lang/String;")
                    .replaceBody("io/github/hronosin/miracle/Branding", "brand", "()Ljava/lang/String;", false);
        }
        if (has.test("net.minecraft.server.MinecraftServer")) {
            rgct.target("net.minecraft.server.MinecraftServer").method("getServerModName", "()Ljava/lang/String;")
                    .replaceBody("io/github/hronosin/miracle/Branding", "brand", "()Ljava/lang/String;", false);
        }
        String title = "net.minecraft.client.gui.screens.TitleScreen";
        String graphics = "net.minecraft.client.gui.GuiGraphicsExtractor";
        String button = "net.minecraft.client.gui.components.PlainTextButton";
        if (has.test(title) && has.test(graphics) && has.test(button)) {
            Rgct.Call copyright = Rgct.construct(button,
                    "(IIIILnet/minecraft/network/chat/Component;Lnet/minecraft/client/gui/components/Button$OnPress;Lnet/minecraft/client/gui/Font;)V");
            rgct.target(title).method("init")
                    .atHead(Branding::opened)
                    .wrap(copyright, (Redirect.WrapCall7<Integer, Integer, Integer, Integer, Object, Object, Object, Object>)
                            (x, y, w, h, message, press, font, original) -> copyrightMade(original.call(x, y, w, h, message, press, font), w));
            rgct.target(title).method("extractRenderState")
                    .wrapVoid(Rgct.call(graphics, "text", "(Lnet/minecraft/client/gui/Font;Ljava/lang/String;III)V"),
                            (Redirect.WrapDo6<Object, Object, String, Integer, Integer, Integer>) Branding::lines);
        }
    }
}
