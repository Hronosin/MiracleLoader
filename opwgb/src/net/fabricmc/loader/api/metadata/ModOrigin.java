package net.fabricmc.loader.api.metadata;

import java.nio.file.Path;
import java.util.List;

/** OPWGB's stand-in for Fabric's: where a mod came from. */
public interface ModOrigin {
    Kind getKind();

    List<Path> getPaths();

    String getParentModId();

    String getParentSubLocation();

    enum Kind {
        PATH, NESTED, UNKNOWN
    }
}
