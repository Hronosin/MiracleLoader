package io.github.hronosin.miracle.horizon;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A mod's fragment shader, taught the stages of improved transparency (26.3 on; see
 * {@link LensingStages}). The mod writes one colour, as ever; in a stage ({@code OIT} defined, by
 * the game) its {@code main} becomes a function that leaves the colour in a variable, and a
 * {@code main} added at the end gives the stage what it wants of it: how far and how see-through,
 * or the colour weighed by what's in front. Drawn without stages, the shader is as it was.
 */
final class LensingGlsl {

    private static final Pattern OUT = Pattern.compile(
            "^\\s*(?:layout\\s*\\(([^)]*)\\)\\s*)?(?:(?:flat|smooth|highp|mediump|lowp)\\s+)*out\\s+(\\w+)\\s+(\\w+)\\s*;.*$");
    private static final Pattern LOCATION = Pattern.compile("\\blocation\\s*=\\s*(\\d+)");
    private static final Pattern KNOWS = Pattern.compile("^\\s*#\\s*(?:include|moj_import)\\s*<minecraft:oit\\.glsl>.*|^\\s*#.*\\bOIT\\w*\\b.*");

    private LensingGlsl() {
    }

    /**
     * {@code source} (separate dialect) with the stages' ending; the same text if it already
     * minds them itself, or writes no colour a stage could use. Its lines keep their numbers in
     * the compiler's messages.
     */
    static String staged(String source) {
        String nl = source.contains("\r\n") ? "\r\n" : "\n";
        String[] lines = source.replace("\r\n", "\n").split("\n", -1);
        String color = null;
        String type = null;
        int at = Integer.MAX_VALUE;
        List<String[]> outs = new ArrayList<>();
        Lensing.Code code = new Lensing.Code();
        String[][] found = new String[lines.length][];
        for (int i = 0; i < lines.length; i++) {
            boolean top = code.top();
            code.pass(lines[i]);
            if (!top) {
                continue;
            }
            if (KNOWS.matcher(lines[i]).matches()) {
                return source;
            }
            Matcher m = OUT.matcher(lines[i]);
            if (!m.matches()) {
                continue;
            }
            found[i] = new String[] {m.group(2), m.group(3)};
            outs.add(found[i]);
            Matcher l = m.group(1) == null ? null : LOCATION.matcher(m.group(1));
            int where = l != null && l.find() ? Integer.parseInt(l.group(1)) : outs.size() - 1;
            if (where < at) {
                at = where;
                type = m.group(2);
                color = m.group(3);
            }
        }
        if (color == null || !type.equals("vec4") && !type.equals("vec3")) {
            return source;
        }
        List<String> out = new ArrayList<>();
        boolean first = true;
        for (int i = 0; i < lines.length; i++) {
            if (found[i] == null) {
                out.add(lines[i]);
                continue;
            }
            out.add("#ifdef OIT");
            if (first) {
                out.add("#define main lensing_main");
                first = false;
            }
            out.add("#define " + found[i][1] + " lensing_" + found[i][1]);
            out.add(found[i][0] + " " + found[i][1] + ";");
            out.add("#else");
            out.add(lines[i]);
            out.add("#endif");
            out.add("#line " + (i + 2));
        }
        out.add("#ifdef OIT");
        out.add("#undef main");
        for (String[] o : outs) {
            out.add("#undef " + o[1]);
        }
        String value = "lensing_" + color;
        out.addAll(List.of(
                "#include <minecraft:oit.glsl>",
                "#ifndef OIT_ALPHA_ONLY",
                "layout(location = 0) out vec4 lensing_out;",
                "#endif",
                "void main() {",
                "    lensing_main();",
                "    vec4 color = " + (type.equals("vec4") ? value : "vec4(" + value + ", 1.0)") + ";",
                "#ifdef OIT_ADDITIVE",
                "    color.a = 1.0;",                    // added whole, whatever its alpha, as without stages
                "#else",
                "    color.a = clamp(color.a, 0.0, 1.0);",
                "    if (color.a < 0.01) {",
                "        discard;",
                "    }",
                "#endif",
                "#ifdef OIT_ALPHA_ONLY",
                "#ifdef OIT_ADDITIVE",
                "    color.a = 0.98;",                   // light hides nothing: never solid enough to be a wall
                "#endif",
                "    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);",
                "#else",
                "    lensing_out = sampleColorForAccumulation(color);",
                "#endif",
                "}",
                "#endif",
                ""));
        return String.join(nl, out);
    }
}
