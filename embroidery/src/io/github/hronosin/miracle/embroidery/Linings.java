package io.github.hronosin.miracle.embroidery;

import com.google.common.collect.ImmutableMap;
import net.fabricmc.fabric.api.client.rendering.v1.ClientTooltipComponentCallback;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * What lines the game's models and tooltips: mods' model layers (Fabric's ModelLayerImpl and
 * LayerDefinitionsMixin), their render layers on living entities' renderers (EntityRenderersMixin),
 * and their tooltip components (ClientTooltipComponentMixin), each as Fabric API 0.170.0 does it.
 */
public final class Linings {

    private static final Map<ModelLayerLocation, ModelLayerRegistry.TexturedLayerDefinitionProvider> LAYERS = new HashMap<>();
    private static final Map<ArmorModelSet<ModelLayerLocation>, ModelLayerRegistry.TexturedArmorModelSetProvider> ARMORS = new HashMap<>();

    /** Makes a layer known to the game's list of them ({@code ModelLayers.ALL_MODELS}, opened by sesame); a test puts its own. */
    static Consumer<ModelLayerLocation> known = location -> ModelLayers.ALL_MODELS.add(location);

    private Linings() {
    }

    /** {@code ModelLayerRegistry.registerModelLayer}. */
    public static synchronized void layer(ModelLayerLocation location, ModelLayerRegistry.TexturedLayerDefinitionProvider provider) {
        Objects.requireNonNull(location, "ModelLayerLocation cannot be null");
        Objects.requireNonNull(provider, "TexturedLayerDefinitionProvider cannot be null");
        if (LAYERS.putIfAbsent(location, provider) != null) {
            throw new IllegalArgumentException(String.format("Cannot replace registration for model layer \"%s\"", location));
        }
        known.accept(location);
    }

    /** {@code ModelLayerRegistry.registerArmorModelLayers}. */
    public static synchronized void armor(ArmorModelSet<ModelLayerLocation> modelSet, ModelLayerRegistry.TexturedArmorModelSetProvider provider) {
        Objects.requireNonNull(modelSet, "ArmorModelSet cannot be null");
        Objects.requireNonNull(provider, "TexturedArmorModelSetProvider cannot be null");
        if (ARMORS.putIfAbsent(modelSet, provider) != null) {
            throw new IllegalArgumentException(String.format("Cannot replace registration for armor model layer \"%s\"", modelSet));
        }
        modelSet.map(location -> {
            known.accept(location);
            return location;
        });
    }

    /**
     * Right before {@code LayerDefinitions.createRoots} builds its map: each registered layer's
     * definition, then each armor set's four, made now and put in with the game's.
     */
    @SuppressWarnings("unchecked")
    static synchronized void roots(Object builder) {
        ImmutableMap.Builder<ModelLayerLocation, LayerDefinition> b = (ImmutableMap.Builder<ModelLayerLocation, LayerDefinition>) builder;
        for (Map.Entry<ModelLayerLocation, ModelLayerRegistry.TexturedLayerDefinitionProvider> e : LAYERS.entrySet()) {
            b.put(e.getKey(), e.getValue().createLayerDefinition());
        }
        for (Map.Entry<ArmorModelSet<ModelLayerLocation>, ModelLayerRegistry.TexturedArmorModelSetProvider> e : ARMORS.entrySet()) {
            e.getKey().putFrom(e.getValue().createArmorModelSet(), b);
        }
    }

    /**
     * A renderer the game made for {@code type}: a living entity's is told to the mods, who may add
     * layers to it ({@code LivingEntityRenderer.addLayer}, opened by sesame, as Fabric's invoker calls it).
     */
    static void rendered(Object type, Object renderer, Object context) {
        if (renderer instanceof LivingEntityRenderer<?, ?, ?> r) {
            rendered(type, r, context, layer -> addLayer(r, layer));
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean addLayer(LivingEntityRenderer r, RenderLayer layer) {
        return r.addLayer(layer);
    }

    /** {@link #rendered(Object, Object, Object)} with what adds a layer given. */
    @SuppressWarnings("unchecked")
    static void rendered(Object type, LivingEntityRenderer<?, ?, ?> renderer, Object context, Function<RenderLayer<?, ?>, Boolean> adds) {
        LivingEntityRenderLayerRegistrationCallback.EVENT.invoker().registerLayers((EntityType<? extends LivingEntity>) type, renderer,
                new Helper(adds), (EntityRendererProvider.Context) context);
    }

    /** Fabric's RegistrationHelperImpl: a layer, not null, added to the renderer. */
    private record Helper(Function<RenderLayer<?, ?>, Boolean> adds) implements LivingEntityRenderLayerRegistrationCallback.RegistrationHelper {

        @Override
        public <T extends EntityRenderState> void register(RenderLayer<T, ? extends EntityModel<T>> renderLayer) {
            Objects.requireNonNull(renderLayer, "Render layer cannot be null");
            adds.apply(renderLayer);
        }
    }

    /** First thing in {@code ClientTooltipComponent.create(TooltipComponent)}: what a mod draws it with, or null for the game's. */
    static ClientTooltipComponent tooltip(Object data) {
        return ClientTooltipComponentCallback.EVENT.invoker().getClientComponent((TooltipComponent) data);
    }
}
