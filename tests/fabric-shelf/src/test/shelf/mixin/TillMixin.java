package test.shelf.mixin;

import net.minecraft.world.level.Till;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** An argument set one instruction before a field's store (1.46; Architectury's Gui.setScreen): the value stored is the one set. */
@Mixin(Till.class)
public class TillMixin {
    @ModifyVariable(method = "stash", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lnet/minecraft/world/level/Till;drawer:Ljava/lang/String;", shift = At.Shift.BY, by = -1), argsOnly = true)
    private String shelfmod$stash(String what) {
        return what.toUpperCase();
    }
}
