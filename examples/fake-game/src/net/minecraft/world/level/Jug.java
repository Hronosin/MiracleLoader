package net.minecraft.world.level;

import java.util.ArrayList;
import java.util.List;

/** A jug: methods a mod wraps whole (MixinExtras' @WrapMethod), sharing values with injections into them (@Share). */
public class Jug {
    public static final List<String> LOG = new ArrayList<>();

    public String fill(String what) {
        LOG.add("body:" + what);
        return "filled:" + what;
    }

    public int depth(int n) {
        LOG.add("depth-body:" + n);
        return n <= 0 ? 0 : 1 + depth(n - 1);
    }
}
