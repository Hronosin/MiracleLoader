package net.fabricmc.fabric.api.client.renderer.v1.render.submit;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MeshView;
import net.minecraft.client.renderer.feature.FeatureRendererType;
import net.minecraft.client.renderer.feature.submit.TranslucentSubmit;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.world.item.ItemDisplayContext;

import java.util.List;

/**
 * Miracle Embroidery's stand-in for Fabric API's: an item's quads submitted with a mesh, for a
 * renderer to draw ({@link #TYPE}; Sodium's draws them). Embroidery's own renderer (Applique)
 * hands the game its meshes as the game's quads, so it submits none of these itself.
 */
public record ExtendedItemSubmit(PoseStack.Pose pose, ItemDisplayContext displayContext, int lightCoords, int overlayCoords,
                                 int outlineColor, int[] tintLayers, List<BakedQuad> quads, MeshView mesh,
                                 ItemStackRenderState.FoilType foilType) implements TranslucentSubmit {

    public static final FeatureRendererType<ExtendedItemSubmit> TYPE = FeatureRendererType.create("Extended Item");

    /** From the camera to the item's origin, squared. */
    @Override
    public float distanceToCameraSq() {
        return TranslucentSubmit.computeDistanceToCameraSq(pose.pose());
    }

    @Override
    public FeatureRendererType<? extends TranslucentSubmit> featureType() {
        return TYPE;
    }
}
