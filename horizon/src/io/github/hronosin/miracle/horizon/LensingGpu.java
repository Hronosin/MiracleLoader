package io.github.hronosin.miracle.horizon;

import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Pipelines, 26.x. The game's pipeline class moved (blaze3d to 26.2, renderpearl from 26.3) and
 * its insides changed with every version, so a pipeline is made by copying the base one, field by
 * field, into its own constructor, with the shaders, location, blending and culling replaced:
 * whatever else the version keeps in a pipeline comes along as it is. 1.21.11 has its own (a
 * fallback). Names are 26.x's own here, never obfuscated.
 */
final class LensingGpu {

    /** Any texture: the base pipelines are read off the game's render types, which want one. */
    private static final Identifier ANY = Identifier.withDefaultNamespace("textures/misc/white.png");

    private LensingGpu() {
    }

    /** The game's own render type for a base: what a being falls back to. */
    static RenderType vanilla(Lensing.Base base, Identifier texture) {
        return switch (base) {
            case CUTOUT -> RenderTypes.entityCutout(texture);
            case TRANSLUCENT -> RenderTypes.entityTranslucent(texture);
            case EYES -> RenderTypes.eyes(texture);
            case PARTICLE -> throw new IllegalArgumentException("a particle pipeline draws particles, not beings");
        };
    }

    /** The game's pipeline a base names: an entity render type's, or translucent particles'. */
    static Object basePipeline(Lensing.Base base) throws ReflectiveOperationException {
        if (base == Lensing.Base.PARTICLE) {
            return SingleQuadParticle.Layer.class.getMethod("pipeline").invoke(SingleQuadParticle.Layer.TRANSLUCENT);
        }
        return RenderType.class.getMethod("pipeline").invoke(vanilla(base, ANY));
    }

    static Object build(Lensing.Pipeline p) throws ReflectiveOperationException {
        Object base = basePipeline(p.base);
        Class<?> c = base.getClass();
        Map<String, Object> values = new LinkedHashMap<>();
        List<Field> fields = new ArrayList<>();
        for (Field f : c.getDeclaredFields()) {
            if (!Modifier.isStatic(f.getModifiers())) {
                f.setAccessible(true);
                fields.add(f);
                values.put(f.getName(), f.get(base));
            }
        }
        Identifier id = Identifier.parse(p.id);
        values.put("location", Identifier.fromNamespaceAndPath(id.getNamespace(), "pipeline/" + id.getPath()));
        Identifier vertex = p.vertex == null ? null : Identifier.parse(p.vertex);       // null: the base's own
        Identifier fragment = p.fragment == null ? null : Identifier.parse(p.fragment);
        if (vertex != null && values.containsKey("vertexShader")) {   // to 26.2
            values.put("vertexShader", vertex);
            values.put("fragmentShader", fragment);
        }
        if (vertex != null && values.get("shaders") instanceof Map<?, ?> shaders) {     // 26.3: by shader type
            Map<Object, Object> mine = new LinkedHashMap<>();
            for (Object stage : shaders.keySet()) {
                String s = stage.toString();
                mine.put(stage, s.equals("VERTEX") ? vertex : s.equals("FRAGMENT") ? fragment : shaders.get(stage));
            }
            values.put("shaders", copyOfMapLike(shaders, mine));
        }
        if (p.cull != null) {
            values.put("cull", p.cull);
        }
        if (p.blend != null) {
            Object function = p.blend == Lensing.Blend.OPAQUE ? null
                    : Class.forName(c.getPackageName() + ".BlendFunction", true, RenderType.class.getClassLoader())
                            .getField(p.blend == Lensing.Blend.ADDITIVE ? "ADDITIVE" : "TRANSLUCENT").get(null);
            Optional<Object> blending = Optional.ofNullable(function);
            Object old = values.containsKey("colorTargetStates") ? values.get("colorTargetStates") : values.get("colorTargetState");
            Object now;
            if (old instanceof Object[] array) {
                Object[] copy = array.clone();
                copy[0] = with(copy[0], "blendFunction", blending);
                now = copy;
            } else if (old instanceof List<?> list) {
                List<Object> copy = new ArrayList<>(list);
                copy.set(0, with(copy.get(0), "blendFunction", blending));
                now = List.copyOf(copy);
            } else {
                now = with(old, "blendFunction", blending);
            }
            values.put(values.containsKey("colorTargetStates") ? "colorTargetStates" : "colorTargetState", now);
            if (p.blend == Lensing.Blend.ADDITIVE && values.get("depthStencilState") != null) {
                values.put("depthStencilState", with(values.get("depthStencilState"), "writeDepth", false));
            }
        }
        return LensingCopy.construct(c, fields, values);
    }

