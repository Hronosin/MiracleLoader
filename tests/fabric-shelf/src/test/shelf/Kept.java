package test.shelf;

/** The mod's own interface, given to a game interface by a mixin with nothing else in it (Lithium's ContainerMixin). */
public interface Kept {
    default String shelfmod$kept() {
        return "kept";
    }
}
