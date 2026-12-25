package test.rack.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** An accessor of another Fabric mod's field (Iris's BlockRendererAccessor of Sodium's). */
@Mixin(targets = "test.shelf.Ledger")
public interface LedgerAccess {
    @Accessor("entries")
    int getEntries();
}
