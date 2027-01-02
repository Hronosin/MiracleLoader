package test.rack;

import net.fabricmc.api.ModInitializer;
import net.minecraft.world.level.Jam;
import net.minecraft.world.level.Rack;
import test.rack.mixin.LedgerAccess;
import test.rack.mixin.RackAccess;

/** What Iris and Sodium Extra ask of Mixin, each on the game's rack (or jam), said as it comes out. */
public final class RackMod implements ModInitializer {
    @Override
    public void onInitialize() {
        Jam quince = Jam.valueOf("RACKMOD_QUINCE");
        System.out.println("[rackmod] jam: " + quince + " #" + quince.ordinal() + " sweet " + quince.sweet()
                + ", " + Jam.values().length + " jams, last " + Jam.values()[Jam.values().length - 1]
                + ", plum still " + Jam.PLUM.ordinal());
        Rack rack = new Rack("ann");
        System.out.println("[rackmod] rack: total " + rack.total() + ", " + rack.weave(1, 1, 1, 1, 1, 1, 1, 1, 1)
                + ", width " + rack.width(3) + ", " + rack.label() + ", " + rack.fill(4));
        RackAccess access = (RackAccess) rack;
        access.setMaker("bea");
        System.out.println("[rackmod] rack access: " + access.getMaker()
                + ", peg " + ((RackDuck) rack).rackmod$peg());
        System.out.println("[rackmod] rack hook: " + rack.hang(1f, 3f));
        System.out.println("[rackmod] rack hangs: " + ((RackDuck) rack).rackmod$hangAll() + ", pegs " + rack.pegs());
        try {
            Object ledger = Class.forName("test.shelf.Ledger").getConstructor().newInstance();
            System.out.println("[rackmod] ledger: " + ledger.getClass().getMethod("total").invoke(ledger)
                    + ", entries " + ((LedgerAccess) ledger).getEntries());
        } catch (ReflectiveOperationException | LinkageError e) {
            System.out.println("[rackmod] no ledger: " + e.getClass().getSimpleName());
        }
    }
}
