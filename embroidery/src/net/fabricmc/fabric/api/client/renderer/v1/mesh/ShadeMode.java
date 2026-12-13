package net.fabricmc.fabric.api.client.renderer.v1.mesh;

/** How a quad is shaded: as vanilla shades its own, or with the renderer's finer touch (Embroidery shades both as vanilla does). */
public enum ShadeMode {
    ENHANCED,
    VANILLA
}
