package net.fabricmc.fabric.api.client.renderer.v1.render.submit;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.feature.FeatureRendererType;
import net.minecraft.client.renderer.feature.submit.TranslucentSubmit;
import net.minecraft.client.renderer.rendertype.RenderType;

import java.util.List;
import java.util.function.Function;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a block model submitted with a mesh, for a
 * renderer to draw ({@link #TYPE}; Sodium's draws them). Embroidery's own renderer (Applique)
 * hands the game its meshes as the game's quads, so it submits none of these itself.
 */
public record ExtendedBlockModelSubmit(PoseStack.Pose pose, Function<ChunkSectionLayer, RenderType> renderTypeFunction,
                                       List<BlockStateModelPart> modelParts, Mesh mesh, int[] tintLayers, int lightCoords,
                                       int overlayCoords, int tintColor, PoseStack.Pose sheetedDecalPose) implements TranslucentSubmit {

    public static final FeatureRendererType<ExtendedBlockModelSubmit> TYPE = FeatureRendererType.create("Extended Block Model");

    /** From the camera to the block's middle, squared. */
    @Override
    public float distanceToCameraSq() {
        return TranslucentSubmit.computeDistanceToCameraSq(pose.pose(), 0.5f, 0.5f, 0.5f);
    }

    @Override
    public FeatureRendererType<? extends TranslucentSubmit> featureType() {
        return TYPE;
    }
}
