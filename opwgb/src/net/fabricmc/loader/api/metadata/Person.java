package net.fabricmc.loader.api.metadata;

/** OPWGB's stand-in for Fabric's: an author or contributor. */
public interface Person {
    String getName();

    ContactInformation getContact();
}
