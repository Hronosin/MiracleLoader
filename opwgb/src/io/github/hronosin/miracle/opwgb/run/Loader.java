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
    private final List<Entry> entries = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final Map<String, Object> made = new ConcurrentHashMap<>();

    /**
     * One entrypoint of a translated mod's fabric.mod.json: {@code key} (main, client, modmenu...),
     * what it names, and the language adapter that makes it ({@code "default"}, or one a mod brings: {@link Adapters}).
     */
    record Entry(String modId, String key, String value, String adapter, ClassLoader loader) {
    }

    private Loader() {
    }

    @Override
    public MappingResolver getMappingResolver() {
        return NAMES;
    }

    @Override
    public Optional<ModContainer> getModContainer(String id) {
        Optional<ModContainer> mod = Mods.get(id).map(this::container);
        return mod.isPresent() ? mod : Optional.ofNullable(BuiltIn.of(id));
    }

    @Override
    public Collection<ModContainer> getAllMods() {
        List<ModContainer> out = new ArrayList<>();
        Mods.all().forEach(m -> out.add(container(m)));
        for (String id : BuiltIn.IDS) {
            if (Mods.get(id).isEmpty()) {
                out.add(BuiltIn.of(id));
            }
        }
        return out;
    }

    /**
     * The mods Fabric Loader makes up itself (since 1.43), as its MinecraftGameProvider and
     * ModDiscoverer do: the game ({@code minecraft}, named Minecraft, its version, needing the
     * Java its classes are for), Java ({@code java}, named as its VM, its specification version)
     * and Fabric Loader (its own fabric.mod.json, 0.20.1's). Fabric's type for the first two is
     * {@code builtin}, and theirs is all that's said: no description, authors or contact. Mods
     * name what they show by them: Jade's "Minecraft" under a vanilla block, say.
     */
    static final class BuiltIn implements ModContainer, ModMetadata {
        static final List<String> IDS = List.of("minecraft", "java", "fabricloader");
        private static final Map<String, BuiltIn> MADE = new ConcurrentHashMap<>();

        private final String id;
        private final String type;
        private final String name;
        private final String version;
        private final Map<String, Object> json;
        private final java.util.function.Supplier<List<Path>> where;
        private volatile List<Path> roots;

        private BuiltIn(String id, String type, String name, String version, Map<String, Object> json,
                        java.util.function.Supplier<List<Path>> where) {
            this.id = id;
            this.type = type;
            this.name = name;
            this.version = version;
            this.json = json;
            this.where = where;
        }

        static BuiltIn of(String id) {
            return IDS.contains(id) ? MADE.computeIfAbsent(id, BuiltIn::make) : null;
        }

        private static BuiltIn make(String id) {
            return switch (id) {
                case "minecraft" -> new BuiltIn(id, "builtin", "Minecraft", Mods.game().version(), Map.of(),
                        () -> jarOf("net/minecraft/server/MinecraftServer.class"));
                case "java" -> new BuiltIn(id, "builtin", System.getProperty("java.vm.name"),
                        System.getProperty("java.specification.version").replaceFirst("^1\\.", ""), Map.of(),
                        () -> List.of(Path.of(System.getProperty("java.home"))));
                default -> {
                    Map<String, Object> contact = new java.util.LinkedHashMap<>();
                    contact.put("homepage", "https://fabricmc.net");
                    contact.put("irc", "ircs://irc.esper.net:6697/fabric");
                    contact.put("issues", "https://github.com/FabricMC/fabric-loader/issues");
                    contact.put("sources", "https://github.com/FabricMC/fabric-loader");
                    yield new BuiltIn(id, "fabric", "Fabric Loader", "0.20.1", Map.of("description", "The base mod loader.",
                            "contact", contact, "license", "Apache-2.0", "authors", List.of("FabricMC"),
                            "icon", "assets/fabricloader/icon.png"), () -> jarOf("net/fabricmc/loader/api/FabricLoader.class"));
                }
            };
        }

        /** The root of the jar (or folder) a class comes from: where Fabric roots the mod. */
        private static List<Path> jarOf(String resource) {
            try {
                ClassLoader cl = Thread.currentThread().getContextClassLoader();
                java.net.URL url = (cl == null ? Loader.class.getClassLoader() : cl).getResource(resource);
                if (url == null) {
                    url = Loader.class.getClassLoader().getResource(resource);
                }
                if (url == null) {
                    return List.of();
                }
                if (url.getProtocol().equals("jar")) {
                    String file = url.getPath().substring(0, url.getPath().indexOf("!/"));
                    Path jar = Path.of(java.net.URI.create(file));
                    FileSystem fs;
                    try {
                        fs = FileSystems.newFileSystem(jar);
                    } catch (java.nio.file.FileSystemAlreadyExistsException e) {
                        fs = FileSystems.getFileSystem(java.net.URI.create("jar:" + jar.toUri()));
                    }
                    return List.of(fs.getPath("/"));
                }
                Path p = Path.of(url.toURI());
                for (String ignored : resource.split("/")) {
                    p = p.getParent();
                }
                return List.of(p);
            } catch (IOException | RuntimeException | java.net.URISyntaxException e) {
                return List.of();
            }
        }

        @Override
        public ModMetadata getMetadata() {
            return this;
        }

        @Override
        public List<Path> getRootPaths() {
            if (roots == null) {
                roots = where.get();
            }
            return roots;
        }

        @Override
        public String getType() {
            return type;
        }

        @Override
        public String getId() {
            return id;
        }

        @Override
        public Version getVersion() {
            return Versions.of(version);
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public String getDescription() {
            return json.get("description") instanceof String d ? d : "";
        }

        @Override
        public Map<String, CustomValue> getCustomValues() {
            return Map.of();
        }

        @Override
        public java.util.Collection<net.fabricmc.loader.api.metadata.Person> getAuthors() {
            return Meta.people(json.get("authors"));
        }

        @Override
        public net.fabricmc.loader.api.metadata.ContactInformation getContact() {
            return Meta.contact(json.get("contact"));
        }

        @Override
        public java.util.Collection<String> getLicense() {
            return Meta.strings(json.get("license"));
        }

        @Override
        public Optional<String> getIconPath(int size) {
            return Meta.icon(json.get("icon"), size);
        }
    }

    @Override
    public boolean isModLoaded(String id) {
        return Mods.isLoaded(id) || id.equals("fabricloader") || id.equals("minecraft") || id.equals("java")
                || Whole.MODULES.contains(id);
    }

    /**
     * Fabric API's modules Miracle Embroidery brings whole, by their ids (its
     * META-INF/embroidery/modules.txt): mods ask whether one is there before they use it. None
     * without Embroidery. Read once, when first asked.
     */
    private static final class Whole {
        static final List<String> MODULES = read();

        private static List<String> read() {
            Optional<Path> jar = Mods.get("miracle-embroidery").map(Mods.Mod::jar);
            if (jar.isEmpty() || jar.get() == null) {
                return List.of();
            }
            Path where = jar.get();
            try {
                if (Files.isDirectory(where)) {
                    return lines(where.resolve("META-INF/embroidery/modules.txt"));
                }
                try (FileSystem fs = FileSystems.newFileSystem(where)) {
                    return lines(fs.getPath("META-INF/embroidery/modules.txt"));
                }
            } catch (IOException e) {
                return List.of();
            }
        }

        private static List<String> lines(Path file) throws IOException {
            if (!Files.isRegularFile(file)) {
                return List.of();
            }
            return Files.readAllLines(file).stream().map(String::trim).filter(l -> !l.isEmpty() && !l.startsWith("#")).toList();
        }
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

    /** A translated mod's entrypoint, from its plan, for {@link #getEntrypoints} to make when asked. */
    void entry(String modId, String key, String value, String adapter, ClassLoader loader) {
        entries.add(new Entry(modId, key, value, adapter, loader));
    }

    private volatile boolean adaptersChecked;

    /**
     * Before the first entrypoint is made (every mod's own transform() done, so every entrypoint
     * known): the language adapters made, and each entrypoint's there, as Fabric Loader checks
     * them while it sets up the mods ("Could not find adapter"), so the game stops before it starts.
     */
    void adaptersChecked() {
        if (adaptersChecked) {
            return;
        }
        adaptersChecked = true;
        for (Entry e : entries) {
            Adapters.of(e.adapter(), e.modId());
        }
    }

    /** What a mod's fabric.mod.json says for {@code key} (null for none, or for a mod that isn't Fabric's). */
    Object fabricJson(String modId, String key) {
        return Mods.get(modId).map(m -> ((Container) container(m)).get(key)).orElse(null);
    }

    @Override
    public <T> List<T> getEntrypoints(String key, Class<T> type) {
        // as Fabric's EntrypointStorage.getEntrypoints: every one made; the first that can't be is thrown
        // once all are tried, the others' failures suppressed in it
        List<T> out = new ArrayList<>();
        net.fabricmc.loader.api.EntrypointException failed = null;
        for (Entry e : entries) {
            if (!e.key().equals(key)) {
                continue;
            }
            try {
                out.add(make(e, type));
            } catch (RuntimeException | LinkageError ex) {
                if (failed == null) {
                    failed = new net.fabricmc.loader.api.EntrypointException(key, e.modId(), ex);
                } else {
                    failed.addSuppressed(ex);
                }
            }
        }
        if (failed != null) {
            throw failed;
        }
        return out;
    }

    /**
     * As Fabric's (since 1.46): each container makes its entrypoint when {@link
     * net.fabricmc.loader.api.entrypoint.EntrypointContainer#getEntrypoint() getEntrypoint()} is
     * first called (Fabric's EntrypointContainerImpl), not here, so a mod that asks every mod's
     * containers for a key and takes only some (its own, say) makes only those.
     */
    @Override
    public <T> List<net.fabricmc.loader.api.entrypoint.EntrypointContainer<T>> getEntrypointContainers(String key, Class<T> type) {
        List<net.fabricmc.loader.api.entrypoint.EntrypointContainer<T>> out = new ArrayList<>();
        for (Entry e : entries) {
            if (!e.key().equals(key)) {
                continue;
            }
            ModContainer provider = getModContainer(e.modId()).orElse(null);
            out.add(new net.fabricmc.loader.api.entrypoint.EntrypointContainer<>() {
                private T instance;

                @Override
                public synchronized T getEntrypoint() {
                    if (instance == null) {
                        try {
                            instance = make(e, type);
                        } catch (RuntimeException | LinkageError ex) {
                            throw new net.fabricmc.loader.api.EntrypointException(key, e.modId(), ex);
                        }
                    }
                    return instance;
                }

                @Override
                public ModContainer getProvider() {
                    return provider;
                }

                @Override
                public String getDefinition() {
                    return e.value();
                }
            });
        }
        return out;
    }

    /**
     * An entrypoint as Fabric makes it: a class's instance (one per class and mod, whatever keys
     * name it), a static field's value, or a method as {@code type} (a static one, or one of the
     * class's instance).
     */
    <T> T make(Entry e, Class<T> type) {
        if (!e.adapter().equals("default")) {
            return adapted(e, type);
        }
        String value = e.value();
        int sep = value.indexOf("::");
        String cls = sep < 0 ? value : value.substring(0, sep);
        try {
            Class<?> c = Class.forName(cls, true, e.loader());
            if (sep < 0) {
                return type.cast(instance(e.modId(), c));
            }
            String member = value.substring(sep + 2);
            for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                if (f.getName().equals(member) && java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
                    f.setAccessible(true);
                    return type.cast(f.get(null));
                }
            }
            if (!type.isInterface()) {
                // Fabric's DefaultLanguageAdapter, after the fields, before the methods (since 1.46)
                throw new IllegalStateException("Cannot proxy method " + value + " to non-interface type " + type.getName() + "!");
            }
            java.lang.reflect.Method found = null;
            for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
                if (m.getName().equals(member) && !m.isSynthetic()) {
                    if (found != null) {
                        throw new IllegalStateException(value + ": more than one method of that name");
                    }
                    found = m;
                }
            }
            if (found == null) {
                throw new IllegalStateException(value + ": no such field or method");
            }
            found.setAccessible(true);
            java.lang.invoke.MethodHandle h = java.lang.invoke.MethodHandles.lookup().unreflect(found);
            if (!java.lang.reflect.Modifier.isStatic(found.getModifiers())) {
                h = h.bindTo(instance(e.modId(), c));
            }
            return java.lang.invoke.MethodHandleProxies.asInterfaceInstance(type, h);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("OPWGB: " + e.modId() + "'s " + e.key() + " entrypoint " + value + " can't be made", ex);
        }
    }

    /**
     * An entrypoint a mod's language adapter makes: its {@code create(mod, value, type)}, once for
     * each entrypoint and type, as Fabric's {@code EntrypointStorage.NewEntry} keeps what it made.
     */
    private <T> T adapted(Entry e, Class<T> type) {
        String k = e.adapter() + "\0" + e.modId() + "\0" + e.key() + "\0" + e.value() + "\0" + type.getName();
        Object o = made.get(k);
        if (o == null) {
            net.fabricmc.loader.api.LanguageAdapter a = Adapters.of(e.adapter(), e.modId());
            ModContainer mod = getModContainer(e.modId()).orElseThrow();
            try {
                o = a.create(mod, e.value(), type);
            } catch (net.fabricmc.loader.api.LanguageAdapterException ex) {
                throw new IllegalStateException("OPWGB: " + e.modId() + "'s " + e.key() + " entrypoint " + e.value()
                        + " can't be made by its language adapter '" + e.adapter() + "'", ex);
            }
            Object had = made.putIfAbsent(k, o);
            if (had != null) {
                o = had;
            }
        }
        return type.cast(o);
    }

    private Object instance(String modId, Class<?> c) throws ReflectiveOperationException {
        Object o = made.get(modId + "/" + c.getName());
        if (o == null) {
            var ctor = c.getDeclaredConstructor();
            ctor.setAccessible(true);
            o = ctor.newInstance();
            Object had = made.putIfAbsent(modId + "/" + c.getName(), o);
            if (had != null) {
                o = had;
            }
        }
        return o;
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
        private volatile Object fabric;          // its fabric.mod.json, if it's a translated Fabric mod; else an empty map
        private volatile boolean isFabric;
        private volatile Native own;             // a MiracleLoader mod's: what its miracle.mod.toml shows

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
                    if (Files.isDirectory(mod.jar())) {
                        roots = List.of(mod.jar());
                    } else {
                        FileSystem fs = FileSystems.newFileSystem(mod.jar());
                        roots = List.of(fs.getPath("/"));
                    }
                } catch (IOException | RuntimeException e) {
                    roots = List.of();
                }
            }
            return roots;
        }

        /** The mod's fabric.mod.json, read once; an empty map for a MiracleLoader mod. */
        private Object json() {
            if (fabric == null) {
                Object read = Map.of();
                for (Path root : getRootPaths()) {
                    Path p = root.resolve("fabric.mod.json");
                    if (Files.isRegularFile(p)) {
                        isFabric = true;
                        try {
                            read = io.github.hronosin.miracle.opwgb.read.Json.parse(Files.readString(p));
                        } catch (IOException | RuntimeException e) {
                            // what it says stays unsaid: the rest of the mod is as good
                        }
                    }
                }
                fabric = read;
            }
            return fabric;
        }

        private Object get(String key) {
            return io.github.hronosin.miracle.opwgb.read.Json.get(json(), key);
        }

        /** A MiracleLoader mod's own metadata (not a translated Fabric mod's), read once; else null. */
        private Native own() {
            json();
            if (isFabric) {
                return null;
            }
            if (own == null) {
                own = Native.of(mod, getRootPaths());
            }
            return own;
        }

        /**
         * The mod that carried it inside (jar-in-jar), as Fabric's: from the list OPWGB keeps where
         * it let the jars out ({@code nested/parents.txt}); a translation's name starts with the
         * name of the jar let out. Mod Menu lists a library under it. (Since 1.47.)
         */
        @Override
        public Optional<ModContainer> getContainingMod() {
            Path jar = mod.jar();
            if (jar == null || jar.getParent() == null) {
                return Optional.empty();
            }
            String name = jar.getFileName().toString();
            for (Path list : List.of(jar.getParent().resolve(io.github.hronosin.miracle.opwgb.translate.Nested.PARENTS),
                    jar.getParent().resolve("nested").resolve(io.github.hronosin.miracle.opwgb.translate.Nested.PARENTS))) {
                if (!Files.isRegularFile(list)) {
                    continue;
                }
                try {
                    for (String line : Files.readAllLines(list)) {
                        String[] w = line.strip().split(" ");
                        if (w.length == 2 && !line.startsWith("#") && (name.equals(w[0] + ".jar") || name.startsWith(w[0] + "-"))
                                && !w[1].equals(mod.id())) {
                            return INSTANCE.getModContainer(w[1]);
                        }
                    }
                } catch (IOException e) {
                    // unread: as a jar of its own
                }
            }
            return Optional.empty();
        }

        /** Where the mod came from: its jar (a translated mod's, the translation). */
        @Override
        public net.fabricmc.loader.api.metadata.ModOrigin getOrigin() {
            Path jar = mod.jar();
            return new net.fabricmc.loader.api.metadata.ModOrigin() {
                @Override
                public Kind getKind() {
                    return jar == null ? Kind.UNKNOWN : Kind.PATH;
                }

                @Override
                public List<Path> getPaths() {
                    if (jar == null) {
                        throw new UnsupportedOperationException("not a path: " + mod.id() + " has no jar");
                    }
                    return List.of(jar);
                }

                @Override
                public String getParentModId() {
                    throw new UnsupportedOperationException("not nested");
                }

                @Override
                public String getParentSubLocation() {
                    throw new UnsupportedOperationException("not nested");
                }
            };
        }

        @Override
        public String getType() {
            return own() != null ? "miracle" : "fabric";
        }

        @Override
        public java.util.Collection<String> getProvides() {
            return Meta.strings(get("provides"));
        }

        @Override
        public net.fabricmc.loader.api.metadata.ModEnvironment getEnvironment() {
            return Meta.environment(get("environment"));
        }

        @Override
        public java.util.Collection<net.fabricmc.loader.api.metadata.Person> getAuthors() {
            Native n = own();
            return n != null ? Meta.people(mod.authors()) : Meta.people(get("authors"));
        }

        @Override
        public java.util.Collection<net.fabricmc.loader.api.metadata.Person> getContributors() {
            Native n = own();
            return n != null ? Meta.people(n.contributors()) : Meta.people(get("contributors"));
        }

        @Override
        public net.fabricmc.loader.api.metadata.ContactInformation getContact() {
            Native n = own();
            return Meta.contact(n != null ? n.contact() : get("contact"));
        }

        @Override
        public java.util.Collection<String> getLicense() {
            Native n = own();
            return n != null ? n.license() : Meta.strings(get("license"));
        }

        @Override
        public Optional<String> getIconPath(int size) {
            Native n = own();
            return Meta.icon(n != null ? n.icon() : get("icon"), size);
        }

        @Override
        public String getId() {
            return mod.id();
        }

        @Override
        public Version getVersion() {
            return Versions.of(mod.version());
        }

        @Override
        public String getName() {
            return mod.name();
        }

        @Override
        public String getDescription() {
            Native n = own();
            return n != null ? n.description() : get("description") instanceof String s ? s : "";
        }

        @Override
        public Map<String, CustomValue> getCustomValues() {
            Native n = own();
            return Meta.custom(n != null ? n.custom() : get("custom"));
        }
    }

    /**
     * What a MiracleLoader mod's {@code miracle.mod.toml} shows through Fabric's metadata (since
     * 1.47): {@code description} (or {@code gospel}); {@code contributors} (or {@code apostles}),
     * "Name: role" as "Name (role)"; {@code license}; {@code links} (or {@code relics}) as contact,
     * {@code source} as Fabric's {@code sources}; {@code icon}, one or a table of sizes; and for Mod
     * Menu a {@code modmenu} custom value: {@code badges = ["library"]} for a library, its {@code
     * links} past homepage, source and issues ({@code discord} and {@code wiki} by Mod Menu's own
     * keys, so its words name them; the others by their names, the first letter capital).
     */
    record Native(String description, List<String> contributors, List<String> license, Map<String, String> contact,
                  Object icon, Map<String, Object> custom) {

        static Native of(Mods.Mod mod, List<Path> roots) {
            Map<String, Object> toml = Map.of();
            for (Path root : roots) {
                Path p = root.resolve("miracle.mod.toml");
                if (Files.isRegularFile(p)) {
                    try {
                        toml = ModToml.parse(Files.readString(p));
                    } catch (IOException | RuntimeException e) {
                        // unread: the mod shows only what the loader knows
                    }
                    break;
                }
            }
            String description = text(either(toml, "description", "gospel"));
            List<String> contributors = new ArrayList<>();
            if (either(toml, "contributors", "apostles") instanceof List<?> l) {
                for (Object o : l) {
                    String c = String.valueOf(o).strip();
                    int sep = c.indexOf(": ");
                    String name = sep < 0 ? c : c.substring(0, sep).strip();
                    String role = sep < 0 ? "" : c.substring(sep + 2).strip();
                    if (!name.isEmpty()) {
                        contributors.add(role.isEmpty() ? name : name + " (" + role + ")");
                    }
                }
            }
            List<String> license = new ArrayList<>();
            Object lic = toml.get("license");
            for (Object o : lic instanceof List<?> l ? l : lic == null ? List.of() : List.of(lic)) {
                if (!String.valueOf(o).isBlank()) {
                    license.add(String.valueOf(o).strip());
                }
            }
            Map<String, String> contact = new java.util.LinkedHashMap<>();
            Map<String, String> more = new java.util.LinkedHashMap<>();
            if (either(toml, "links", "relics") instanceof Map<?, ?> links) {
                links.forEach((k, v) -> {
                    String name = String.valueOf(k);
                    String url = String.valueOf(v).strip();
                    if (!url.matches("(?i)https?://\\S+")) {
                        return;                         // not a link: the loader has said so
                    }
                    String fabric = name.equals("source") ? "sources" : name;
                    contact.putIfAbsent(fabric, url);
                    if (!List.of("homepage", "source", "sources", "issues").contains(name)) {
                        more.putIfAbsent(name.equals("discord") || name.equals("wiki") ? "modmenu." + name
                                : name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1), url);
                    }
                });
            }
            Object icon = toml.get("icon");
            if (icon instanceof String s) {
                icon = s.replaceFirst("^/+", "");
            } else if (icon instanceof Map<?, ?> sizes) {
                Map<String, String> m = new java.util.LinkedHashMap<>();
                sizes.forEach((k, v) -> m.put(String.valueOf(k), String.valueOf(v).replaceFirst("^/+", "")));
                icon = m;
            } else {
                icon = mod.icon();
            }
            Map<String, Object> modmenu = new java.util.LinkedHashMap<>();
            if (mod.library()) {
                modmenu.put("badges", List.of("library"));
            }
            if (!more.isEmpty()) {
                modmenu.put("links", more);
            }
            return new Native(description, List.copyOf(contributors), List.copyOf(license), contact, icon,
                    modmenu.isEmpty() ? Map.of() : Map.of("modmenu", modmenu));
        }

        private static Object either(Map<String, Object> toml, String key, String alias) {
            return toml.get(key) != null ? toml.get(key) : toml.get(alias);
        }

        private static String text(Object o) {
            return o instanceof String s ? s : "";
        }
    }
}
