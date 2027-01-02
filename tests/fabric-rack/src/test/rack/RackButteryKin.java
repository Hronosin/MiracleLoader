package test.rack;

import net.minecraft.world.level.Buttery;

/** The buttery's kin: the abstract method of RackKin given as a default (Architectury's InjectedBlockExtension). */
public interface RackButteryKin extends RackKin<String> {
    @Override
    default String rackmod$kin() {
        return ((Buttery) this).label();
    }
}
