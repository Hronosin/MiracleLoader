package org.spongepowered.asm.mixin.injection.callback;

/** OPWGB's stand-in for Mixin's: cancelling what can't be cancelled. */
public class CancellationException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public CancellationException(String message) {
        super(message);
    }
}
