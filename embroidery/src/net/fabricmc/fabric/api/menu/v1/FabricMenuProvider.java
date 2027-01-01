package net.fabricmc.fabric.api.menu.v1;

/**
 * Miracle Embroidery's stand-in for Fabric API's, which Fabric API adds to the game's
 * {@code MenuProvider}: whether opening this menu closes the screen open before (true, as the
 * game does); false keeps it on the client, the server's side of the old menu closed all the same.
 */
public interface FabricMenuProvider {

    default boolean shouldCloseCurrentScreen() {
        return true;
    }
}
