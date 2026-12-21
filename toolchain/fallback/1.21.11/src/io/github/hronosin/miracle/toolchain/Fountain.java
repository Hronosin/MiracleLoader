package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.rgct.Here;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.MaterialSet;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.FluidState;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 1.21.11: no fluid models. The game's LiquidBlockRenderer draws every fluid that isn't lava with
 * water's textures, tinted by the biome's water color, both picked at the start of each drawing.
 * While it draws a created fluid, that color is swapped for the fluid's own, and the textures for
 * its own if it has them; water's overlay (seen through glass) stays. A fluid in the lava tag is
 * drawn as lava.
 */
final class Fountain {

    private Fountain() {
    }

    static void install(Rgct rgct) {
        rgct.target("net.minecraft.client.renderer.block.LiquidBlockRenderer").method("<init>", "(Lnet/minecraft/client/resources/model/MaterialSet;)V")
                .interceptHead(ctx -> Water.renewed(ctx.arg(0)));
        rgct.target("net.minecraft.client.renderer.block.LiquidBlockRenderer").method("tesselate", "(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;"
                        + "Lcom/mojang/blaze3d/vertex/VertexConsumer;Lnet/minecraft/world/level/block/state/BlockState;"
                        + "Lnet/minecraft/world/level/material/FluidState;)V")
                .interceptHead(ctx -> Water.begin(ctx.arg(4)))
                .interceptReturn(ctx -> Water.NOW.remove())
                .modifyResult(Rgct.call("net.minecraft.client.renderer.BiomeColors", "getAverageWaterColor",
                                "(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)I"),
                        (Integer color, Here here) -> {
                            // right after the water color is read: the sprites are picked by then, and swapped here
                            // (RGCT writes locals back for a wrapper that sets them itself)
                            Spring s = Water.NOW.get();
                            if (s == null) {
                                return color;
                            }
                            if (s.still != null && Water.ready()) {
                                here.setLocal(TextureAtlasSprite.class, 0, Water.sprite(s.still));
                                here.setLocal(TextureAtlasSprite.class, 1, Water.sprite(s.flow));
                            }
                            return s.color >= 0 ? s.color : s.still != null ? 0xFFFFFF : color;
                        });
        fog(rgct);
    }

    /** 1.21.11: the fog's color is an int. */
    static void fog(Rgct rgct) {
        rgct.target("net.minecraft.client.renderer.fog.environment.WaterFogEnvironment")
                .method("getBaseColor", "(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/Camera;IF)I")
                .interceptReturn(ctx -> {
                    int rgb = Spring.fogColor(ctx.arg(0), ctx.arg(1));
                    if (rgb >= 0) {
                        ctx.setReturnValue(0xFF000000 | rgb);
                    }
                });
    }


    static Object withOurs(Object theirs, Object baker) {
        return theirs;
    }

    /** What the drawing on each thread is of, and the textures of the atlas in use. */
    static final class Water {
        static final ThreadLocal<Spring> NOW = new ThreadLocal<>();
        private static volatile MaterialSet materials;
        private static final Map<Identifier, TextureAtlasSprite> SPRITES = new ConcurrentHashMap<>();

        /** A new renderer, after resources (re)loaded: its textures are the ones now. */
        static void renewed(Object set) {
            materials = (MaterialSet) set;
            SPRITES.clear();
        }

        static void begin(Object fluid) {
            if (((FluidState) fluid).getType() instanceof Spring.Flow f) {
                NOW.set(f.spring());
            } else {
                NOW.remove();
            }
        }

        static boolean ready() {
            return materials != null;
        }

        @SuppressWarnings("deprecation") // the blocks atlas, as the game names it for its own water
        static TextureAtlasSprite sprite(Identifier id) {
            return SPRITES.computeIfAbsent(id, k -> materials.get(new Material(TextureAtlas.LOCATION_BLOCKS, k)));
        }
    }
}
