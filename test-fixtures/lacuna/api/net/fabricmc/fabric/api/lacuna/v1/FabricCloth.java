package net.fabricmc.fabric.api.lacuna.v1;

/** Injected into the game's Cloth (fabric.mod.json's loom:injected_interfaces). */
public interface FabricCloth {
    default void hem() {
    }

    default int pleat(int folds) {
        return folds;
    }

    default void fold() {
    }

    default void tuck() {
    }

    static void press() {
    }
}
