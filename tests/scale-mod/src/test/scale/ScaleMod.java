package test.scale;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;
import net.minecraft.world.level.Scale;

/** Operations and negations as calls (since 1.48), each way to hook one; a load's value changed; and the mistakes. */
public final class ScaleMod implements MiracleMod {

    @Override
    public void transform(Rgct rgct) {
        rgct.target("net.minecraft.world.level.Scale")
                .method("weigh")
                .modifyArg(Rgct.operation("-", "I"), 1, (Integer tare) -> tare + 1)
                .modifyResult(Rgct.load("net", "I"), (Integer net) -> net * 100)
                .wrap(Rgct.operation("*", "I"), (Integer a, Integer b, Redirect.Call2<Integer, Integer, Integer> original) ->
                        original.call(a, b) + original.call(a, 1))
                .atCall(Rgct.operation("+", "I"), self -> System.out.println("[scale] before the sum"))
                .and()
                .method("lean")
                .redirect(Rgct.negation("I"), (Integer n) -> n * 4);
        switch (System.getProperty("scale.bad", "")) {
            case "bits" -> Rgct.operation("&", "F");
            case "type" -> Rgct.operation("+", "S");
            case "operator" -> Rgct.operation("**", "I");
            case "encore" -> rgct.target("net.minecraft.world.level.Scale").method("weigh")
                    .modifyResult(Rgct.operation("-", "I").encore(3), (Integer n) -> n);
            default -> {
            }
        }
    }

    @Override
    public void onLaunch() {
        System.out.println("[scale] weigh " + new Scale().weigh(10, 4) + ", lean " + new Scale().lean(false, 5));
    }
}
