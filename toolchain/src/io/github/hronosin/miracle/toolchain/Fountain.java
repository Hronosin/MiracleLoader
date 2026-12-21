package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.Log;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.color.block.BlockTintSources;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.client.resources.model.sprite.MaterialBaker;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.Fluid;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * How created fluids look, on clients. The game bakes one model per fluid (its textures and
 * tint) in a fixed list of water and lava; ours join the list when it's baked, every time
 * resources load. Versions before 26.1 draw every fluid that isn't lava as water, and have a
 * fallback that leaves it at that.
 */
final class Fountain {

    private Fountain() {
    }

    static void install(Rgct rgct) {
        rgct.target("net.minecraft.client.renderer.block.FluidStateModelSet")
                .method("bake", "(Lnet/minecraft/client/resources/model/sprite/MaterialBaker;)Ljava/util/Map;")
                .interceptReturn(ctx -> ctx.setReturnValue(withOurs(ctx.returnValue(), ctx.arg(0))));
        fog(rgct);
    }

    /** Under a created fluid that swims like water, the fog is its color, not the biome's water's. */
    static void fog(Rgct rgct) {
        rgct.target("net.minecraft.client.renderer.fog.environment.WaterFogEnvironment")
                .method("getBaseColor", "(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/Camera;IF)Lorg/joml/Vector3fc;")
                .interceptReturn(ctx -> {
                    int rgb = Spring.fogColor(ctx.arg(0), ctx.arg(1));
                    if (rgb >= 0) {
                        ctx.setReturnValue(new org.joml.Vector3f((rgb >> 16 & 0xFF) / 255f, (rgb >> 8 & 0xFF) / 255f, (rgb & 0xFF) / 255f));
                    }
                });
    }

    /**
     * The fog color under the created fluid the camera is in, as {@code 0xRRGGBB}; -1 when it
     * isn't in one, or the fluid has no color of its own. As much darker than the fluid as the
     * game's water fog is than its water ({@code 0x050533} against {@code 0x3F76E4}: about a
     * fifth), so looking through it is as far as through water.
     */
    @SuppressWarnings("unchecked")
    static Object withOurs(Object theirs, Object baker) {
        List<Spring> springs = Creation.springs();
        if (springs.isEmpty() || !(theirs instanceof Map<?, ?> m)) {
            return theirs;
        }
        Map<Fluid, FluidModel> all = new HashMap<>((Map<Fluid, FluidModel>) m);
        for (Spring s : springs) {
            if (!s.exists()) {
                continue;
            }
            try {
                boolean own = s.still != null;
                Identifier still = own ? s.still : Identifier.withDefaultNamespace("block/water_still");
                Identifier flow = own ? s.flow : Identifier.withDefaultNamespace("block/water_flow");
                // the overlay is what's seen through glass and leaves; the game's water has one
                Material overlay = own ? null : new Material(Identifier.withDefaultNamespace("block/water_overlay"));
                BlockTintSource tint = s.color >= 0 ? BlockTintSources.constant(0xFF000000 | s.color)
                        : own ? null : BlockTintSources.water();
                FluidModel model = new FluidModel.Unbaked(new Material(still), new Material(flow), overlay, tint)
                        .bake((MaterialBaker) baker, () -> s.toString());
                all.put(s.source(), model);
                all.put(s.flowing(), model);
            } catch (RuntimeException e) {
                Log.warn("MiracleToolChain: " + s + " can't be drawn, its textures didn't bake: " + e);
            }
        }
        return Map.copyOf(all);
    }
}
