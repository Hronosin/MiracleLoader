package io.github.hronosin.miracle.horizon;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Optional;

/** Pipelines, 1.21.11: obfuscated, so no copying by field names; a pipeline of our own class, from the base's getters. */
final class LensingGpu {

    private static final Identifier ANY = Identifier.withDefaultNamespace("textures/misc/white.png");

    private LensingGpu() {
    }

    static RenderType vanilla(Lensing.Base base, Identifier texture) {
        return switch (base) {
            case CUTOUT -> RenderTypes.entityCutoutNoCull(texture);     // 26.x's entityCutout
            case TRANSLUCENT -> RenderTypes.entityTranslucent(texture);
            case EYES -> RenderTypes.eyes(texture);
            case PARTICLE -> throw new IllegalArgumentException("a particle pipeline draws particles, not beings");
        };
    }

    static Object build(Lensing.Pipeline p) {
        RenderPipeline base = p.base == Lensing.Base.PARTICLE ? SingleQuadParticle.Layer.TRANSLUCENT.pipeline()
                : vanilla(p.base, ANY).pipeline();
        Identifier id = Identifier.parse(p.id);
        Optional<BlendFunction> blend = p.blend == null ? base.getBlendFunction() : switch (p.blend) {
            case OPAQUE -> Optional.empty();
            case TRANSLUCENT -> Optional.of(BlendFunction.TRANSLUCENT);
            case ADDITIVE -> Optional.of(BlendFunction.ADDITIVE);
        };
        return new Mine(base, Identifier.fromNamespaceAndPath(id.getNamespace(), "pipeline/" + id.getPath()),
                p.vertex == null ? base.getVertexShader() : Identifier.parse(p.vertex),
                p.fragment == null ? base.getFragmentShader() : Identifier.parse(p.fragment), blend, p.cull == null ? base.isCull() : p.cull,
                p.blend == Lensing.Blend.ADDITIVE);
    }

    /** The base pipeline with our location, shaders, blending and culling: its constructor is protected. */
    static final class Mine extends RenderPipeline {
        Mine(RenderPipeline base, Identifier location, Identifier vertex, Identifier fragment,
             Optional<BlendFunction> blend, boolean cull, boolean additive) {
            super(location, vertex, fragment, base.getShaderDefines(), base.getSamplers(), base.getUniforms(), blend,
                    base.getDepthTestFunction(), base.getPolygonMode(), cull, base.isWriteColor(), base.isWriteAlpha(),
                    base.isWriteDepth() && !additive, base.getColorLogic(), base.getVertexFormat(), base.getVertexFormatMode(),
                    base.getDepthBiasScaleFactor(), base.getDepthBiasConstant(), base.getSortKey());
        }
    }

    static RenderType renderType(Lensing.Pipeline p, Object pipeline, Identifier texture) {
        RenderSetup.RenderSetupBuilder b = RenderSetup.builder((RenderPipeline) pipeline).withTexture("Sampler0", texture);
        switch (p.base) {
            case CUTOUT -> b.useLightmap().useOverlay().affectsCrumbling().setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE);
            case TRANSLUCENT -> b.useLightmap().useOverlay().affectsCrumbling().sortOnUpload()
                    .setOutline(RenderSetup.OutlineProperty.AFFECTS_OUTLINE);
            case EYES -> b.sortOnUpload();
            case PARTICLE -> throw new IllegalArgumentException("a particle pipeline draws particles, not beings");
        }
        try {
            return (RenderType) create().invoke(null, "lensing:" + p.id + " " + texture, b.createRenderSetup());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Lensing: no render type for " + p + ": " + e, e);
        }
    }

    /** By its shape: obfuscated, and not public. */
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

    static boolean compiles(Object pipeline) {
        return RenderSystem.getDevice().precompilePipeline((RenderPipeline) pipeline).isValid();
    }
}
