package net.fabricmc.fabric.api.item.v1;

/** Miracle Embroidery's stand-in for Fabric API's face of {@code TooltipFlag}: whether a tooltip shows everything. */
public interface FabricTooltipFlag {

    /** No, as the game's flags: a mod's own flag may say yes. */
    default boolean shouldDisplayAllInformation() {
        return false;
    }
}
