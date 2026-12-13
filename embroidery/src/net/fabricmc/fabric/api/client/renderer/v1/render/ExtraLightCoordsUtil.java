package net.fabricmc.fabric.api.client.renderer.v1.render;

import net.minecraft.util.LightCoordsUtil;

/** Miracle Embroidery's stand-in for Fabric API's: light coordinates, put together. */
public final class ExtraLightCoordsUtil {
    private ExtraLightCoordsUtil() {
    }

    /** The brighter of the two, block light and sky light each. */
    public static int smoothMax(int a, int b) {
        return LightCoordsUtil.smoothPack(Math.max(LightCoordsUtil.smoothBlock(a), LightCoordsUtil.smoothBlock(b)),
                Math.max(LightCoordsUtil.smoothSky(a), LightCoordsUtil.smoothSky(b)));
    }
}
