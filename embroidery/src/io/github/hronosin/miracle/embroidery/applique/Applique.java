package io.github.hronosin.miracle.embroidery.applique;

import com.mojang.blaze3d.vertex.QuadInstance;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.model.FabricBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.model.ModelHelper;
import net.fabricmc.fabric.api.client.renderer.v1.render.AltModelBlockRenderer;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Embroidery's renderer, Applique: what a mod's model emits is sewn onto the game's own models, as
 * the game's own quads, and the game draws it as it draws any block (its light, shade, culling,
 * layers). A mod bringing its own renderer (Sodium) takes its place.
 */
public final class Applique implements Renderer {
    private static final Applique OWN = new Applique();
    private static volatile Renderer registered;

    /** Whether a model's class emits quads of its own (a mod's), not only its parts' (the game's). */
    private static final ClassValue<Boolean> EMITS = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("emitQuads", QuadEmitter.class, BlockAndTintGetter.class, BlockPos.class,
                        BlockState.class, RandomSource.class, Predicate.class).getDeclaringClass() != FabricBlockStateModel.class
                        && type != Sewn.class;
            } catch (NoSuchMethodException e) {
                return false;
            }
        }
    };

    private Applique() {
    }

    public static Renderer renderer() {
        Renderer r = registered;
        return r != null ? r : OWN;
    }

    public static synchronized void register(Renderer renderer) {
        if (renderer == null) {
            throw new NullPointerException("a null renderer");
        }
        if (registered != null) {
            throw new IllegalStateException("a renderer is registered already: " + registered.getClass().getName()
                    + ", not " + renderer.getClass().getName());
        }
        registered = renderer;
    }

    /** Whether Embroidery's own renderer draws, not one a mod brought. */
    public static boolean ours() {
        return registered == null || registered == OWN;
    }

    @Override
    public QuadEmitter quadEmitter(Consumer<? super MutableQuadView> output) {
        return new Quad(output);
    }

    @Override
    public MutableMesh mutableMesh() {
        return new Meshes.Growing();
    }

    @Override
    public AltModelBlockRenderer altModelBlockRenderer(boolean ambientOcclusion, boolean cutoutLeaves, BlockColors colors) {
        ModelBlockRenderer game = new ModelBlockRenderer(ambientOcclusion, cutoutLeaves, colors);
        return (output, x, y, z, level, pos, state, model, seed) ->
                game.tesselateBlock((qx, qy, qz, quad, instance) -> lit(output, qx, qy, qz, quad, instance),
                        x, y, z, level, pos, state, sewn(model, level, pos, state), seed);
    }

    /** A quad the game lit, as an emitted one: its colors and light, where it is. */
    private static void lit(QuadEmitter out, float x, float y, float z, BakedQuad quad, QuadInstance instance) {
        out.fromBakedQuad(quad);
        int emission = quad.materialInfo().lightEmission();
        for (int i = 0; i < 4; i++) {
            out.color(i, instance.getColor(i));
            out.lightmap(i, instance.getLightCoordsWithEmission(i, emission));
        }
        out.translate(x, y, z);
        out.emit();
    }

    // --- items: quads emitted into an item's layer ------------------------------------------------

    private static final java.lang.reflect.Field LAYER_QUADS;

    static {
        try {
            LAYER_QUADS = ItemStackRenderState.LayerRenderState.class.getDeclaredField("quads");
            LAYER_QUADS.setAccessible(true);
        } catch (NoSuchFieldException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /** An emitter whose quads join the layer's, as the game's own (its solid and translucent ones sorted again). */
    public static QuadEmitter layerEmitter(ItemStackRenderState.LayerRenderState layer) {
        return new Quad(q -> {
            try {
                ItemQuads had = (ItemQuads) LAYER_QUADS.get(layer);
                List<BakedQuad> all = new ArrayList<>(had == null ? List.of() : had.all());
                all.add(q.toBakedQuad(Quads.sprite(q)));
                layer.setQuads(ItemQuads.split(all));
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    // --- the game's side: a mod's model as one of the game's ---------------------------------------

    /** The model as the game draws it: itself when it's the game's kind, else its emitted quads, sewn on. */
    public static BlockStateModel sewn(BlockStateModel model, BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return model != null && EMITS.get(model.getClass()) ? new Sewn(model, level, pos, state) : model;
    }

    /** A mod's model for one block in its place: its parts are what it emits there. */
    private record Sewn(BlockStateModel model, BlockAndTintGetter level, BlockPos pos, BlockState state) implements BlockStateModel {
        @Override
        public void collectParts(RandomSource random, List<BlockStateModelPart> parts) {
            Map<Direction, List<BakedQuad>> culled = new EnumMap<>(Direction.class);
            List<BakedQuad> unculled = new ArrayList<>();
            boolean[] ao = {false};
            int[] flags = {0};
            Quad emitter = new Quad(q -> {
                BakedQuad baked = q.toBakedQuad(Quads.sprite(q));
                Direction cull = q.cullFace();
                (cull == null ? unculled : culled.computeIfAbsent(cull, d -> new ArrayList<>())).add(baked);
                ao[0] |= q.ambientOcclusion() != TriState.FALSE;
                flags[0] |= ModelHelper.computeMaterialFlags(q);
            });
            ((FabricBlockStateModel) (Object) model).emitQuads(emitter, level, pos, state, random, face -> false);
            parts.add(new Part(culled, unculled, ao[0], model.particleMaterial(), flags[0]));
        }

        @Override
        public Material.Baked particleMaterial() {
            return model.particleMaterial();
        }

        @Override
        public int materialFlags() {
            return model.materialFlags();
        }
    }

    /** Sewn quads as a part: by the face they're culled with (the game culls), and the rest. */
    private record Part(Map<Direction, List<BakedQuad>> culled, List<BakedQuad> unculled, boolean useAmbientOcclusion,
                        Material.Baked particleMaterial, int materialFlags) implements BlockStateModelPart {
        @Override
        public List<BakedQuad> getQuads(Direction face) {
            return face == null ? unculled : culled.getOrDefault(face, List.of());
        }
    }
}
