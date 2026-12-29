package io.github.hronosin.miracle.embroidery;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/** Mods' keys: put into the game's options as it loads them, so options.txt keeps their bindings. */
public final class Keys {

    private static final List<KeyMapping> KEYS = new ArrayList<>();
    private static Options options;

    private Keys() {
    }

    public static synchronized KeyMapping register(KeyMapping key) {
        if (KEYS.contains(key)) {
            throw new IllegalArgumentException("Attempted to register a key mapping twice: " + key.getName());
        }
        KEYS.add(key);
        if (options != null) {
            put(options);       // late: in the controls, but its binding wasn't read from options.txt
        }
        return key;
    }

    /** Every key registered, as they come: the list itself. */
    public static List<KeyMapping> all() {
        return KEYS;
    }

    public static InputConstants.Key bound(KeyMapping key) {
        return (InputConstants.Key) Reach.KEY.get(key);
    }

    /** Options.load(), at its head: ours join the array it reads bindings into. */
    static synchronized void load(Object self) {
        options = (Options) self;
        put(options);
    }

    private static void put(Options o) {
        if (KEYS.isEmpty()) {
            return;
        }
        try {
            List<KeyMapping> all = new ArrayList<>(List.of(o.keyMappings));
            for (KeyMapping k : KEYS) {
                if (!all.contains(k)) {
                    all.add(k);
                }
            }
            Reach.KEY_MAPPINGS.set(o, all.toArray(KeyMapping[]::new));
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Embroidery: can't put mods' keys into the game's options", e);
        }
    }

    /** What's protected or final in the game, reached once. */
    private static final class Reach {
        static final VarHandle KEY;
        static final Field KEY_MAPPINGS;

        static {
            try {
                KEY = MethodHandles.privateLookupIn(KeyMapping.class, MethodHandles.lookup())
                        .findVarHandle(KeyMapping.class, "key", InputConstants.Key.class);
                KEY_MAPPINGS = Options.class.getDeclaredField("keyMappings");
                KEY_MAPPINGS.setAccessible(true);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }
    }
}
