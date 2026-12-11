package org.spongepowered.asm.mixin.injection.callback;

/**
 * OPWGB's stand-in for Mixin's: a {@link CallbackInfo} for a method that returns something.
 * Setting the return value cancels, as in Mixin: the method returns it.
 */
public class CallbackInfoReturnable<R> extends CallbackInfo {

    private R returnValue;

    public CallbackInfoReturnable(String name, boolean cancellable) {
        super(name, cancellable);
    }

    public CallbackInfoReturnable(String name, boolean cancellable, R returnValue) {
        super(name, cancellable);
        this.returnValue = returnValue;
    }

    public R getReturnValue() {
        return returnValue;
    }

    public void setReturnValue(R returnValue) {
        cancel();
        this.returnValue = returnValue;
    }

    // what Mixin's generated code reads; a handler may call them too
    public byte getReturnValueB() { return (Byte) returnValue; }
    public char getReturnValueC() { return (Character) returnValue; }
    public double getReturnValueD() { return (Double) returnValue; }
    public float getReturnValueF() { return (Float) returnValue; }
    public int getReturnValueI() { return (Integer) returnValue; }
    public long getReturnValueJ() { return (Long) returnValue; }
    public short getReturnValueS() { return (Short) returnValue; }
    public boolean getReturnValueZ() { return (Boolean) returnValue; }
}
