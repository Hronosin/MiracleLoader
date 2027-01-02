package test.rack;

/** What a kin answers: abstract here, given by a default one interface down (Architectury's InjectedRegistryEntryExtension). */
public interface RackKin<T> {
    T rackmod$kin();

    default String rackmod$kinName() {
        return "kin of " + rackmod$kin();
    }
}
