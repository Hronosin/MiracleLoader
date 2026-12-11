package net.fabricmc.loader.api;

/** OPWGB's stand-in for Fabric's: a version, as the mod wrote it. */
public interface Version extends Comparable<Version> {
    String getFriendlyString();

    /** A version from text: a semantic one when it is one, else as written. */
    static Version parse(String string) throws VersionParsingException {
        return io.github.hronosin.miracle.opwgb.run.Versions.parse(string, false);
    }
}
