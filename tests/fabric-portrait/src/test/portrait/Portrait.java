package test.portrait;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.CustomValue;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.fabricmc.loader.api.metadata.Person;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What Fabric mods (Mod Menu, say) see of each mod through FabricLoader: a MiracleLoader mod's, its own, the builtins'. */
public class Portrait implements ModInitializer {

    @Override
    public void onInitialize() {
        for (String id : List.of("saint-mod", "relic-mod", "portrait", "minecraft", "java", "fabricloader")) {
            ModContainer c = FabricLoader.getInstance().getModContainer(id).orElse(null);
            if (c == null) {
                System.out.println("[portrait] " + id + ": none");
                continue;
            }
            ModMetadata m = c.getMetadata();
            String name = id.equals("java") ? (m.getName().equals(System.getProperty("java.vm.name")) ? "<java.vm.name>" : m.getName()) : m.getName();
            System.out.println("[portrait] " + id + ": " + m.getType() + " '" + one(name) + "' " + (id.equals("java") || id.equals("minecraft") ? "<version>" : m.getVersion().getFriendlyString())
                    + ", '" + one(m.getDescription()) + "'"
                    + ", by " + people(m.getAuthors()) + ", with " + people(m.getContributors())
                    + ", contact " + new TreeMap<>(m.getContact().asMap()) + ", license " + m.getLicense()
                    + ", icon 16 " + m.getIconPath(16).orElse("-") + ", 32 " + m.getIconPath(32).orElse("-") + ", 128 " + m.getIconPath(128).orElse("-")
                    + ", 512 " + m.getIconPath(512).orElse("-")
                    + (m.getIconPath(128).isPresent() ? ", there " + c.findPath(m.getIconPath(128).get()).isPresent() : "")
                    + ", env " + m.getEnvironment() + custom(m.getCustomValues()));
        }
        System.out.println("[portrait] carried: " + FabricLoader.getInstance().getAllMods().stream()
                .filter(c -> c.getContainingMod().isPresent())
                .map(c -> c.getMetadata().getId() + " in " + c.getContainingMod().get().getMetadata().getId()).sorted().toList());
        System.out.println("[portrait] all mods: " + FabricLoader.getInstance().getAllMods().stream().map(c -> c.getMetadata().getId()).sorted().toList());
    }

    private static String one(String s) {
        return s.replace("\r", "\\r").replace("\n", "\\n").replace("\t", "\\t");
    }

    private static List<String> people(java.util.Collection<Person> ps) {
        return ps.stream().map(p -> p.getName() + (p.getContact().asMap().isEmpty() ? "" : " " + new TreeMap<>(p.getContact().asMap()))).toList();
    }

    private static String custom(Map<String, CustomValue> custom) {
        if (custom.isEmpty()) {
            return "";
        }
        return ", custom " + show(new CustomValueHolder(custom));
    }

    private record CustomValueHolder(Map<String, CustomValue> map) {
    }

    private static String show(Object o) {
        if (o instanceof CustomValueHolder h) {
            StringBuilder b = new StringBuilder("{");
            h.map().forEach((k, v) -> b.append(b.length() > 1 ? ", " : "").append(k).append('=').append(show(v)));
            return b.append('}').toString();
        }
        CustomValue v = (CustomValue) o;
        return switch (v.getType()) {
            case OBJECT -> {
                StringBuilder b = new StringBuilder("{");
                for (var e : v.getAsObject()) {
                    b.append(b.length() > 1 ? ", " : "").append(e.getKey()).append('=').append(show(e.getValue()));
                }
                yield b.append('}').toString();
            }
            case ARRAY -> {
                StringBuilder b = new StringBuilder("[");
                for (CustomValue x : v.getAsArray()) {
                    b.append(b.length() > 1 ? ", " : "").append(show(x));
                }
                yield b.append(']').toString();
            }
            case STRING -> v.getAsString();
            default -> String.valueOf(v.getType());
        };
    }
}
