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
}
