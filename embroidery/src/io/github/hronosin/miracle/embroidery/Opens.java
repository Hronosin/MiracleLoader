package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.rgct.Rgct;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * What Fabric API opens of the game for every mod (its access wideners' transitive lines): a
 * Fabric mod compiled against an opened game calls it as it is. Opened here by sesame, only
 * what a translated mod names ({@code META-INF/embroidery/opens.txt}).
 */
final class Opens {

    private static final String FILE = "META-INF/embroidery/opens.txt";

    private Opens() {
    }

    /** Opens what the pattern names; how many. */
    static int apply(Rgct rgct, Pattern p) {
        String text;
        try (InputStream in = Opens.class.getClassLoader().getResourceAsStream(FILE)) {
            if (in == null) {
                throw new IllegalStateException("Embroidery: its jar has no " + FILE);
            }
            text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Embroidery: can't read " + FILE, e);
        }
        int n = 0;
        for (String line : text.lines().toList()) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] f = line.trim().split(" ");
            Rgct.Sesame how = Rgct.Sesame.valueOf(f[0].toUpperCase(java.util.Locale.ROOT));
            String cls = f[2];
            String dots = cls.replace('/', '.');
            switch (f[1]) {
                case "class" -> {
                    if (p.game(cls, null)) {
                        rgct.target(dots).sesame(how);
                        n++;
                    }
                }
                case "field" -> {
                    if (p.game(cls, f[3])) {
                        rgct.target(dots).sesame(how, f[3]);
                        n++;
                    }
                }
                case "method" -> {
                    if (p.game(cls, f[3])) {
                        rgct.target(dots).sesame(how, f[3], f[4]);
                        n++;
                    }
                }
                default -> throw new IllegalStateException("Embroidery: " + FILE + " has a line it can't read: " + line);
            }
        }
        return n;
    }
}
