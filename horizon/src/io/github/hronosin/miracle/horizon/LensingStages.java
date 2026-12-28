package io.github.hronosin.miracle.horizon;

import io.github.hronosin.miracle.Log;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Improved transparency, 26.3 on. With that setting on, the game draws what's see-through in
 * three stages (order-independent transparency), each with a pipeline of its own; so a Lensing
 * pipeline that's see-through has one more for each, made from the game's for that stage and the
 * mod's shaders ({@link LensingGlsl} gives them the stages' endings). Everything here is found by
 * name, as it moved between 26.3 (a set of three beside the pipeline) and 26.4 (a function from
 * the stage to the pipeline); where a version has no stages, there's nothing to do.
 */
final class LensingStages {

    private static final Object[] STAGES = stages();

    private LensingStages() {
    }

    private static Object[] stages() {
        try {
            return Class.forName("net.minecraft.client.renderer.oit.OitStage", true, RenderType.class.getClassLoader()).getEnumConstants();
        } catch (ClassNotFoundException olderGame) {
            return new Object[0];
        }
    }

    /** Whether {@code p} is ever drawn in stages: it's see-through, and the game has them. */
    static boolean staged(Lensing.Pipeline p) {
        return STAGES.length > 0 && p.blend != Lensing.Blend.OPAQUE && (p.blend != null || p.base != Lensing.Base.CUTOUT);
    }

    /** The game's pipeline a base names, for a stage; null for the ordinary one, drawn without stages. */
    static Object game(Lensing.Base base, Object stage) throws ReflectiveOperationException {
        Object holder;
        if (base == Lensing.Base.PARTICLE) {
            holder = SingleQuadParticle.Layer.TRANSLUCENT;
        } else {
            Field state = RenderType.class.getDeclaredField("state");
            state.setAccessible(true);
            holder = state.get(LensingGpu.vanilla(base, LensingGpu.ANY));
        }
        Object provider = field(holder, "pipelineProvider");      // 26.4
        if (provider instanceof Function<?, ?>) {
            @SuppressWarnings("unchecked")
            Function<Object, Object> f = (Function<Object, Object>) provider;
            return f.apply(stage);
        }
        if (stage == null) {
            return field(holder, "pipeline");
        }
        Object set = field(holder, "oitPipelineSet");             // 26.3
        return set == null ? null : set.getClass().getMethod("getPipeline", stage.getClass()).invoke(set, stage);
    }

    private static Object field(Object of, String name) throws IllegalAccessException {
        try {
            Field f = of.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(of);
        } catch (NoSuchFieldException notHere) {
            return null;
        }
    }

