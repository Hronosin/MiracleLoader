package io.github.hronosin.miracle.toolchain;

import io.github.hronosin.miracle.rgct.Redirect;
import io.github.hronosin.miracle.rgct.Rgct;

/**
 * 26.4. Tags name both halves of a fluid ({@code miracle scribe fluid} writes {@code ns:flowing_x}
 * beside {@code ns:x}, as 26.3 needs), and 26.4 has no flowing half: a tag naming one that isn't
 * there fails whole, and {@code minecraft:water} failing takes the game's own water out of it (no
 * swimming, nothing floats). And 26.4 swims in {@code minecraft:swimmable}, which lists only the
 * game's own water. Only Objects here: see the main class.
 */
final class Baptistery {

    static void install(Rgct rgct) {
        rgct.target("net.minecraft.tags.TagEntry")
                .method("build", "(Lnet/minecraft/tags/TagEntry$Lookup;Ljava/util/function/Consumer;)Z")
                .wrap(Rgct.call("net.minecraft.tags.TagEntry$Lookup", "element", "(Lnet/minecraft/resources/Identifier;Z)Ljava/lang/Object;"),
                        (Object lookup, Object key, Object required, Redirect.Call3<Object, Object, Object, Object> original) -> {
                            Object found = original.call(lookup, key, required);
                            if (found == null) {
                                Object source = Spring.flowingSource(key);
                                if (source != null) {
                                    found = original.call(lookup, source, required);
                                }
                            }
                            return found;
                        });
        // a created fluid that swims like water (in minecraft:water) swims in minecraft:swimmable too
        rgct.target("net.minecraft.tags.TagLoader").method("build", "(Ljava/util/Map;)Ljava/util/Map;")
                .interceptReturn(ctx -> Spring.swimmable(ctx.returnValue()));
    }
}
