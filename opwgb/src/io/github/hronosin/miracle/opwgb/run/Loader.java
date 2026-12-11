package io.github.hronosin.miracle.opwgb.run;

import io.github.hronosin.miracle.api.Mods;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.MappingResolver;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.metadata.CustomValue;
import net.fabricmc.loader.api.metadata.ModMetadata;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Fabric Loader, as MiracleLoader answers it: {@link FabricLoader#getInstance()}. */
public final class Loader implements FabricLoader {

    public static final Loader INSTANCE = new Loader();

    private static final MappingResolver NAMES = new MappingResolver() {
    };

    private final Map<String, ModContainer> containers = new ConcurrentHashMap<>();

    private Loader() {
    }

    @Override
    public MappingResolver getMappingResolver() {
        return NAMES;
    }

    @Override
    public Optional<ModContainer> getModContainer(String id) {
        return Mods.get(id).map(this::container);
    }

    @Override
    public Collection<ModContainer> getAllMods() {
        List<ModContainer> out = new ArrayList<>();
        Mods.all().forEach(m -> out.add(container(m)));
        return out;
    }

    @Override
    public boolean isModLoaded(String id) {
        return Mods.isLoaded(id) || id.equals("fabricloader") || id.equals("minecraft") || id.equals("java");
    }

    @Override
    public boolean isDevelopmentEnvironment() {
        return false;
    }

    @Override
    public EnvType getEnvironmentType() {
        return Mods.game().client() ? EnvType.CLIENT : EnvType.SERVER;
    }

    @Override
    public Path getGameDir() {
        return Path.of("").toAbsolutePath();
    }

    @Override
    public Path getConfigDir() {
        Path dir = getGameDir().resolve("config");
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            // Fabric makes it too; a mod that writes there will say what went wrong
        }
        return dir;
    }

    @Override
    public Object getGameInstance() {
        return null;
    }

    @Override
    public String[] getLaunchArguments(boolean sanitize) {
        return new String[0];
    }

    private ModContainer container(Mods.Mod m) {
        return containers.computeIfAbsent(m.id(), k -> new Container(m));
    }

    /** A version as written: compared as MiracleLoader compares versions, number by number. */
    record Ver(String text) implements Version {
        @Override
        public String getFriendlyString() {
            return text;
        }

        @Override
        public int compareTo(Version o) {
            String[] a = text.split("[.+-]");
            String[] b = o.getFriendlyString().split("[.+-]");
            for (int i = 0; i < Math.max(a.length, b.length); i++) {
                String x = i < a.length ? a[i] : "0";
                String y = i < b.length ? b[i] : "0";
                int c;
                try {
                    c = Long.compare(Long.parseLong(x), Long.parseLong(y));
                } catch (NumberFormatException e) {
                    c = x.compareTo(y);
                }
                if (c != 0) {
                    return c;
                }
            }
            return 0;
        }

        @Override
        public String toString() {
            return text;
        }
    }

    private static final class Container implements ModContainer, ModMetadata {
        private final Mods.Mod mod;
        private volatile List<Path> roots;

        Container(Mods.Mod mod) {
            this.mod = mod;
        }

        @Override
        public ModMetadata getMetadata() {
            return this;
        }

        @Override
        public List<Path> getRootPaths() {
            if (roots == null) {
                try {
                    FileSystem fs = FileSystems.newFileSystem(mod.jar());
                    roots = List.of(fs.getPath("/"));
                } catch (IOException | RuntimeException e) {
                    roots = List.of();
                }
            }
            return roots;
        }

        @Override
        public String getType() {
            return "fabric";
        }

        @Override
        public String getId() {
            return mod.id();
        }

        @Override
        public Version getVersion() {
            return new Ver(mod.version());
        }

        @Override
        public String getName() {
            return mod.name();
        }

        @Override
        public String getDescription() {
            return "";
        }

        @Override
        public Map<String, CustomValue> getCustomValues() {
            return Map.of();
        }
    }
}
