package net.fabricmc.fabric.api.client.renderer.v1.mesh;

/** Changes a quad as it's emitted; false: the quad isn't emitted at all. */
@FunctionalInterface
public interface QuadTransform {
    boolean transform(MutableQuadView quad);
}
