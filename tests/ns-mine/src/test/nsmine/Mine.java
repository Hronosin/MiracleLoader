package test.nsmine;

import io.github.hronosin.miracle.api.MiracleMod;
import io.github.hronosin.miracle.api.Mods;
import legacy.LegacyClient;

import java.util.ServiceLoader;
import java.util.function.Supplier;

public final class Mine implements MiracleMod {
    @Override
    public void onLaunch() {
        try {
            LegacyClient me = new LegacyClient();
            System.out.println("[ns-mine] " + me.get() + "; " + LegacyClient.note());
            System.out.println("[ns-mine] by its name: " + ((LegacyClient) Class.forName("legacy.LegacyClient").getConstructor().newInstance()).get());
            for (Supplier<?> s : ServiceLoader.load(Supplier.class, getClass().getClassLoader())) {
                System.out.println("[ns-mine] a service: " + s.get());
            }
            Supplier<LegacyClient> made = LegacyClient::new;
            System.out.println("[ns-mine] record: " + LegacyClient.Skin.class.getRecordComponents()[1].getGenericType().getTypeName()
                    + ", " + new LegacyClient.Skin<>(made.get(), null).of().get());
            System.out.println("[ns-mine] whose: " + Mods.owner(LegacyClient.class).map(Mods.Mod::id).orElse("nobody"));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
