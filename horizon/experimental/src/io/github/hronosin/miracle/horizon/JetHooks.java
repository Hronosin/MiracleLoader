package io.github.hronosin.miracle.horizon;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.github.hronosin.miracle.rgct.Redirect;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.material.FluidState;

import java.lang.reflect.Method;

/**
 * What {@link JetLooks}' hooks do, apart from them so that wiring them loads no game class. A
 * drawing is one thread's (chunks are built on several), so what it knows is the thread's.
 */
final class JetHooks {

    /** The drawing going on on this thread. */
    static final class Drawing {
        boolean jet;
        /** The block's height in its chunk section, where the game puts its corners. */
        int y;
        boolean replaying;
        final Object[][] corners = new Object[4][];
        int n;
    }

    static final ThreadLocal<Drawing> NOW = ThreadLocal.withInitial(Drawing::new);
    private static volatile Method vertex;

    private JetHooks() {
    }

    static void begin(Object pos, Object fluid) {
        Drawing d = NOW.get();
        d.jet = ((FluidState) fluid).getType() instanceof Jet;
        d.y = ((BlockPos) pos).getY() & 15;
        d.n = 0;
    }

    static void end() {
        Drawing d = NOW.get();
        d.jet = false;
        d.n = 0;
    }

    static boolean jet() {
        return NOW.get().jet;
    }

    /** True while the corners being made are a jet's, and not the mirrored ones going back in. */
    static boolean mirroring() {
        Drawing d = NOW.get();
        return d.jet && !d.replaying;
    }

    static Object vertical(Object pos, Redirect.Call1<Object, Object> original, boolean above) {
        if (!jet()) {
            return original.call(pos);
        }
        return above ? ((BlockPos) pos).below() : ((BlockPos) pos).above();
    }

    static Object light(Object lighting, Redirect.Call1<Object, Object> original, boolean up) {
        if (!jet()) {
            return original.call(lighting);
        }
        CardinalLighting l = (CardinalLighting) lighting;
        return up ? l.down() : l.up();
    }

    /** Mirrors {@code y} in the middle of the block (a section's coordinates). */
    static float mirror(float y) {
        return 2 * NOW.get().y + 1 - y;
    }

    /**
     * One corner of a face (args: the vertex consumer, then the rest, y second): kept, mirrored,
     * until the face's four are in; then they go back to the game in the other order, so the
     * mirrored face still looks out.
     */
    static void corner(Object renderer, Object consumer, Object[] rest) {
        Drawing d = NOW.get();
        rest[1] = mirror((Float) rest[1]);
        Object[] args = new Object[rest.length + 1];
        args[0] = consumer;
        System.arraycopy(rest, 0, args, 1, rest.length);
        d.corners[d.n++] = args;
        if (d.n < 4) {
            return;
        }
        d.n = 0;
        d.replaying = true;
        try {
            Method m = vertex(renderer.getClass(), args.length);
            for (int i : new int[]{0, 3, 2, 1}) {
                m.invoke(renderer, d.corners[i]);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Event Horizon: a jet's corners can't go back to the game", e);
        } finally {
            d.replaying = false;
        }
    }

    /** The game's own corner-making method: {@code count} parameters, a vertex consumer and a float first. */
    private static Method vertex(Class<?> renderer, int count) {
        Method m = vertex;
        if (m == null) {
            for (Class<?> c = renderer; c != null && m == null; c = c.getSuperclass()) {
                for (Method candidate : c.getDeclaredMethods()) {
                    Class<?>[] p = candidate.getParameterTypes();
                    if (candidate.getReturnType() == void.class && p.length == count
                            && p[0] == VertexConsumer.class && p[1] == float.class) {
                        m = candidate;
                        break;
                    }
                }
            }
            if (m == null) {
                throw new IllegalStateException("Event Horizon: no corner-making method in " + renderer);
            }
            m.setAccessible(true);
            vertex = m;
        }
        return m;
    }
}
