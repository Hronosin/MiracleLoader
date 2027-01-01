package net.fabricmc.fabric.api.client.rendering.v1;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;

/**
 * Miracle Embroidery's stand-in for Fabric API's: each living entity's renderer, as the game makes
 * it (the entity renderers' and the players' two), for mods to add render layers to.
 */
@FunctionalInterface
public interface LivingEntityRenderLayerRegistrationCallback {

    Event<LivingEntityRenderLayerRegistrationCallback> EVENT = EventFactory.create(LivingEntityRenderLayerRegistrationCallback.class);

    /** A renderer made for {@code entityType}; {@code registrationHelper} adds layers to it. */
    void registerLayers(EntityType<? extends LivingEntity> entityType, LivingEntityRenderer<?, ?, ?> entityRenderer,
                        RegistrationHelper registrationHelper, EntityRendererProvider.Context context);

    /** Adds render layers to one renderer, after those it has. */
    interface RegistrationHelper {

        <T extends EntityRenderState> void register(RenderLayer<T, ? extends EntityModel<T>> renderLayer);
    }
}
