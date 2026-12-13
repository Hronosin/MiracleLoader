package net.fabricmc.fabric.api.resource.v1;

import io.github.hronosin.miracle.embroidery.Reloads;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.world.flag.FeatureFlagSet;

/**
 * Miracle Embroidery's stand-in for Fabric API's: a mod's part in reloading resources (the
 * client's assets) or data (the server's), ordered among the game's own and other mods'; and a
 * mod's built-in packs.
 */
public interface ResourceLoader {
    PreparableReloadListener.StateKey<HolderLookup.Provider> REGISTRY_LOOKUP_KEY = new PreparableReloadListener.StateKey<>();
    PreparableReloadListener.StateKey<FeatureFlagSet> FEATURE_FLAG_SET_KEY = new PreparableReloadListener.StateKey<>();

    /** The loader for the client's resources or the server's data. */
    static ResourceLoader get(PackType type) {
        return Reloads.of(type);
    }

    /** {@code listener} reloads with the game's, after them unless ordered otherwise; one id once. */
    void registerReloadListener(Identifier id, PreparableReloadListener listener);

    /** The listener {@code first} reloads before {@code second} (either a mod's, or the game's by {@code ResourceReloaderKeys}). */
    void addListenerOrdering(Identifier first, Identifier second);

    static boolean registerBuiltinPack(Identifier id, ModContainer container, PackActivationType activation) {
        return registerBuiltinPack(id, "resourcepacks/" + id.getPath(), container, Component.literal(id.getNamespace() + "/" + id.getPath()), activation);
    }

    static boolean registerBuiltinPack(Identifier id, ModContainer container, Component name, PackActivationType activation) {
        return registerBuiltinPack(id, "resourcepacks/" + id.getPath(), container, name, activation);
    }

    static boolean registerBuiltinPack(Identifier id, String subPath, ModContainer container, PackActivationType activation) {
        return registerBuiltinPack(id, subPath, container, Component.literal(id.getNamespace() + "/" + id.getPath()), activation);
    }

    /**
     * A folder in the mod's jar ({@code subPath}) as a pack, by MiracleToolChain's packs: always on
     * ({@code ALWAYS_ENABLED}), or in the resource pack menu, turned on the first time it's seen
     * ({@code DEFAULT_ENABLED}) or not ({@code NORMAL}). False when there's no such folder, or
     * (for the menu) no {@code pack.mcmeta} in it.
     */
    static boolean registerBuiltinPack(Identifier id, String subPath, ModContainer container, Component name, PackActivationType activation) {
        return Reloads.builtinPack(id, subPath, container, name, activation);
    }
}
