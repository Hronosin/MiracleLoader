package test.lacuna;

import net.fabricmc.fabric.api.lacuna.v1.Needle;
import net.fabricmc.fabric.api.lacuna.v1.Seam;
import net.fabricmc.fabric.api.lacuna.v1.Unstitched;

public class Tailor {
    public static void work() {
        Needle n = new Needle();
        Needle.sew(n.toString());       // there; toString is Object's
        n.knot();                       // there: Thread's default
        n.tear();                       // missing
        Unstitched.mend();              // a missing class
        Seam s = () -> { };             // a missing class, named only by the lambda
        Needle.sew(s);
        System.out.println(Needle.eye);
    }
}
