package net.fabricmc.fabric.api.resource;

import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.PreparableReloadListener;

import java.util.Collection;
import java.util.Collections;

/** Miracle Embroidery's stand-in for Fabric API's (resource loader v0): a reload listener with an id, and the ids it goes after. */
public interface IdentifiableResourceReloadListener extends PreparableReloadListener {
    Identifier getFabricId();

    default Collection<Identifier> getFabricDependencies() {
        return Collections.emptyList();
    }
}
