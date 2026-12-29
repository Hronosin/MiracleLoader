package test.sums;

import net.fabricmc.api.ModInitializer;
import net.minecraft.world.level.Gauge;
import net.minecraft.world.level.Scale;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.service.MixinService;

public class Sums implements ModInitializer {
    @Override
    public void onInitialize() {
        Scale s = new Scale();
        System.out.println("[sums] weigh " + s.weigh(10, 4));
        System.out.println("[sums] lean " + s.lean(true, 7) + " " + s.lean(false, -7));
        System.out.println("[sums] kind " + s.kind("a") + ", " + s.kind("?") + ", " + s.kind(6));
        System.out.println("[sums] fill " + s.fill(1));
        System.out.println("[sums] levers " + s.leverLeft() + " " + s.leverRight());
        System.out.println("[sums] marks: " + ((Marked) new Gauge()).sums$mark() + "; " + ((Marked) s).sums$mark());
        try {
            Class<?> c = MixinService.getService().getClassProvider().findClass("net.minecraft.world.level.Scale", false);
            System.out.println("[sums] service " + MixinService.getService().getName() + " finds it: " + (c == Scale.class)
                    + ", environment " + (MixinEnvironment.getCurrentEnvironment() != null));
        } catch (ClassNotFoundException e) {
            System.out.println("[sums] service finds nothing: " + e);
        }
    }
}
