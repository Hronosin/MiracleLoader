package net.fabricmc.loader.api;

/** OPWGB's stand-in for Fabric's: a language adapter couldn't make an entrypoint. */
public class LanguageAdapterException extends Exception {

    public LanguageAdapterException(String message) {
        super(message);
    }

    public LanguageAdapterException(Throwable cause) {
        super(cause);
    }

    public LanguageAdapterException(String message, Throwable cause) {
        super(message, cause);
    }
}
