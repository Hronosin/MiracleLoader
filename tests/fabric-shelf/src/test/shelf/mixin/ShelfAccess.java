package test.shelf.mixin;

import net.minecraft.world.level.Shelf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** An accessor mixin: a getter, a setter for a final field, an invoker of a private method. */
@Mixin(Shelf.class)
public interface ShelfAccess {
    @Accessor
    int getWeight();

    @Accessor("owner")
    @Mutable
    void setOwner(String owner);

    @Invoker
    String callWhose();
}
