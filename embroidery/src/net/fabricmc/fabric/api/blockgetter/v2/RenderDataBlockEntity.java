package net.fabricmc.fabric.api.blockgetter.v2;

/** Fabric API's face of a block entity ({@code BlockEntity}, which Embroidery makes extend it): what it gives its block's model to draw by. */
public interface RenderDataBlockEntity {
    /** Nothing, unless the block entity says otherwise. */
    default Object getRenderData() {
        return null;
    }
}
