package net.fabricmc.fabric.api.resource.v1;

import io.github.hronosin.miracle.embroidery.Reloads;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a mod's part in reloading resources (the
 * client's assets) or data (the server's), after the game's own.
 */
public interface ResourceLoader {

    /** The loader for the client's resources or the server's data. */
    static ResourceLoader get(PackType type) {
        return Reloads.of(type);
    }

    /** {@code listener} reloads with the game's, after them; one id once. */
    void registerReloadListener(Identifier id, PreparableReloadListener listener);
}
