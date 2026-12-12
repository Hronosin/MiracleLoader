package net.fabricmc.loader.api;

import net.fabricmc.api.EnvType;

import java.nio.file.Path;
import java.util.Collection;
import java.util.Optional;

/**
 * OPWGB's stand-in for Fabric Loader: what a translated mod asks of its loader, answered by
 * MiracleLoader. Every mod is here, MiracleLoader's own included; the game's names are its own.
 */
public interface FabricLoader {

    static FabricLoader getInstance() {
        return io.github.hronosin.miracle.opwgb.run.Loader.INSTANCE;
    }

    MappingResolver getMappingResolver();

    Optional<ModContainer> getModContainer(String id);

    Collection<ModContainer> getAllMods();

    boolean isModLoaded(String id);

    boolean isDevelopmentEnvironment();

    EnvType getEnvironmentType();

    Path getGameDir();

    Path getConfigDir();

    Object getGameInstance();

    String[] getLaunchArguments(boolean sanitize);

    /** The game's version, as it calls itself ({@code 26.3}). */
    default String getRawGameVersion() {
        return io.github.hronosin.miracle.api.Mods.game().version();
    }

    /** Every mod's entrypoints for {@code key} (fabric.mod.json's "entrypoints"), made as {@code type}. */
    <T> java.util.List<T> getEntrypoints(String key, Class<T> type);

    <T> java.util.List<net.fabricmc.loader.api.entrypoint.EntrypointContainer<T>> getEntrypointContainers(String key, Class<T> type);

    default <T> void invokeEntrypoints(String key, Class<T> type, java.util.function.Consumer<? super T> invoker) {
        for (var c : getEntrypointContainers(key, type)) {
            try {
                invoker.accept(c.getEntrypoint());
            } catch (Throwable t) {
                throw new EntrypointException(key, c.getProvider().getMetadata().getId(), t);
            }
        }
    }
}
