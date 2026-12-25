package test.body;

/** Grafted onto Player: the body its getJumpPower gets. */
public interface Body {
    default float body_mod$jumpPower() {
        return 0.84f;
    }

    /** In Math.min's place in heal: the call's values, then heal's argument. */
    default int body_mod$min(int a, int b, int amount) {
        return Math.max(a, b) + amount * 100;
    }
}
