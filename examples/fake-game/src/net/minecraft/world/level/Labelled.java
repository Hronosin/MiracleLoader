package net.minecraft.world.level;

/** Something with a tag: an interface's default, for a translated mixin to override and call as super. */
public interface Labelled {
    default String tag() {
        return "plain";
    }
}