    /** A map like {@code like} (an EnumMap stays one), holding {@code entries}. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Map<Object, Object> copyOfMapLike(Map<?, ?> like, Map<Object, Object> entries) {
        if (like instanceof java.util.EnumMap<?, ?> e) {
            java.util.EnumMap copy = new java.util.EnumMap(e);
            copy.putAll(entries);
            return copy;
        }
        return Map.copyOf(entries);
    }

    /**
     * A copy of {@code record} with one component changed and nothing else: a colour target keeps
     * its format and write mask, a depth state its test and bias.
     */
    static Object with(Object record, String component, Object value) throws ReflectiveOperationException {
        java.lang.reflect.RecordComponent[] parts = record.getClass().getRecordComponents();
        Object[] args = new Object[parts.length];
        Class<?>[] types = new Class<?>[parts.length];
        boolean found = false;
        for (int i = 0; i < parts.length; i++) {
            types[i] = parts[i].getType();
            parts[i].getAccessor().setAccessible(true);
            args[i] = parts[i].getAccessor().invoke(record);
            if (parts[i].getName().equals(component)) {
                args[i] = value;
                found = true;
            }
        }
        if (!found) {
            throw new NoSuchFieldException(record.getClass().getName() + " has no " + component);
        }
        java.lang.reflect.Constructor<?> ctor = record.getClass().getDeclaredConstructor(types);
        ctor.setAccessible(true);
        return ctor.newInstance(args);
    }

    /** The render type: the base's own setup (as the game's entityCutout, entityTranslucent, eyes), with this pipeline. */
    static RenderType renderType(Lensing.Pipeline p, Object pipeline, Identifier texture) {
        try {
            Method builder = null;
            for (Method m : RenderSetup.class.getMethods()) {
                if (m.getName().equals("builder") && m.getParameterCount() == 1 && Modifier.isStatic(m.getModifiers())) {
                    builder = m;
                }
            }
            RenderSetup.RenderSetupBuilder b = (RenderSetup.RenderSetupBuilder) builder.invoke(null, pipeline);
            b.withTexture("Sampler0", texture);
            switch (p.base) {
                case CUTOUT -> b.useLightmap().useOverlay().affectsCrumbling()
                        .setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE);
                case TRANSLUCENT -> b.useLightmap().useOverlay().affectsCrumbling().sortOnUpload()
                        .setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE);
                case EYES -> b.sortOnUpload();
                case PARTICLE -> throw new IllegalArgumentException("a particle pipeline draws particles, not beings");
            }
            return (RenderType) create().invoke(null, "lensing:" + p.id + " " + texture, b.createRenderSetup());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Lensing: no render type for " + p + ": " + e, e);
        }
    }

    /** RenderType's own factory, by its shape: (String, RenderSetup) to RenderType, not public. */
    static Method create() {
        for (Method m : RenderType.class.getDeclaredMethods()) {
            if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == RenderType.class
                    && Arrays.equals(m.getParameterTypes(), new Class<?>[] {String.class, RenderSetup.class})) {
                m.setAccessible(true);
                return m;
            }
        }
        throw new IllegalStateException("RenderType has no factory taking a name and a RenderSetup");
    }

    /** Whether the device can compile it: 26.3 asks its pipeline cache (null when not), 26.1 and 26.2 the device. */
    static boolean compiles(Object pipeline) throws ReflectiveOperationException {
        Class<?> rs = Class.forName("com.mojang.blaze3d.systems.RenderSystem", true, RenderType.class.getClassLoader());
        for (Method m : rs.getMethods()) {
            if (m.getName().equals("getCompiledPipelineNullable") && m.getParameterCount() == 1) {
                return m.invoke(null, pipeline) != null;
            }
        }
        Method getDevice = rs.getMethod("getDevice");
        Object device = getDevice.invoke(null);
        Method precompile = getDevice.getReturnType().getMethod("precompilePipeline", pipeline.getClass());
        Object compiled = precompile.invoke(device, pipeline);
        return (Boolean) precompile.getReturnType().getMethod("isValid").invoke(compiled);
    }
}
