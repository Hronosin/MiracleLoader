package io.github.hronosin.miracle.opwgb.read;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A Fabric mod's access widener or class tweaker, read: what of the game it opens (RGCT's
 * {@code sesame}), which interfaces it puts on game classes ({@code inject-interface}, a graft) and
 * which constants it adds to the game's enums ({@code extend-enum}, since 1.43).
 * {@code transitive-} lines are the same here: there's no compiling against the mod.
 */
public final class Widener {

    private Widener() {
    }

    /**
     * One line: {@code how} is accessible, extendable, mutable, inject or extend-enum (the constant's
     * name in {@code member}); {@code member} and {@code desc} may be null.
     */
    public record Line(String how, String cls, String member, String desc) {
        /** What the line opens, as the report says it. */
        public String label() {
            if (how.equals("extend-enum")) {
                return "extend-enum " + cls + " " + member;
            }
            return how + " " + (member == null ? "class " + cls : (desc == null || !desc.startsWith("(") ? "field " : "method ")
                    + cls + "#" + member + (desc != null && desc.startsWith("(") ? desc : ""));
        }
    }

    public record Result(String namespace, List<Line> lines, List<String> problems) {
    }

    public static Result read(String text) {
        List<Line> lines = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        String namespace = null;
        boolean tweaker = false;        // a class tweaker's header (extend-enum is its own)
        for (String raw : text.split("\n")) {
            String l = raw.contains("#") ? raw.substring(0, raw.indexOf('#')) : raw;
            String[] t = l.strip().split("\\s+");
            if (t.length == 0 || t[0].isEmpty()) {
                continue;
            }
            if (namespace == null) {
                if ((t[0].equals("accessWidener") || t[0].equals("classTweaker")) && t.length >= 3) {
                    namespace = t[2];
                    tweaker = t[0].equals("classTweaker");
                    if (!t[2].equals("official") && !t[2].equals("named")) {
                        problems.add("its " + t[0] + " names things in " + t[2] + " names (a mod for 1.21.11 or older):"
                                + " 26.x has Mojang's own");
                    }
                    continue;
                }
                problems.add("an access widener without its header (accessWidener v2 official)");
                namespace = "?";
            }
            String access = t[0].toLowerCase(Locale.ROOT).replaceFirst("^transitive-", "");
            switch (access) {
                case "accessible", "extendable", "mutable" -> {
                    if (t.length == 3 && t[1].equals("class")) {
                        if (access.equals("mutable")) {
                            problems.add("mutable class " + t[2] + ": only fields are mutable");
                        } else {
                            lines.add(new Line(access, t[2], null, null));
                        }
                    } else if (t.length == 5 && (t[1].equals("field") || t[1].equals("method"))) {
                        if (t[1].equals("field") && access.equals("extendable") || t[1].equals("method") && access.equals("mutable")) {
                            problems.add(access + " " + t[1] + " " + t[2] + "#" + t[3] + ": Fabric doesn't have that either");
                        } else {
                            lines.add(new Line(access, t[2], t[3], t[1].equals("method") ? t[4] : null));
                        }
                    } else {
                        problems.add("an access widener line it can't read: " + raw.strip());
                    }
                }
                case "inject-interface" -> {
                    if (t.length == 3) {
                        lines.add(new Line("inject", t[1], t[2], null));
                    } else {
                        problems.add("an access widener line it can't read: " + raw.strip());
                    }
                }
                case "extend-enum" -> {
                    // Fabric's ClassTweakerReaderImpl: only under a classTweaker header, three tokens
                    if (!tweaker) {
                        problems.add("access widener: 'extend-enum' is a class tweaker's, under an accessWidener header"
                                + " Fabric refuses it (" + raw.strip() + ")");
                    } else if (t.length == 3) {
                        lines.add(new Line("extend-enum", t[1], t[2], null));
                    } else {
                        problems.add("an access widener line it can't read: " + raw.strip());
                    }
                }
                default -> problems.add("access widener: '" + t[0] + "' isn't something it knows (" + raw.strip() + ")");
            }
        }
        return new Result(namespace, lines, problems);
    }
}
