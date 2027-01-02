package net.fabricmc.fabric.api.event.registry;

import com.mojang.serialization.Lifecycle;
import net.minecraft.core.DefaultedMappedRegistry;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

import java.util.EnumSet;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a mod's own registry, made and put into the game's
 * registry of registries (so it freezes, and is looked up, with the game's).
 */
public final class FabricRegistryBuilder<T, R extends WritableRegistry<T>> {
    private final R registry;
    private final EnumSet<RegistryAttribute> attributes = EnumSet.noneOf(RegistryAttribute.class);

    public static <T, R extends WritableRegistry<T>> FabricRegistryBuilder<T, R> from(R registry) {
        return new FabricRegistryBuilder<>(registry);
    }

    public static <T> FabricRegistryBuilder<T, MappedRegistry<T>> create(ResourceKey<Registry<T>> registryKey) {
        return from(new MappedRegistry<>(registryKey, Lifecycle.stable(), false));
    }

    public static <T> FabricRegistryBuilder<T, DefaultedMappedRegistry<T>> createDefaulted(ResourceKey<Registry<T>> registryKey, Identifier defaultId) {
        return from(new DefaultedMappedRegistry<>(defaultId.toString(), registryKey, Lifecycle.stable(), false));
    }

    public static <T> FabricRegistryBuilder<T, MappedRegistry<T>> create(Class<T> type, Identifier registryId) {
        return create(ResourceKey.createRegistryKey(registryId));
    }

    public static <T> FabricRegistryBuilder<T, DefaultedMappedRegistry<T>> createDefaulted(Class<T> type, Identifier registryId, Identifier defaultId) {
        return createDefaulted(ResourceKey.createRegistryKey(registryId), defaultId);
    }

    private FabricRegistryBuilder(R registry) {
        if (!registry.key().registry().equals(Registries.ROOT_REGISTRY_NAME)) {
            throw new IllegalArgumentException("Registry key must use " + Registries.ROOT_REGISTRY_NAME + " as its root: " + registry.key());
        }
        this.registry = registry;
        attribute(RegistryAttribute.MODDED);
    }

    public FabricRegistryBuilder<T, R> attribute(RegistryAttribute attribute) {
        attributes.add(attribute);
        return this;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public R buildAndRegister() {
        ResourceKey<?> key = registry.key();
        for (RegistryAttribute attribute : attributes) {
            RegistryAttributeHolder.get(key).addAttribute(attribute);
        }
        ((WritableRegistry) BuiltInRegistries.REGISTRY).register(key, registry, RegistrationInfo.BUILT_IN);
        return registry;
    }
}
