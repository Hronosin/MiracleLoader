package io.github.hronosin.miracle.embroidery;

import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.ReloadableResourceManager;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Mods' reload listeners: the client's join its resource manager's, the server's its data's; after the game's. */
public final class Reloads implements ResourceLoader {

    private static final Reloads CLIENT = new Reloads();
    private static final Reloads SERVER = new Reloads();
    private static final Set<Object> JOINED = Collections.newSetFromMap(new WeakHashMap<>());

    private final Map<Identifier, PreparableReloadListener> listeners = new LinkedHashMap<>();

    private Reloads() {
    }

    public static ResourceLoader of(PackType type) {
        return type == PackType.CLIENT_RESOURCES ? CLIENT : SERVER;
    }

    @Override
    public synchronized void registerReloadListener(Identifier id, PreparableReloadListener listener) {
        if (listeners.containsKey(id)) {
            throw new IllegalArgumentException("A reload listener " + id + " is there already");
        }
        listeners.put(id, java.util.Objects.requireNonNull(listener, "listener"));
    }

    private synchronized List<PreparableReloadListener> all() {
        return new ArrayList<>(listeners.values());
    }

    /** A resource manager about to reload: a client one gets the mods' listeners, once. */
    static void beforeReload(Object manager) {
        ReloadableResourceManager m = (ReloadableResourceManager) manager;
        if (Reach.type(m) != PackType.CLIENT_RESOURCES) {
            return;
        }
        synchronized (JOINED) {
            if (!JOINED.add(m)) {
                return;
            }
        }
        CLIENT.all().forEach(m::registerReloadListener);
    }

    /** The server's data listeners, with the mods' after. */
    @SuppressWarnings("unchecked")
    static Object serverListeners(Object list) {
        List<PreparableReloadListener> ours = SERVER.all();
        if (ours.isEmpty()) {
            return list;
        }
        List<PreparableReloadListener> out = new ArrayList<>((List<PreparableReloadListener>) list);
        out.addAll(ours);
        return out;
    }

    private static final class Reach {
        private static final Field TYPE;

        static {
            try {
                TYPE = ReloadableResourceManager.class.getDeclaredField("type");
                TYPE.setAccessible(true);
            } catch (NoSuchFieldException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        static PackType type(ReloadableResourceManager m) {
            try {
                return (PackType) TYPE.get(m);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
