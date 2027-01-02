package net.fabricmc.fabric.api.resource;

import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

/** Miracle Embroidery's stand-in for Fabric API's (resource loader v0): a listener with an id that reloads all at once. */
public interface SimpleSynchronousResourceReloadListener extends IdentifiableResourceReloadListener, ResourceManagerReloadListener {
}
