package test.rack.mixin;

import net.minecraft.world.level.Rack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** A @ModifyArgs at a new (Leawind's Third Person's KeyboardInputMixin, at new Vec2(...)): the arguments swapped and changed. */
@Mixin(Rack.class)
public abstract class RackHookMixin {
    @ModifyArgs(method = "hang", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Hook;<init>(FF)V"))
    private void rackmod$hook(Args args) {
        float forward = args.get(0);
        float left = args.get(1);
        args.setAll(left, forward + 10f);
    }
}
