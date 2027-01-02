package net.fabricmc.fabric.api.event.registry;

import io.github.hronosin.miracle.embroidery.Spools;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;

/** Miracle Embroidery's stand-in for Fabric API's: the attributes of a registry, by its key. */
public interface RegistryAttributeHolder {
    static RegistryAttributeHolder get(ResourceKey<?> registryKey) {
        return Spools.attributes(registryKey);
    }

    static RegistryAttributeHolder get(Registry<?> registry) {
        return get(registry.key());
    }

    RegistryAttributeHolder addAttribute(RegistryAttribute attribute);

    boolean hasAttribute(RegistryAttribute attribute);
}
