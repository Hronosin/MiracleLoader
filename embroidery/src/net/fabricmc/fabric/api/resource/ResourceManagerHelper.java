package net.fabricmc.fabric.api.resource;

import io.github.hronosin.miracle.embroidery.Reloads;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;

import java.util.function.Function;

/**
 * Miracle Embroidery's stand-in for Fabric API's (resource loader v0): reload listeners and
 * built-in packs, the old way, standing on {@link ResourceLoader} as Fabric's own v0 does.
 */
public interface ResourceManagerHelper {
    default void addReloadListener(IdentifiableResourceReloadListener listener) {
        registerReloadListener(listener);
    }

    /** {@code listener} under its id, after each of its dependencies. */
    void registerReloadListener(IdentifiableResourceReloadListener listener);

    /** A server data listener made, each reload, from the reload's registries. */
    void registerReloadListener(Identifier identifier, Function<HolderLookup.Provider, IdentifiableResourceReloadListener> listenerFactory);

    static ResourceManagerHelper get(PackType type) {
        return Reloads.helper(type);
    }

    static boolean registerBuiltinResourcePack(Identifier id, ModContainer container, ResourcePackActivationType activationType) {
        return ResourceLoader.registerBuiltinPack(id, container, activationType.replacement);
    }

    static boolean registerBuiltinResourcePack(Identifier id, ModContainer container, Component displayName, ResourcePackActivationType activationType) {
        return ResourceLoader.registerBuiltinPack(id, container, displayName, activationType.replacement);
    }

    static boolean registerBuiltinResourcePack(Identifier id, ModContainer container, String displayName, ResourcePackActivationType activationType) {
        return ResourceLoader.registerBuiltinPack(id, container, Component.literal(displayName), activationType.replacement);
    }

    static boolean registerBuiltinResourcePack(Identifier id, String subPath, ModContainer container, boolean enabledByDefault) {
        return Reloads.builtinPack(id, subPath, container, Component.literal(id.getNamespace() + "/" + id.getPath()),
                enabledByDefault ? PackActivationType.DEFAULT_ENABLED : PackActivationType.NORMAL);
    }
}
