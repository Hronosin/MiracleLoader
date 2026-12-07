package net.fabricmc.fabric.api.event;

/** A stand-in with the real one's name, for compiling OPWGB's test mods; not Fabric API's code. */
public abstract class Event<T> {
    public abstract void register(T listener);
}
