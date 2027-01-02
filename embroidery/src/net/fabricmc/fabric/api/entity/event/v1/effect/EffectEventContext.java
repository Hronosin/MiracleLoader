package net.fabricmc.fabric.api.entity.event.v1.effect;

/** Miracle Embroidery's stand-in for Fabric API's: what caused a mob effect event, a command or not. */
public interface EffectEventContext {

    /** Whether a command did it. */
    boolean isFromCommand();

    /** The command's name (its first word), or null when no command did it. */
    String commandName();
}
