package net.fabricmc.loader.api;

/** OPWGB's stand-in for Fabric's: an entrypoint that couldn't be made or run. */
public class EntrypointException extends RuntimeException {
    private final String key;

    public EntrypointException(String key, Throwable cause) {
        super("Exception while loading entries for entrypoint '" + key + "'", cause);
        this.key = key;
    }

    public EntrypointException(String key, String causingMod, Throwable cause) {
        super("Exception while loading entries for entrypoint '" + key + "' provided by '" + causingMod + "'", cause);
        this.key = key;
    }

    public String getKey() {
        return key;
    }
}
