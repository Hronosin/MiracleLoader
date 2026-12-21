package test.shelf;

/** The mod's own interface with a default, which its mixin overrides and calls as super. */
public interface Stamped {
    default String stamp() {
        return "stamp";
    }
}
