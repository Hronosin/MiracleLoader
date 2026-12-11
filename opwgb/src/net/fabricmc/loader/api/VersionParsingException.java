package net.fabricmc.loader.api;

/** OPWGB's stand-in for Fabric's: a version that isn't one. */
public class VersionParsingException extends Exception {
    public VersionParsingException() {
    }

    public VersionParsingException(String message) {
        super(message);
    }

    public VersionParsingException(Throwable cause) {
        super(cause);
    }

    public VersionParsingException(String message, Throwable cause) {
        super(message, cause);
    }
}
