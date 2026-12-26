package net.fabricmc.loader.language;

/** OPWGB's stand-in for Fabric's of schema 0 (deprecated there): see {@link LanguageAdapter}. */
@Deprecated
public class LanguageAdapterException extends Exception {

    public LanguageAdapterException(String message) {
        super(message);
    }

    public LanguageAdapterException(String message, Throwable cause) {
        super(message, cause);
    }
}
