package net.fabricmc.fabric.impl.client.keymapping;

import io.github.hronosin.miracle.embroidery.Keys;
import net.minecraft.client.KeyMapping;

import java.util.List;

/**
 * Miracle Embroidery's stand-in for a class of Fabric API's own: mods reach for its list of mods'
 * keys with an accessor (Controlify, to offer them to a controller), so it's here under its name.
 */
public final class KeyMappingRegistryImpl {

    private static final List<KeyMapping> MODDED_KEY_BINDINGS = Keys.all();

    private KeyMappingRegistryImpl() {
    }
}
