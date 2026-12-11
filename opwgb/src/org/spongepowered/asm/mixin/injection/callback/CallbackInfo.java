package org.spongepowered.asm.mixin.injection.callback;

/**
 * OPWGB's stand-in for Mixin's: what an {@code @Inject} handler gets. Cancelling it makes the
 * method return right there (RGCT's {@code ctx.cancel()}), as long as the injection said
 * {@code cancellable = true}.
 */
public class CallbackInfo {

    private final String name;
    private final boolean cancellable;
    private boolean cancelled;

    public CallbackInfo(String name, boolean cancellable) {
        this.name = name;
        this.cancellable = cancellable;
    }

    public String getId() {
        return name;
    }

    public boolean isCancellable() {
        return cancellable;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public void cancel() {
        if (!cancellable) {
            throw new CancellationException("The call " + name + " is not cancellable.");
        }
        cancelled = true;
    }

    @Override
    public String toString() {
        return "CallbackInfo[" + name + ", cancellable=" + cancellable + ", cancelled=" + cancelled + "]";
    }
}
