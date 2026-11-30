package test.graft;

/** Grafted onto Entity: every entity (Steve included, a Player) counts its jumps and carries a few things. */
public interface Jumps {
    int graft_mod$jumps();

    void graft_mod$jumps(int value);

    String graft_mod$tag();

    void graft_mod$tag(String value);

    long graft_mod$far();               // wide: two slots

    void graft_mod$far(long value);

    double graft_mod$height();          // wide too

    void graft_mod$height(double value);

    boolean graft_mod$seen();           // only read: never set, stays false

    default int graft_mod$jump() {
        graft_mod$jumps(graft_mod$jumps() + 1);
        return graft_mod$jumps();
    }
}
