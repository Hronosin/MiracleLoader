package net.fabricmc.fabric.api.menu.v1;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a menu opened with data for the client's side of
 * it. {@code ServerPlayer.openMenu} sends the client Fabric's {@code fabric-menu-api-v1:open_screen}
 * payload (the menu's id, number, title and this data, written by its {@link ExtendedMenuType}'s
 * codec) instead of the game's packet; the menu must be an {@link ExtendedMenuType}'s.
 */
public interface ExtendedMenuProvider<D> extends MenuProvider {

    D getScreenOpeningData(ServerPlayer player);
}
