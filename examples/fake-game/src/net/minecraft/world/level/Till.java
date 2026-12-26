package net.minecraft.world.level;

/** A till: a public method a mod's @Invoker is named as; a field stored from an argument. */
public class Till {
    public String count() {
        return "7";
    }

    private String drawer;

    public String stash(String what) {
        this.drawer = what;
        return "drawer " + drawer + " of " + what;
    }

    public String tally() {
        return "tally:" + count();
    }
}
