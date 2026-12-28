package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.Log;
import net.minecraft.resources.Identifier;

import java.util.function.Function;

/**
 * Lensing's pipelines on beings: the function a sculpted being's model asks for its render types.
 * Made again on every resource reload (the model is), so a pipeline that didn't compile is tried
 * again after F3+T. What differs between versions is in {@link LensingGpu}.
 */
final class LensingLook {

    private LensingLook() {
    }

    /** Render types for {@code who}'s textures through {@code p}; the game's own while it doesn't compile. */
    static Function<Identifier, Object> types(Lensing.Pipeline p, String who) {
        return new Function<>() {
            private Boolean ok;    // decided on first use after each reload, on the render thread

            @Override
            public Object apply(Identifier texture) {
                if (ok == null) {
                    ok = usable(p, who);
                }
                if (!ok) {
                    return LensingGpu.vanilla(p.base, texture);
                }
                return p.types.computeIfAbsent(texture.toString(), t -> LensingGpu.renderType(p, p.made, texture));
            }
        };
    }

    /** The game's pipeline for {@code p}, made on first use. */
    static Object made(Lensing.Pipeline p) throws ReflectiveOperationException {
        if (p.made == null) {
            synchronized (p) {
                if (p.made == null) {
                    p.made = LensingGpu.build(p);
                }
            }
        }
        return p.made;
    }

    /** Whether {@code p} can be drawn with now: made, and compiled by the device; logged when not. */
    static boolean usable(Lensing.Pipeline p, String who) {
        try {
            if (LensingGpu.compiles(made(p))) {
                LensingStages.settle(p, who);
                p.types.clear();
                return true;
            }
            Log.error("Lensing: " + p + " doesn't compile (the lines above say why): " + who
                    + " is drawn the game's way until resources reload (F3+T).");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.error("Lensing: " + p + " couldn't be made on this version (" + e + "): " + who
                    + " is drawn the game's way.");
        }
        return false;
    }
}
