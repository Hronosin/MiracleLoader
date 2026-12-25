package io.github.hronosin.miracle.embroidery.bobbin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

/** How storages and contexts name what they wrap, in their toString and crash reports: as Fabric API names it. */
public final class Hems {

    private Hems() {
    }

    public static String forGlobalPos(Level level, BlockPos pos) {
        String dimension = level != null ? level.dimensionTypeRegistration().getRegisteredName() : "<no dimension>";
        return dimension + "@" + pos.toShortString();
    }

    public static String forPlayer(Player player) {
        return player.getDisplayName() + "/" + player.getStringUUID();
    }

    public static String forInventory(Container container) {
        if (container == null) {
            return "~~NULL~~";
        }
        if (container instanceof Inventory inventory) {
            return forPlayer(inventory.player);
        }
        String named = container.toString();
        if (container instanceof BlockEntity be) {
            named += " (%s, %s)".formatted(be.getBlockState(), forGlobalPos(be.getLevel(), be.getBlockPos()));
        }
        return named;
    }
}
