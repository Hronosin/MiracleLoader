package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.rgct.Rgct;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * What Fabric API injects into the game's classes: interfaces whose default methods a Fabric mod
 * calls on the game's objects as if they were the game's ({@code model.particleMaterial(level,
 * pos, state)}). Each one Embroidery stands in for is added by name, as the class loads, when a
 * translated mod names the interface or one of its methods ({@code META-INF/embroidery/injects.txt}).
 */
final class Injects {

    static final String FILE = "META-INF/embroidery/injects.txt";

    private Injects() {
    }

    /** Adds what the pattern needs; how many interfaces onto how many classes. */
    static int apply(Rgct rgct, Pattern p, boolean client) {
        String text;
        try (InputStream in = Injects.class.getClassLoader().getResourceAsStream(FILE)) {
            if (in == null) {
                throw new IllegalStateException("Embroidery: its jar has no " + FILE);
            }
            text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Embroidery: can't read " + FILE, e);
        }
        Map<String, Set<String>> members = new HashMap<>();   // interface -> its methods' names, and descriptors
        for (String line : text.lines().toList()) {
            String[] f = line.trim().split(" ");
            if (f[0].equals("member")) {
                members.computeIfAbsent(f[1], k -> new HashSet<>()).add(f[2] + " " + f[3]);
            }
        }
        ClassLoader own = Injects.class.getClassLoader();
        int n = 0;
        for (String line : text.lines().toList()) {
            String[] f = line.trim().split(" ");
            if (!f[0].equals("inject")) {
                continue;
            }
            String cls = f[1];
            String iface = f[2];
            if (own.getResource(iface + ".class") == null) {
                continue;                                       // one Embroidery doesn't stand in for (OPWGB says so)
            }
            if (!client && (cls.startsWith("net/minecraft/client/") || iface.contains("/api/client/"))) {
                continue;                                       // a client class, on a server
            }
            boolean wanted = p.names(iface.substring("net/fabricmc/fabric/api/".length()));
            // the renderer's faces of the game's classes: Applique asks them, and a mod may cast to them, whatever it names
            wanted |= iface.startsWith("net/fabricmc/fabric/api/client/renderer/v1/") && p.namesUnder("client/renderer/v1/");
            // a mod passing a player (or a connection) where a PacketContextProvider goes names neither: the context is enough
            wanted |= iface.endsWith("/PacketContextProvider") && p.namesUnder("networking/v1/context/");
            // a mod making attachment types has its sync predicates asked with the game's objects as targets
            wanted |= iface.startsWith("net/fabricmc/fabric/api/attachment/v1/") && p.namesUnder("attachment/v1/");
            for (String m : members.getOrDefault(iface, Set.of())) {
                String name = m.substring(0, m.indexOf(' '));
                wanted |= p.calls(name) || p.declares(name, m.substring(m.indexOf(' ') + 1));
            }
            if (wanted) {
                rgct.target(cls.replace('/', '.')).implement(iface.replace('/', '.'));
                n++;
            }
        }
        return n;
    }
}
