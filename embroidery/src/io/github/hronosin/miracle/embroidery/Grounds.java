package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.util.List;

/** Where a key may work: Fabric's own contexts ({@link Keys}). */
public enum Grounds implements KeyMappingContext {
    IN_GAME, IN_SCREEN, ALL;

    @Override
    public boolean isActive(Minecraft client) {
        return this == ALL || (client.gui.screen() == null) == (this == IN_GAME);
    }

    @Override
    public boolean conflicts(KeyMappingContext other) {
        return this == ALL || this == other;
    }

    /** Some screens: they overlap when one's class is the other's, or below it. */
    public record Screens(List<Class<? extends Screen>> classes) implements KeyMappingContext {

        @Override
        public boolean isActive(Minecraft client) {
            Screen now = client.gui.screen();
            return classes.stream().anyMatch(c -> c.isInstance(now));
        }

        @Override
        public boolean conflicts(KeyMappingContext other) {
            return other == IN_SCREEN || other instanceof Screens(List<Class<? extends Screen>> theirs)
                    && classes.stream().anyMatch(a -> theirs.stream().anyMatch(b -> a.isAssignableFrom(b) || b.isAssignableFrom(a)));
        }
    }
}