    /**
     * Decides what {@code p} is drawn with in each stage: its own pipelines when all three
     * compile, else the game's (said once per reload), so the setting never stops the game.
     */
    static void settle(Lensing.Pipeline p, String who) {
        if (!staged(p)) {
            p.stages = Map.of();
            return;
        }
        // a cutout made see-through has no stages in the game: the see-through one's, then
        Lensing.Base base = p.base == Lensing.Base.CUTOUT ? Lensing.Base.TRANSLUCENT : p.base;
        Map<Object, Object> mine = new LinkedHashMap<>();
        Map<Object, Object> games = new LinkedHashMap<>();
        String why = null;
        try {
            for (Object stage : STAGES) {
                Object game = game(base, stage);
                if (game == null) {
                    throw new IllegalStateException("the game has no " + stage + " pipeline like " + base);
                }
                games.put(stage, game);
            }
            for (Object stage : STAGES) {
                Object own = LensingGpu.copy(game(p.base, null), games.get(stage), p, stage);
                if (!LensingGpu.compiles(own, stage)) {
                    why = "its " + stage + " stage doesn't compile (the lines above say why)";
                    break;
                }
                mine.put(stage, own);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            why = e.toString();
        }
        if (why != null) {
            Log.error("Lensing: " + p + " with improved transparency: " + why + ". With that setting on, " + who
                    + " is drawn the game's way until resources reload (F3+T).");
        }
        p.stages = why == null ? mine : games;
    }

    /** What the stage pipelines get besides the game's own: 26.3's and 26.4's are one shape here. */
    static Map<String, Object> changes(Object plain, Object staged, Lensing.Pipeline p) throws ReflectiveOperationException {
        Map<String, Object> out = new LinkedHashMap<>();
        // the ordinary pipeline's defines under the stage's, and whether it's added: light has no shadow
        Object defines = field(plain, "shaderDefines");
        Object theirs = field(staged, "shaderDefines");
        Object merged = defines.getClass().getMethod("withOverrides", defines.getClass()).invoke(defines, theirs);
        @SuppressWarnings("unchecked")
        Set<String> flags = new TreeSet<>((Set<String>) merged.getClass().getMethod("flags").invoke(merged));
        if (p.blend == Lensing.Blend.ADDITIVE) {
            flags.add("OIT_ADDITIVE");
        } else if (p.blend != null) {
            flags.remove("OIT_ADDITIVE");
        }
        out.put("shaderDefines", LensingGpu.with(merged, "flags", Set.copyOf(flags)));
        // the game's shaders do without some textures in the first two stages; a mod's may read them
        List<Object> layouts = new ArrayList<>((List<?>) field(staged, "bindGroupLayouts"));
        for (Object layout : (List<?>) field(plain, "bindGroupLayouts")) {
            if (!layouts.contains(layout)) {
                layouts.add(layout);
            }
        }
        out.put("bindGroupLayouts", List.copyOf(layouts));
        return out;
    }

    /** From a stage (null: drawn without stages) to {@code p}'s pipeline for it: how 26.4 asks. */
    static Function<Object, Object> provider(Lensing.Pipeline p, Object made) {
        return stage -> stage == null ? made : p.stages.get(stage);
    }

    /** 26.3's set of three, or null when {@code p} isn't drawn in stages. */
    static Object set(Lensing.Pipeline p, Class<?> type) throws ReflectiveOperationException {
        if (p.stages.isEmpty()) {
            return null;
        }
        Object[] three = p.stages.values().toArray();
        for (Constructor<?> c : type.getConstructors()) {
            if (c.getParameterCount() == three.length) {
                return c.newInstance(three);
            }
        }
        throw new IllegalStateException(type.getName() + " doesn't take " + three.length + " pipelines");
    }

    /** A particle layer drawn by {@code p}: 26.4's takes the function, 26.3's the set, older ones the pipeline alone. */
    static SingleQuadParticle.Layer layer(Lensing.Pipeline p, Object made) throws ReflectiveOperationException {
        Identifier atlas = SingleQuadParticle.Layer.TRANSLUCENT.textureAtlasLocation();
        // what's solid isn't drawn in stages: it goes with the solid particles where there are any
        boolean translucent = STAGES.length == 0 || !p.stages.isEmpty();
        Constructor<?> best = null;
        for (Constructor<?> c : SingleQuadParticle.Layer.class.getConstructors()) {
            Class<?>[] t = c.getParameterTypes();
            if (t.length >= 3 && t[0] == boolean.class && t[1] == Identifier.class
                    && (best == null || t.length > best.getParameterCount())) {
                best = c;
            }
        }
        if (best == null) {
            throw new IllegalStateException("no Layer(boolean, Identifier, ...) here");
        }
        Class<?>[] t = best.getParameterTypes();
        if (t.length == 3) {
            return (SingleQuadParticle.Layer) best.newInstance(translucent, atlas, t[2] == Function.class ? provider(p, made) : made);
        }
        return (SingleQuadParticle.Layer) best.newInstance(translucent, atlas, made, set(p, t[3]));
    }

    /** The subpass a stage draws in (26.4 compiles a pipeline for one); null stage: the world's ordinary one. */
    static Object subpass(Object stage) throws ReflectiveOperationException {
        if (stage != null) {
            return stage.getClass().getMethod("subpass").invoke(stage);
        }
        Object layout = Class.forName("net.minecraft.client.renderer.RenderPassLayouts", true, RenderType.class.getClassLoader())
                .getField("COLOR_DEPTH").get(null);
        Method subpass = layout.getClass().getMethod("subpass", int.class);
        return subpass.invoke(layout, 0);
    }
}
