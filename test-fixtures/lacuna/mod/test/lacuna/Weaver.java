package test.lacuna;

import net.fabricmc.fabric.api.lacuna.v1.Spool;
import net.minecraft.lacuna.Cloth;
import net.minecraft.lacuna.Velvet;

/** Fabric API's injected methods, called on the game's classes as a mod compiled with Loom does. */
public class Weaver {
    public static void work(Cloth cloth, Velvet velvet, Spool spool) {
        cloth.hem();                    // there: Embroidery injects FabricCloth, with hem
        cloth.pleat(2);                 // missing: Embroidery's FabricCloth hasn't it
        cloth.weft();                   // the game's own
        velvet.nap();                   // missing: Embroidery hasn't FabricVelvet
        velvet.hem();                   // there, through Cloth (seen with the game)
        velvet.fold();                  // missing, through Cloth: seen only with the game
        spool.drape();                  // Embroidery's Spool hasn't it: told only with the game
        spool.weft();                   // the game's, through Embroidery's Spool
        spool.hem();                    // there: Embroidery injects it into Cloth
        new Smock().stitch();
    }

    /** The mod's own subclass of the game's class: Cloth known through it, even without the game. */
    static class Smock extends Cloth {
        void stitch() {
            tuck();                     // missing, through the mod's own class
            weft();
        }
    }
}
