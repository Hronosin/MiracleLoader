package test.fabric.mixin;

import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** An accessor mixin: limbs, and one static one. */
@Mixin(Player.class)
public interface PlayerAccess {
    @Accessor("health")
    int getHealth();

    @Invoker("whisper")
    String callWhisper(String s);

    @Accessor("ticks")
    static int getTicks() {
        throw new AssertionError();
    }
}
