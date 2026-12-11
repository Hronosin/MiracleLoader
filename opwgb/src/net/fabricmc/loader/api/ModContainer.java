package net.fabricmc.loader.api;

import net.fabricmc.loader.api.metadata.ModMetadata;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** OPWGB's stand-in for Fabric's: one loaded mod, a MiracleLoader one included. */
public interface ModContainer {
    ModMetadata getMetadata();

    List<Path> getRootPaths();

    default Path getRootPath() {
        return getRootPaths().getFirst();
    }

    default Optional<Path> findPath(String file) {
        for (Path root : getRootPaths()) {
            Path p = root.resolve(file.replace("/", root.getFileSystem().getSeparator()));
            if (java.nio.file.Files.exists(p)) {
                return Optional.of(p);
            }
        }
        return Optional.empty();
    }

    default net.fabricmc.loader.api.metadata.ModOrigin getOrigin() {
        List<Path> paths = getRootPaths();
        return new net.fabricmc.loader.api.metadata.ModOrigin() {
            @Override
            public Kind getKind() {
                return Kind.UNKNOWN;
            }

            @Override
            public List<Path> getPaths() {
                throw new UnsupportedOperationException("not a path: " + paths);
            }

            @Override
            public String getParentModId() {
                throw new UnsupportedOperationException();
            }

            @Override
            public String getParentSubLocation() {
                throw new UnsupportedOperationException();
            }
        };
    }

    /** {@link #findPath}, or where it would be. */
    @Deprecated
    default Path getPath(String file) {
        return findPath(file).orElse(getRootPath().resolve(file));
    }

    default Optional<ModContainer> getContainingMod() {
        return Optional.empty();
    }

    default java.util.Collection<ModContainer> getContainedMods() {
        return List.of();
    }
}
