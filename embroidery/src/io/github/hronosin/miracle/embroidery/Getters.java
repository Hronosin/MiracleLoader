package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.blockgetter.v2.RenderDataBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.lang.reflect.Field;

/**
 * What Fabric API's block getters answer: a block entity's render data, and biomes from a level
 * or from the level a chunk section is drawn from (the client's {@code RenderSectionRegion}).
 */
public final class Getters {
    private static final String REGION = "net.minecraft.client.renderer.chunk.RenderSectionRegion";
    private static volatile Field regionLevel;

    private Getters() {
    }

    public static Object renderData(Object getter, BlockPos pos) {
        BlockEntity be = ((BlockGetter) getter).getBlockEntity(pos);
        return (Object) be instanceof RenderDataBlockEntity data ? data.getRenderData() : null;
    }

    public static boolean hasBiomes(Object getter) {
        return levelOf(getter) != null;
    }

    public static Holder<Biome> biome(Object getter, BlockPos pos) {
        LevelReader level = levelOf(getter);
        return level == null ? null : level.getBiome(pos);
    }

    /** The level to ask biomes of: the getter, or the level of the region a section is drawn from. */
    private static LevelReader levelOf(Object getter) {
        if (getter instanceof LevelReader level) {
            return level;
        }
        if (getter.getClass().getName().equals(REGION)) {
            try {
                Field f = regionLevel;
                if (f == null) {
                    f = getter.getClass().getDeclaredField("level");
                    f.setAccessible(true);
                    regionLevel = f;
                }
                return (LevelReader) f.get(getter);
            } catch (ReflectiveOperationException e) {
                return null;
            }
        }
        return null;
    }
}
