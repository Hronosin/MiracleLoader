package io.github.hronosin.miracle.opwgb.read;

import io.github.hronosin.miracle.opwgb.translate.Translator;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.Opcode;
import java.lang.classfile.attribute.RuntimeInvisibleAnnotationsAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.classfile.constantpool.ClassEntry;
import java.lang.classfile.constantpool.PoolEntry;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.reflect.AccessFlag;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * OPWGB's reader: digs a Fabric mod's jar for what it asks of its loader, and says, for each of its
 * mixins' injections and members, what it becomes in RGCT, or what's still missing for it. No
 * game classes are needed; given the game's (a function from a class's internal name to its
 * bytes), it also checks the targets exist, and counts a method's returns for {@code TAIL}.
 */
public final class Dig {

    /** ok: translates as said; caveat: translates, with a difference; needs: not yet, and why. */
    public enum Verdict {
        OK, CAVEAT, NEEDS
    }

    /** One injection or member of a mixin: what it is, the handler, its target, the verdict, what it becomes or needs. */
    public record Item(String what, String member, String target, Verdict verdict, String rgct) {
    }

    /** One mixin class: its name, side (common, client, server), targets, and items; issues are about the class itself. */
    public record Mixin(String name, String side, List<String> targets, boolean accessor, List<Item> items) {
    }

    /** One mixin config of the jar. */
    public record Config(String file, String pkg, String plugin, boolean refmap, String environment) {
    }

    /**
     * One Fabric mod's jar, and those nested in it (jar-in-jar). {@code apis}: loader API classes it
     * names, by where they'd come from (Fabric Loader, a Fabric API module, Mixin's runtime...).
     */
    public record Jar(String file, String id, String version, String minecraft, Map<String, String> depends,
                      List<String> entrypoints, List<Config> configs, List<Mixin> mixins, Map<String, TreeSet<String>> apis,
                      int accessWidener, boolean intermediary, List<Item> issues, List<Jar> nested) {

        /** Every item of every mixin, and the jar's own issues. */
        public List<Item> items() {
            List<Item> out = new ArrayList<>(issues);
            mixins.forEach(m -> out.addAll(m.items()));
            return out;
        }

        public long count(Verdict v) {
            return items().stream().filter(i -> i.verdict() == v).count();
        }
    }

    private Dig() {
    }

    /**
     * Whether OPWGB stands in for a class of Fabric Loader's or Mixin's: its jar has it (the one the
     * translator checks against), or without that jar in sight, {@link #STAND_INS} lists it.
     */
    public static boolean standIn(String internal) {
        return Translator.standsIn(internal);
    }

    /** Fabric Loader's and Mixin's classes OPWGB stands in for (its jar has them): what a translated mod may name. */
    public static final java.util.Set<String> STAND_INS = java.util.Set.of(
            "net/fabricmc/api/ModInitializer", "net/fabricmc/api/ClientModInitializer",
            "net/fabricmc/api/DedicatedServerModInitializer", "net/fabricmc/api/EnvType",
            "net/fabricmc/loader/api/FabricLoader", "net/fabricmc/loader/api/MappingResolver",
            "net/fabricmc/loader/api/ModContainer", "net/fabricmc/loader/api/Version",
            "net/fabricmc/loader/api/metadata/ModMetadata", "net/fabricmc/loader/api/metadata/CustomValue",
            "net/fabricmc/loader/api/metadata/CustomValue$CvType", "net/fabricmc/loader/api/metadata/CustomValue$CvObject",
            "net/fabricmc/loader/api/metadata/CustomValue$CvArray",
            "net/fabricmc/loader/api/entrypoint/EntrypointContainer", "net/fabricmc/loader/api/entrypoint/PreLaunchEntrypoint",
            "net/fabricmc/loader/api/EntrypointException", "net/fabricmc/loader/api/SemanticVersion",
            "net/fabricmc/loader/api/VersionParsingException", "net/fabricmc/loader/api/metadata/ModOrigin",
            "net/fabricmc/loader/api/metadata/ModOrigin$Kind", "net/fabricmc/loader/api/metadata/Person",
            "net/fabricmc/loader/api/metadata/ContactInformation", "net/fabricmc/loader/api/metadata/ModEnvironment",
            "net/fabricmc/loader/api/LanguageAdapter", "net/fabricmc/loader/api/LanguageAdapterException",
            "net/fabricmc/loader/language/LanguageAdapter", "net/fabricmc/loader/language/LanguageAdapterException",
            "net/fabricmc/loader/language/LanguageAdapter$Options", "net/fabricmc/loader/language/LanguageAdapter$Options$Builder",
            "net/fabricmc/loader/language/LanguageAdapter$MissingSuperclassBehavior",
            "com/llamalad7/mixinextras/MixinExtrasBootstrap",
            "org/spongepowered/asm/mixin/injection/callback/CallbackInfo",
            "org/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable",
            "org/spongepowered/asm/mixin/injection/callback/CancellationException",
            "org/spongepowered/asm/mixin/extensibility/IMixinConfigPlugin", "org/spongepowered/asm/mixin/extensibility/IMixinInfo",
            "org/spongepowered/asm/service/MixinService", "org/spongepowered/asm/service/IMixinService",
            "org/spongepowered/asm/service/IClassBytecodeProvider", "org/spongepowered/asm/service/IClassProvider",
            "org/spongepowered/asm/mixin/MixinEnvironment", "org/spongepowered/asm/util/Annotations",
            "net/fabricmc/loader/api/metadata/version/VersionPredicate", "net/fabricmc/loader/api/metadata/version/VersionPredicate$PredicateTerm",
            "net/fabricmc/loader/api/metadata/version/VersionInterval", "net/fabricmc/loader/api/metadata/version/VersionComparisonOperator",
            "com/llamalad7/mixinextras/injector/wrapoperation/Operation",
            "com/llamalad7/mixinextras/sugar/ref/LocalRef", "com/llamalad7/mixinextras/sugar/ref/LocalBooleanRef",
            "com/llamalad7/mixinextras/sugar/ref/LocalByteRef", "com/llamalad7/mixinextras/sugar/ref/LocalCharRef",
            "com/llamalad7/mixinextras/sugar/ref/LocalShortRef", "com/llamalad7/mixinextras/sugar/ref/LocalIntRef",
            "com/llamalad7/mixinextras/sugar/ref/LocalLongRef", "com/llamalad7/mixinextras/sugar/ref/LocalFloatRef",
            "com/llamalad7/mixinextras/sugar/ref/LocalDoubleRef");

    public static final String MIXIN = "Lorg/spongepowered/asm/mixin/";
    public static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/";
    public static final String EXTRAS = "Lcom/llamalad7/mixinextras/";

    /**
     * Digs a jar, and with the game, translates it too: what the translator finds in the way is put
     * where it is, so the report and translating agree. {@code game}: a class's bytes by internal
     * name, or null to skip checking against the game.
     */
    public static Jar jar(String file, byte[] bytes, Function<String, byte[]> game) throws IOException {
        Jar read = read(file, bytes, game, true);
        return game == null || read.id() == null || !Translator.translated(read.id(), bytes) ? read
                : Translator.agree(read, file, bytes, game);
    }

    /** Digs a jar, the reader alone: what the translator starts from. */
    public static Jar read(String file, byte[] bytes, Function<String, byte[]> game) throws IOException {
        return read(file, bytes, game, false);
    }

    /**
     * The jars a Fabric mod carries inside, by their paths in it: those its {@code fabric.mod.json}
     * lists ({@code "jars"}), as Fabric Loader takes them. Loom puts them in {@code META-INF/jars/},
     * other builds elsewhere (Controlify's {@code META-INF/embeddedJars/}).
     */
    public static java.util.Set<String> carried(byte[] jar) throws IOException {
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(jar))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                if (e.getName().equals("fabric.mod.json")) {
                    try {
                        return carried(Json.parse(new String(z.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)));
                    } catch (RuntimeException notJson) {
                        return java.util.Set.of();
                    }
                }
            }
        }
        return java.util.Set.of();
    }

    /** The same, of a parsed {@code fabric.mod.json}. */
    public static java.util.Set<String> carried(Object mod) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (Object j : Json.arr(Json.get(mod, "jars"))) {
            String f = Json.str(j, "file");
            if (f != null) {
                out.add(f);
            }
        }
        return out;
    }

    private static Jar read(String file, byte[] bytes, Function<String, byte[]> game, boolean agree) throws IOException {
        java.util.Set<String> carried = carried(bytes);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                if (!e.isDirectory()) {
                    entries.put(e.getName(), z.readAllBytes());
                }
            }
        }
        byte[] meta = entries.get("fabric.mod.json");
        if (meta == null) {
            throw new IOException(file + " has no fabric.mod.json: not a Fabric mod");
        }
        Object mod = Json.parse(new String(meta, StandardCharsets.UTF_8));
        String id = Json.str(mod, "id");
        String version = Json.str(mod, "version");
        Map<String, String> depends = new TreeMap<>();
        if (Json.get(mod, "depends") instanceof Map<?, ?> d) {
            d.forEach((k, v) -> depends.put(String.valueOf(k), v instanceof List<?> l ? String.join(" || ", l.stream().map(String::valueOf).toList()) : String.valueOf(v)));
        }
        List<String> entrypoints = new ArrayList<>();
        if (Json.get(mod, "entrypoints") instanceof Map<?, ?> ep) {
            ep.keySet().forEach(k -> entrypoints.add(String.valueOf(k)));
        }
        List<Item> issues = new ArrayList<>();
        // mixin configs, each with its environment from fabric.mod.json
        List<Config> configs = new ArrayList<>();
        List<Mixin> mixins = new ArrayList<>();
        List<Object[]> todo = new ArrayList<>();         // each mixin, dug once all are known: one injects into what another adds
        for (Object c : Json.arr(Json.get(mod, "mixins"))) {
            String cfgFile = c instanceof Map<?, ?> m ? String.valueOf(m.get("config")) : String.valueOf(c);
            String env = c instanceof Map<?, ?> m && m.get("environment") != null ? String.valueOf(m.get("environment")) : "*";
            byte[] cfg = entries.get(cfgFile);
            if (cfg == null) {
                issues.add(new Item("mixin config", cfgFile, "", Verdict.NEEDS, "the jar has no " + cfgFile));
                continue;
            }
            Object conf = Json.parse(new String(cfg, StandardCharsets.UTF_8));
            String pkg = Json.str(conf, "package");
            String plugin = Json.str(conf, "plugin");
            configs.add(new Config(cfgFile, pkg, plugin, Json.str(conf, "refmap") != null, env));
            // Mixin's own default: an injection that finds nothing is fine, unless the config says otherwise
            int defaultRequire = Json.get(conf, "injectors", "defaultRequire") instanceof Number n ? n.intValue() : 0;
            // a target that isn't there: Mixin warns, or stops the game (a required config, Fabric Loader 0.19.4 on)
            boolean strict = Boolean.TRUE.equals(Json.get(conf, "required"))
                    && io.github.hronosin.miracle.opwgb.translate.Compat.strictTargets(Json.get(mod, "depends"));
            if (plugin != null) {
                issues.add(new Item("mixin config plugin", plugin, cfgFile, Verdict.OK,
                        "run when the mod loads, choosing which mixins apply, as under Mixin"));
            }
            for (String side : List.of("mixins", "client", "server")) {
                for (Object name : Json.arr(Json.get(conf, side))) {
                    String cls = (pkg == null || pkg.isEmpty() ? "" : pkg + ".") + name;
                    byte[] cb = entries.get(cls.replace('.', '/') + ".class");
                    String where = side.equals("mixins") ? (env.equals("*") ? "common" : env) : side;
                    if (where.equals("client") && dedicatedServer(game)) {
                        continue;                   // as under Fabric: a client mixin isn't there on a dedicated server
                    }
                    if (cb == null) {
                        issues.add(new Item("mixin", cls, cfgFile, Verdict.NEEDS, "listed, but not in the jar"));
                        continue;
                    }
                    todo.add(new Object[] {cls, where, cb, defaultRequire, strict});
                }
            }
        }
        Map<String, java.util.Set<String>> grafted = new java.util.HashMap<>();
        for (Object[] t : todo) {
            grafted((byte[]) t[2], game, grafted);
        }
        for (Object[] t : todo) {
            mixins.add(mixin((String) t[0], (String) t[1], (byte[]) t[2], game, (Integer) t[3], grafted, (Boolean) t[4],
                    n -> entries.containsKey(n + ".class")));
        }
        // loader API classes, Mojang names or not, access widener
        Map<String, TreeSet<String>> apis = new TreeMap<>();
        boolean intermediary = false;
        int aw = 0;
        String awFile = Json.str(mod, "accessWidener");
        if (awFile != null && entries.get(awFile) != null) {
            Widener.Result w = Widener.read(new String(entries.get(awFile), StandardCharsets.UTF_8));
            aw = w.lines().size();
            if (w.problems().isEmpty()) {
                if (aw > 0) {
                    issues.add(new Item("access widener", awFile, aw + " line(s)", Verdict.OK,
                            "sesame: the game's classes and members opened as they load"
                                    + (w.lines().stream().anyMatch(x -> x.how().equals("inject")) ? "; injected interfaces grafted" : "")
                                    + (w.lines().stream().anyMatch(x -> x.how().equals("extend-enum"))
                                    ? "; enum constants added (extend-enum), made by the mod's enum mixins" : "")));
                }
            } else {
                for (String p : w.problems()) {
                    issues.add(new Item("access widener", awFile, "", Verdict.NEEDS, p));
                }
            }
        } else if (awFile != null) {
            issues.add(new Item("access widener", awFile, "", Verdict.NEEDS, "fabric.mod.json names it, but the jar hasn't got it"));
        }
        List<Jar> nested = new ArrayList<>();
        boolean asksIndigo = false;
        for (Map.Entry<String, byte[]> e : entries.entrySet()) {
            String name = e.getKey();
            if (name.endsWith(".class") && !name.startsWith("META-INF/versions/")) {
                try {
                    ClassModel cm = ClassFile.of().parse(e.getValue());
                    for (PoolEntry pe : cm.constantPool()) {
                        if (pe instanceof java.lang.classfile.constantpool.Utf8Entry u && u.equalsString(INDIGO_ID)) {
                            asksIndigo = true;
                        }
                        if (pe instanceof ClassEntry ce) {
                            String n = ce.asInternalName();
                            if (n.startsWith("net/minecraft/class_")) {
                                intermediary = true;
                            }
                            String api = api(n);
                            if (api != null) {
                                apis.computeIfAbsent(api, k -> new TreeSet<>()).add(n);
                            }
                        }
                    }
                } catch (RuntimeException ex) {
                    // a class that doesn't parse (an obfuscator's trick): not ours to judge
                }
            } else if (carried.contains(name)) {
                try {
                    String n = name.substring(name.lastIndexOf('/') + 1);
                    nested.add(agree ? jar(n, e.getValue(), game) : read(n, e.getValue(), game, false));
                } catch (IOException | RuntimeException ex) {
                    // a nested library that isn't a Fabric mod: plain classes, nothing to dig
                }
            }
        }
        indigo(apis, asksIndigo, issues);
        if (intermediary) {
            issues.add(new Item("names", "net.minecraft.class_*", "", Verdict.NEEDS,
                    "Fabric's intermediary names, from before 26.x: they'd be translated to Mojang's first"));
        }
        String minecraft = depends.get("minecraft");
        return new Jar(file, id, version, minecraft, depends, entrypoints, configs, mixins, apis, aw, intermediary, issues, nested);
    }

    /** Fabric API's Indigo renderer's module id, and its insides' package. */
    public static final String INDIGO_ID = "fabric-renderer-indigo";
    public static final String INDIGO = "net/fabricmc/fabric/impl/client/indigo/";

    /**
     * Fabric API's Indigo renderer's insides (since 1.46): Miracle Embroidery's Applique is the
     * renderer, so Indigo isn't here and FabricLoader says so. A mod that asks for it by its id
     * (anywhere in its classes: an isModLoaded, a mixin's condition) reaches into them only where it's
     * told Indigo is there, as on Fabric without Indigo (More Culling); one that doesn't, can't run.
     */
    static void indigo(Map<String, TreeSet<String>> apis, boolean asks, List<Item> issues) {
        List<String> insides = apis.getOrDefault("Fabric API: internals", new TreeSet<>()).stream()
                .filter(c -> c.startsWith(INDIGO)).map(c -> c.substring(c.lastIndexOf('/') + 1)).toList();
        if (insides.isEmpty()) {
            return;
        }
        String what = "Indigo's insides (" + String.join(", ", insides) + ")";
        issues.add(asks
                ? new Item("Fabric API", INDIGO_ID, "", Verdict.CAVEAT, what + ": reached only where the mod is told " + INDIGO_ID
                        + " is there, which it isn't (Embroidery's Applique is the renderer): left as they are, as on Fabric without Indigo")
                : new Item("Fabric API", INDIGO_ID, "", Verdict.NEEDS, what + ": Embroidery's Applique is the renderer, Indigo isn't here,"
                        + " and the mod doesn't ask whether it is"));
    }

    /** Where a referenced class would come from, for the report; null for the game, the JDK and the mod itself. */
    public static String api(String n) {
        if (n.startsWith("net/fabricmc/loader/") || n.startsWith("net/fabricmc/api/")) {
            return "Fabric Loader";
        }
        if (n.startsWith("net/fabricmc/fabric/api/")) {
            String[] p = n.split("/");
            return "Fabric API: " + (p.length > 4 ? p[4] : "?");
        }
        if (n.startsWith("net/fabricmc/fabric/")) {
            return "Fabric API: internals";
        }
        if (n.startsWith("org/spongepowered/asm/mixin/injection/callback/") || n.startsWith("com/llamalad7/mixinextras/injector/wrapoperation/")
                || n.startsWith("com/llamalad7/mixinextras/sugar/ref/")) {
            return "Mixin's runtime";
        }
        if (n.startsWith("org/spongepowered/asm/mixin/injection/At") || n.startsWith("org/spongepowered/asm/mixin/injection/Slice")
                || n.equals("org/spongepowered/asm/mixin/injection/callback/LocalCapture")) {
            return null;            // annotations and their enums: the translator reads them, nothing runs them
        }
        if (n.startsWith("org/spongepowered/") || n.startsWith("com/llamalad7/")) {
            return "Mixin itself";
        }
        return null;
    }

    // --- one mixin class ------------------------------------------------------------------------------

    /** Whether {@code game} is a dedicated server's classes: the server's and not the client's. */
    public static boolean dedicatedServer(Function<String, byte[]> game) {
        return game != null && game.apply("net/minecraft/client/Minecraft") == null
                && game.apply("net/minecraft/client/main/Main") == null
                && game.apply("net/minecraft/server/MinecraftServer") != null;
    }

    /**
     * The methods a class mixin adds to its targets (its graft's), by target: name and descriptor.
     * Mixin merges them before it injects, so any mixin's injection may go into them.
     */
    static void grafted(byte[] bytes, Function<String, byte[]> game, Map<String, java.util.Set<String>> out) {
        ClassModel cm;
        try {
            cm = ClassFile.of().parse(bytes);
        } catch (RuntimeException e) {
            return;
        }
        if (cm.flags().has(AccessFlag.INTERFACE)) {
            return;                                             // an accessor mixin adds no code
        }
        List<String> targets = targets(cm);
        for (MethodModel m : cm.methods()) {
            String mname = m.methodName().stringValue();
            String mdesc = m.methodType().stringValue();
            List<Annotation> ma = annotations(m.findAttribute(Attributes.runtimeInvisibleAnnotations()),
                    m.findAttribute(Attributes.runtimeVisibleAnnotations()));
            if (mname.startsWith("<") || m.flags().has(AccessFlag.STATIC) || m.flags().has(AccessFlag.ABSTRACT)
                    || m.flags().has(AccessFlag.SYNTHETIC) || find(ma, MIXIN + "Shadow;") != null || find(ma, MIXIN + "Overwrite;") != null
                    || injector(ma) != null || find(ma, MIXIN + "Unique;") == null && declares(game, targets, mname, mdesc)) {
                continue;
            }
            for (String t : targets) {
                out.computeIfAbsent(t, k -> new java.util.HashSet<>()).add(mname + mdesc);
            }
        }
    }

    /** A mixin's targets ({@code @Mixin}'s value and targets), internal names. */
    static List<String> targets(ClassModel cm) {
        Annotation mixin = find(annotations(cm.findAttribute(Attributes.runtimeInvisibleAnnotations()),
                cm.findAttribute(Attributes.runtimeVisibleAnnotations())), MIXIN + "Mixin;");
        List<String> targets = new ArrayList<>();
        if (mixin != null) {
            for (AnnotationValue v : values(element(mixin, "value"))) {
                if (v instanceof AnnotationValue.OfClass c) {
                    String d = c.className().stringValue();
                    targets.add(d.substring(1, d.length() - 1));
                }
            }
            for (AnnotationValue v : values(element(mixin, "targets"))) {
                if (v instanceof AnnotationValue.OfString s) {
                    targets.add(s.stringValue().replace('.', '/'));
                }
            }
        }
        return targets;
    }

    static Mixin mixin(String name, String side, byte[] bytes, Function<String, byte[]> game, int defaultRequire,
                       Map<String, java.util.Set<String>> grafted, boolean strict, java.util.function.Predicate<String> own) {
        ClassModel cm = ClassFile.of().parse(bytes);
        List<Item> items = new ArrayList<>();
        List<String> targets = targets(cm);
        String self = cm.thisClass().asInternalName();
        boolean accessor = cm.flags().has(AccessFlag.INTERFACE);
        // another mod's class, and that mod not here (in the game's classes, or the other jars given): said, not judged (since 1.44)
        // (Fabric API's, net.fabricmc's, are Miracle Embroidery's: as before, not judged)
        List<String> absent = game == null ? List.of() : targets.stream().filter(t -> !t.startsWith("net/minecraft/")
                && !t.startsWith("com/mojang/") && !t.startsWith("net/fabricmc/") && !own.test(t) && game.apply(t) == null).toList();
        if (!absent.isEmpty()) {
            boolean pseudo = find(annotations(cm.findAttribute(Attributes.runtimeInvisibleAnnotations()),
                    cm.findAttribute(Attributes.runtimeVisibleAnnotations())), MIXIN + "Pseudo;") != null;
            for (String t : absent) {
                items.add(new Item("target", "", t, pseudo ? Verdict.OK : Verdict.CAVEAT, (pseudo
                        ? "not here (another mod's class, that mod not given): @Pseudo, so left out without a word, as Mixin does"
                        : "not here (another mod's class, that mod not given): left out, " + (strict
                        ? "and the game stops, as under Fabric (Mixin's error: a required config of a mod of Fabric Loader 0.19.4 on)"
                        : "with Mixin's warning, as under Fabric"))));
            }
            if (absent.size() == targets.size()) {
                return new Mixin(name, side, targets, accessor, items);     // nothing to judge it against
            }
        }
        if (EnumMixin.is(cm)) {
            enumMixin(cm, targets, game, items);
            return new Mixin(name, side, targets, false, items);
        }
        // the class itself
        for (String t : targets) {
            byte[] tb = game == null ? null : game.apply(t);
            if (game != null && tb == null && t.startsWith("net/minecraft/")) {
                items.add(new Item("target", "", t, Verdict.NEEDS, "the game has no " + t.replace('/', '.')));
            } else if (tb != null && !accessor && ClassFile.of().parse(tb).flags().has(AccessFlag.INTERFACE)) {
                items.add(new Item("target", "", t, Verdict.NEEDS, "a mixin into an interface: grafts go onto classes"));
            }
        }
        if (!accessor) {
            String sup = cm.superclass().map(ClassEntry::asInternalName).orElse("java/lang/Object");
            if (!sup.equals("java/lang/Object")) {
                items.add(new Item("extends", "", sup, Verdict.OK,
                        "extends " + sup.replace('/', '.') + " to reach inherited members: reached directly (opened by sesame if need be)"));
            }
            for (ClassEntry i : cm.interfaces()) {
                items.add(new Item("implements", "", i.asInternalName(), Verdict.OK,
                        "graft: the target implements " + i.asInternalName().replace('/', '.') + ", with the mixin's methods"));
            }
        }
        for (FieldModel f : cm.fields()) {
            List<Annotation> fa = annotations(f.findAttribute(Attributes.runtimeInvisibleAnnotations()),
                    f.findAttribute(Attributes.runtimeVisibleAnnotations()));
            String fname = f.fieldName().stringValue();
            boolean isStatic = f.flags().has(AccessFlag.STATIC);
            if (find(fa, MIXIN + "Shadow;") != null) {
                items.add(isStatic ? new Item("@Shadow field", fname, "", Verdict.OK, "the target's static field, reached directly (opened by sesame if need be)")
                        : new Item("@Shadow field", fname, "", Verdict.OK, "limb (field)"));
            } else if (isStatic) {
                items.add(new Item("static field", fname, "", Verdict.OK, "stays in the mixin class"));
            } else {
                items.add(new Item(find(fa, MIXIN + "Unique;") != null ? "@Unique field" : "field", fname, "", Verdict.OK,
                        "graft field"));
            }
        }
        for (MethodModel m : cm.methods()) {
            String mname = m.methodName().stringValue();
            String mdesc = m.methodType().stringValue();
            List<Annotation> ma = annotations(m.findAttribute(Attributes.runtimeInvisibleAnnotations()),
                    m.findAttribute(Attributes.runtimeVisibleAnnotations()));
            boolean isStatic = m.flags().has(AccessFlag.STATIC);
            if (mname.equals("<clinit>")) {
                continue;
            }
            if (mname.equals("<init>")) {
                constructor(m, items);
                continue;
            }
            superCalls(m, self, items);
            Annotation a;
            if ((a = find(ma, MIXIN + "Shadow;")) != null) {
                items.add(new Item("@Shadow method", mname, "", Verdict.OK,
                        isStatic ? "the target's static method, called directly (opened by sesame if need be)" : "limb (method)"));
            } else if ((a = find(ma, MIXIN + "gen/Accessor;")) != null || (a = find(ma, MIXIN + "gen/Invoker;")) != null) {
                String kind = a.className().stringValue().endsWith("Accessor;") ? "@Accessor" : "@Invoker";
                String member = strings(element(a, "value")).stream().findFirst().orElse("");
                if (!isStatic && declares(game, targets, mname, mdesc)) {
                    // named as the class's own method: Mixin merges it over that one (1.44)
                    items.add(new Item(kind, mname, member, Verdict.CAVEAT, "limb, named as the class's own method: it takes"
                            + " that one's place, as Mixin merges it" + (kind.equals("@Invoker") && (member.isEmpty() || member.equals(mname))
                            ? ", and calls itself: a StackOverflowError when called, as under Mixin" : "")));
                } else {
                    items.add(new Item(kind, mname, member,
                            Verdict.OK, isStatic ? "the access itself, in its body (the member opened by sesame if need be)" : "limb"));
                }
            } else if (find(ma, MIXIN + "Overwrite;") != null) {
                items.add(new Item("@Overwrite", mname, mname + mdesc, Verdict.OK,
                        "interceptHead, always cancelled with the overwrite's own result"));
            } else if ((a = injector(ma)) != null) {
                items.add(injection(a, mname, m, game, targets, defaultRequire, grafted));
            } else if (find(ma, MIXIN + "Unique;") == null && !accessor && !m.flags().has(AccessFlag.SYNTHETIC)
                    && declares(game, targets, mname, mdesc)) {
                items.add(new Item("@Overwrite (implicit)", mname, mname + mdesc, Verdict.OK,
                        "interceptHead, always cancelled with the overwrite's own result: the target has the same method"));
            } else if (find(ma, MIXIN + "Unique;") != null) {
                items.add(new Item("@Unique method", mname, "", Verdict.OK, isStatic ? "stays in the mixin class" : "graft method"));
            } else if (!accessor && !m.flags().has(AccessFlag.SYNTHETIC)) {
                items.add(new Item("method", mname, "", Verdict.OK, isStatic ? "stays in the mixin class"
                        : !m.flags().has(AccessFlag.PRIVATE) && inherits(game, targets, mname, mdesc)
                        ? "graft method, and the class's own (@Own), as Mixin merges it: it overrides what the target inherits"
                        : "graft method"));
            }
        }
        return new Mixin(name, side, targets, accessor, items);
    }

    /**
     * An enum mixin (since OPWGB 1.11): its constants, each added to the target enum as it loads
     * (RGCT's {@code enumConstant}), made with the target's constructor the mixin shadows.
     */
    static void enumMixin(ClassModel cm, List<String> targets, Function<String, byte[]> game, List<Item> items) {
        EnumMixin.Result r = EnumMixin.read(cm);
        if (r.problem() != null) {
            items.add(new Item("enum mixin", "", "", Verdict.NEEDS, "an enum mixin: " + r.problem()));
            return;
        }
        if (targets.size() != 1) {
            items.add(new Item("enum mixin", "", "", Verdict.NEEDS, "an enum mixin of " + targets.size() + " targets: not yet"));
            return;
        }
        byte[] tb = game == null ? null : game.apply(targets.getFirst());
        ClassModel t = tb == null ? null : ClassFile.of().parse(tb);
        if (t != null && !t.flags().has(AccessFlag.ENUM)) {
            items.add(new Item("enum mixin", "", targets.getFirst(), Verdict.NEEDS, "an enum mixin into a class that isn't an enum"));
            return;
        }
        for (EnumMixin.Constant c : r.constants()) {
            if (t != null && t.methods().stream().noneMatch(m -> m.methodName().equalsString("<init>")
                    && m.methodType().equalsString(c.constructor()))) {
                items.add(new Item("enum constant", c.name(), "", Verdict.NEEDS, "made with a constructor " + c.constructor()
                        + " the game's " + targets.getFirst().replace('/', '.') + " hasn't got"));
            } else {
                items.add(new Item("enum constant", c.name(), "", Verdict.OK, "enumConstant: added to the enum as it loads,"
                        + " made in its static initializer with its constructor " + c.constructor() + ", its ordinal after the enum's own"));
            }
        }
    }

    /** Whether the game's target (the only one) declares this method itself: a mixin method like it overwrites it. */
    static boolean declares(Function<String, byte[]> game, List<String> targets, String name, String desc) {
        if (game == null || targets.size() != 1 || name.startsWith("lambda$")) {
            return false;
        }
        byte[] tb = game.apply(targets.getFirst());
        return tb != null && ClassFile.of().parse(tb).methods().stream()
                .anyMatch(tm -> tm.methodName().equalsString(name) && tm.methodType().equalsString(desc));
    }

    /**
     * Whether the game's target (the only one) inherits this instance method: a superclass's (not
     * private) or an interface's. The mixin's method is then the class's own, as Mixin merges it.
     */
    static boolean inherits(Function<String, byte[]> game, List<String> targets, String name, String desc) {
        if (game == null || targets.size() != 1) {
            return false;
        }
        java.util.ArrayDeque<String> todo = new java.util.ArrayDeque<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        byte[] tb = game.apply(targets.getFirst());
        if (tb == null) {
            return false;
        }
        ClassModel t = ClassFile.of().parse(tb);
        t.superclass().ifPresent(s -> todo.add(s.asInternalName()));
        t.interfaces().forEach(i -> todo.add(i.asInternalName()));
        while (!todo.isEmpty()) {
            String c = todo.pop();
            byte[] b = seen.add(c) ? game.apply(c) : null;
            if (b == null) {
                continue;
            }
            ClassModel cm = ClassFile.of().parse(b);
            if (cm.methods().stream().anyMatch(x -> x.methodName().equalsString(name) && x.methodType().equalsString(desc)
                    && !x.flags().has(AccessFlag.STATIC) && !x.flags().has(AccessFlag.PRIVATE))) {
                return true;
            }
            cm.superclass().ifPresent(s -> todo.add(s.asInternalName()));
            cm.interfaces().forEach(i -> todo.add(i.asInternalName()));
        }
        return false;
    }

    /** A constructor: field initializers become eggs; writing the target's own fields isn't one. */
    static void constructor(MethodModel m, List<Item> items) {
        boolean code = false;
        for (CodeElement e : m.code().map(c -> c.elementList()).orElse(List.of())) {
            if (e instanceof java.lang.classfile.instruction.FieldInstruction f && f.opcode() == Opcode.PUTFIELD) {
                code = true;
            }
        }
        if (code) {
            items.add(new Item("constructor", "<init>", "", Verdict.CAVEAT,
                    "field initializers: eggs (@AbOvo), hatched at the first read instead of at construction"));
        }
    }

    /** {@code super.foo()} in a mixin method: a default method of a graft can't make it. */
    static void superCalls(MethodModel m, String self, List<Item> items) {
        for (CodeElement e : m.code().map(c -> c.elementList()).orElse(List.of())) {
            if (e instanceof InvokeInstruction ii && ii.opcode() == Opcode.INVOKESPECIAL && !ii.name().equalsString("<init>")
                    && !ii.owner().asInternalName().equals(self)) {
                items.add(ii.isInterface()
                        ? new Item("super call", m.methodName().stringValue(), ii.owner().asInternalName() + "." + ii.name().stringValue(),
                                Verdict.OK, ii.owner().asInternalName().replace('/', '.') + ".super." + ii.name().stringValue()
                                + "(): the interface's default, the graft's super (the graft extends the mixin's interfaces)")
                        : new Item("super call", m.methodName().stringValue(), ii.owner().asInternalName() + "." + ii.name().stringValue(),
                                Verdict.OK, "super." + ii.name().stringValue() + "(): a super limb (@Limb(superMethod))"));
                return;
            }
        }
    }

    public static Annotation injector(List<Annotation> ma) {
        for (Annotation a : ma) {
            String c = a.className().stringValue();
            // not injections themselves: where (@At, @Slice), a parameter's type (@Coerce), a constraint (@Group),
            // an expression's names (MixinExtras' @Definition)
            if ((c.startsWith(INJECT) && !c.equals(INJECT + "At;") && !c.equals(INJECT + "Slice;") && !c.equals(INJECT + "Coerce;")
                    && !c.equals(INJECT + "Group;"))
                    || (c.startsWith(EXTRAS) && !c.contains("/sugar/") && !c.contains("/expression/"))) {
                return a;
            }
        }
        return null;
    }

    // --- one injection --------------------------------------------------------------------------------

    static Item injection(Annotation a, String handler, MethodModel m, Function<String, byte[]> game, List<String> targets,
                          int defaultRequire, Map<String, java.util.Set<String>> grafted) {
        String c = a.className().stringValue();
        String kind = "@" + c.substring(c.lastIndexOf('/') + 1, c.length() - 1);
        List<String> methods = strings(element(a, "method"));
        String target = String.join(", ", methods);
        List<Annotation> ats = new ArrayList<>();
        for (AnnotationValue v : values(element(a, "at"))) {
            if (v instanceof AnnotationValue.OfAnnotation an) {
                ats.add(an.annotation());
            }
        }
        Annotation at = ats.isEmpty() ? null : ats.getFirst();
        String atValue = at == null ? "" : strings(element(at, "value")).stream().findFirst().orElse("");
        String atTarget = at == null ? "" : atTarget(at);
        int ordinal = at == null ? -1 : intValue(element(at, "ordinal"), -1);
        String shift = at == null ? "" : enumValue(element(at, "shift"));
        boolean cancellable = boolValue(element(a, "cancellable"));
        boolean locals = !enumValue(element(a, "locals")).isEmpty() && !enumValue(element(a, "locals")).equals("NO_CAPTURE");
        boolean sugarLocals = hasLocalParams(m);
        boolean slice = element(a, "slice") != null;
        String what = kind + (atValue.isEmpty() ? "" : "@" + atValue) + (cancellable ? " cancellable" : "")
                + (sugarLocals ? " +@Local" : "") + (locals ? " +locals" : "");
        String enc = ordinal >= 0 ? ".encore(" + ordinal + ")" : "";
        String call = call(atValue, atTarget, at);
        // what can't be said at all, first
        for (String meth : methods) {
            if (pattern(meth)) {
                String bad = badPattern(meth);
                if (bad != null) {
                    return new Item(what, handler, target, Verdict.NEEDS, bad);
                }
                continue;                       // every method the patterns pick (since 1.48)
            }
            if (meth.contains("*") && !meth.equals("<init>*") && !meth.matches("[^*]+\\*") && !meth.equals("*")) {
                // name*: every overload, and *: every method that has the point (since 1.29), fine
                return new Item(what, handler, target, Verdict.NEEDS, "a wildcard target (" + meth + ")");
            }
        }
        if (methods.size() > 1) {
            // one registration each: fine
            what += " x" + methods.size();
        }
        // a method no mixin adds to the game's class: one a mixin adds is there for the injection, as under Mixin
        List<String> added = new ArrayList<>();
        List<String> ofGame = new ArrayList<>();
        for (String meth : methods) {
            (missingMethod(List.of(meth), game, targets) != null && graftedMethod(meth, targets, grafted) ? added : ofGame).add(meth);
        }
        if (!added.isEmpty()) {
            if (!ofGame.isEmpty() || !kind.equals("@Inject") || !List.of("HEAD", "RETURN", "TAIL").contains(atValue) || sugarLocals || locals) {
                return needs(what, handler, target, "an injection into " + String.join(", ", added) + ", which a mixin adds:"
                        + " only an @Inject at HEAD, RETURN or TAIL, without locals, yet");
            }
            return ok(what, handler, target, (atValue.equals("HEAD") ? "interceptHead" : "interceptReturn")
                    + " of " + String.join(", ", added) + ", which a mixin adds: on its graft, where the method is");
        }
        String missing = missingMethod(methods, game, targets);
        if (missing != null && methods.size() > 1 && methods.stream().anyMatch(x -> missingMethod(List.of(x), game, targets) == null)) {
            // Mixin's require counts what's injected in all of them: some there will do
            String some = missing.replace(": another version's mixin?", "");
            missing = null;
            what += " (" + some.substring(some.lastIndexOf(' ') + 1) + "... left out)";
        }
        if (missing != null) {
            int require = intValue(element(a, "require"), -1);
            if ((require < 0 ? defaultRequire : require) == 0) {
                return new Item(what, handler, target, Verdict.CAVEAT, "optional (require = 0), and " + missing.replace(
                        ": another version's mixin?", "") + ": skipped, as Mixin would");
            }
            return new Item(what, handler, target, Verdict.NEEDS, missing);
        }
        if (slice && (kind.equals("@ModifyConstant") || !List.of("INVOKE", "FIELD", "NEW", "CONSTANT").contains(atValue))) {
            return new Item(what, handler, target, Verdict.NEEDS, "a slice: only part of the method");
        }
        if (locals && !kind.equals("@Inject")) {
            return new Item(what, handler, target, Verdict.NEEDS, "old-style local capture (LocalCapture) on a " + kind);
        }
        String here = (sugarLocals || locals ? ", locals by name" : "")
                + (slice ? ", in a slice: the points there, by their place in the method (encore)" : "");
        if (atValue.equals("MIXINEXTRAS:EXPRESSION")) {
            return expression(what, handler, target, kind, m, at, methods, game, targets, here);
        }
        return switch (kind) {
            case "@Inject" -> switch (atValue) {
                case "HEAD" -> ok(what, handler, target, "interceptHead" + here);
                case "RETURN" -> ok(what, handler, target, "interceptReturn" + here);
                case "TAIL" -> tail(what, handler, target, methods, game, targets, here);
                case "INVOKE", "FIELD" -> call == null || call.endsWith(".element()") ? needs(what, handler, target, "a target it can't read: " + atTarget)
                        : shift.equals("BY") ? new Item(what, handler, target, Verdict.CAVEAT, "intercept at the point "
                                + intValue(element(at, "by"), 0) + " instructions off " + call + enc
                                + ", as RGCT names it there (a call, a field, a store, a load)" + here)
                        : shift.equals("AFTER") ? ok(what, handler, target, "interceptAfterCall(" + call + enc + ")" + here)
                        : ok(what, handler, target, "interceptCall(" + call + enc + ")" + here);
                case "INVOKE_ASSIGN" -> assign(what, handler, target, atTarget, at, enc, here);
                case "CTOR_HEAD" -> ctorHead(what, handler, target, methods, at, here);
                case "NEW" -> call == null ? needs(what, handler, target, "a target it can't read: " + atTarget)
                        : shift.equals("BY") ? needs(what, handler, target, "an intercept some instructions off a new (shift BY)")
                        : shift.equals("AFTER") ? ok(what, handler, target, "interceptAfterCall(" + call + enc + "): the object made" + here)
                        : new Item(what, handler, target, Verdict.CAVEAT, "interceptCall(" + call + enc
                                + "): before the constructor's call, its arguments made, not before them" + here);
                default -> needs(what, handler, target, "@At(\"" + atValue + "\")");
            };
            case "@Redirect" -> call == null ? needs(what, handler, target, at == null ? "no @At" : "@At(\"" + atValue + "\")")
                    : ok(what, handler, target, "redirect(" + call + enc + "), one mod per call");
            case "@WrapOperation" -> call == null ? needs(what, handler, target, "@At(\"" + atValue + "\")")
                    : ok(what, handler, target, "wrap(" + call + enc + ")" + (sugarLocals ? ", locals by original.here()" : ""));
            case "@WrapWithCondition" -> call == null ? needs(what, handler, target, "@At(\"" + atValue + "\")")
                    : ok(what, handler, target, "wrapVoid(" + call + enc + "), skipping original" + (sugarLocals ? ", locals by here" : ""));
            case "@ModifyArg" -> call == null || !atValue.equals("INVOKE") ? needs(what, handler, target, "@At(\"" + atValue + "\")")
                    : ok(what, handler, target, "modifyArg(" + call + enc + ", " + intValue(element(a, "index"), -1) + ")" + here);
            case "@ModifyExpressionValue" -> call == null ? needs(what, handler, target, "@At(\"" + atValue + "\")")
                    : ok(what, handler, target, "modifyResult(" + call + enc + ")" + here);
            case "@ModifyReturnValue" -> ok(what, handler, target, "interceptReturn, setting the return value" + here);
            case "@ModifyVariable" -> switch (atValue) {
                case "HEAD" -> ok(what, handler, target, "interceptHead, setting it" + here);
                case "INVOKE", "FIELD" -> call == null || call.endsWith(".element()")
                        ? needs(what, handler, target, "a target it can't read: " + atTarget)
                        // some instructions off the call (since 1.46): set at the point RGCT names there (Architectury's
                        // setScreen, one before the field's store: the value stored is the one set)
                        : shift.equals("BY") ? new Item(what, handler, target, Verdict.CAVEAT, "intercept at the point "
                                + intValue(element(at, "by"), 0) + " instructions off " + call + enc
                                + ", as RGCT names it there (a call, a field, a store, a load), setting it" + here)
                        : ok(what, handler, target, (shift.equals("AFTER") ? "interceptAfterCall(" : "interceptCall(") + call + enc
                        + "), setting it" + here);
                case "INVOKE_ASSIGN" -> assign(what, handler, target, atTarget, at, enc, ", setting it" + here);
                case "STORE" -> ok(what, handler, target, "interceptAfterCall(Rgct.store(...)" + enc + ") at each store to it, setting it" + here);
                case "LOAD" -> ok(what, handler, target, "interceptCall(Rgct.load(...)" + enc + ") before each load of it, setting it" + here);
                // before the new's NEW, its arguments not made yet; after the NEW (shift AFTER) a local is the same
                case "NEW" -> call == null || shift.equals("BY") ? needs(what, handler, target, call == null
                        ? "a target it can't read: " + atTarget : "a local changed some instructions off a new (shift BY)")
                        : ok(what, handler, target, "interceptCall(" + call.replace("Rgct.construct(", "Rgct.allocate(") + enc
                        + "): before the new, its arguments not made yet, setting it" + here);
                default -> needs(what, handler, target, "a local changed at @At(\"" + atValue + "\")");
            };
            case "@ModifyArgs" -> call == null || !atValue.equals("INVOKE") ? needs(what, handler, target, "@At(\"" + atValue + "\")")
                    : ok(what, handler, target, "wrap(" + call + "): its arguments as Args, then the call");
            case "@ModifyConstant" -> {
                List<String> cs = new ArrayList<>();
                String refused = null;
                boolean caveat = false;             // a class, without the game's method to tell where it is
                String skipped = null;              // a class the method hasn't, and that's fine (require = 0)
                int require = intValue(element(a, "require"), -1) < 0 ? defaultRequire : intValue(element(a, "require"), -1);
                for (AnnotationValue v : values(element(a, "constant"))) {
                    Annotation k0 = v instanceof AnnotationValue.OfAnnotation an ? an.annotation() : null;
                    String cls = k0 == null ? null : classValue(k0);
                    if (cls != null) {
                        // a class: an instanceof's or a class literal's, as the game's method has it
                        String[] k = classConstant(cls, intValue(element(k0, "ordinal"), -1), methods, game, targets);
                        if (k[0] == null || k[0].equals("none") && require > 0) {
                            refused = k[1];
                            break;
                        }
                        if (k[0].equals("none")) {
                            skipped = "optional (require = 0), and " + k[1] + ": skipped, as Mixin would";
                            continue;
                        }
                        caveat |= k[0].equals("caveat");
                        cs.add(k[1]);
                        continue;
                    }
                    String[] k = k0 == null ? null : constant(k0);
                    if (k == null) {
                        cs = null;
                        break;
                    }
                    cs.add("Rgct.constant(" + k[1] + ":" + k[0] + ")");
                }
                if (refused != null) {
                    yield needs(what, handler, target, refused);
                }
                if (cs != null && cs.isEmpty() && skipped != null) {
                    yield new Item(what, handler, target, Verdict.CAVEAT, skipped);
                }
                if (cs == null || cs.isEmpty()) {
                    yield needs(what, handler, target, "a constant RGCT doesn't name (null, a zero condition, or none given)");
                }
                if (sugarLocals) {
                    yield needs(what, handler, target, "@Local at a constant");
                }
                String becomes = cs.stream().allMatch(x -> x.startsWith("Rgct.constant("))
                        ? "modifyResult(" + String.join(", ", cs) + ")" : String.join(", ", cs);
                yield new Item(what, handler, target, caveat ? Verdict.CAVEAT : Verdict.OK, becomes);
            }
            case "@ModifyReceiver" -> call == null || call.endsWith(".element()") || call.startsWith("Rgct.constant") || call.startsWith("Rgct.construct")
                    ? needs(what, handler, target, "@At(\"" + atValue + "\")")
                    : ok(what, handler, target, "wrap(" + call + enc + "): the call on the receiver its handler gives" + here);
            case "@WrapMethod" -> ok(what, handler, target, "wrapMethod, its body as original");
            default -> needs(what, handler, target, "unknown to the translator: " + kind);
        };
    }

    /**
     * Mixin's {@code @At("CTOR_HEAD")} (since 1.43): in a constructor, right after its super(...) or
     * this(...) (the object made, before the field initialisers); in any other method, its head.
     * {@code enforce=PRE_BODY} (since 1.44): where its body starts, past the field initialisers, as
     * Mixin finds it by the line numbers.
     */
    static Item ctorHead(String what, String handler, String target, List<String> methods, Annotation at, String here) {
        String enforce = strings(element(at, "args")).stream().filter(x -> x.startsWith("enforce="))
                .map(x -> x.substring("enforce=".length())).reduce((x, y) -> y).orElse("DEFAULT");
        if (!List.of("DEFAULT", "POST_DELEGATE", "PRE_BODY").contains(enforce)) {
            return needs(what, handler, target, "@At(\"CTOR_HEAD\") with enforce=" + enforce);
        }
        if (methods.stream().noneMatch(x -> x.startsWith("<init>"))) {
            return ok(what, handler, target, "interceptHead: not a constructor, so its head" + here);
        }
        if (enforce.equals("PRE_BODY")) {
            return ok(what, handler, target, "interceptCall at where the constructor's body starts, past its field initialisers,"
                    + " by its line numbers, as Mixin finds it (the point RGCT names there)" + here);
        }
        return ok(what, handler, target, "interceptAfterCall(Rgct.constructorCall(...)): after the constructor's super(...) or this(...)"
                + (enforce.equals("DEFAULT") ? ", or the last of its class's made in it" : "") + here);
    }

    /** INVOKE_ASSIGN: after the store of the call's result (RGCT's store), or after the call when it isn't stored. */
    static Item assign(String what, String handler, String target, String atTarget, Annotation at, String enc, String here) {
        String call = call("INVOKE", atTarget, at);
        return call == null ? needs(what, handler, target, "a target it can't read: " + atTarget)
                : ok(what, handler, target, "interceptAfterCall(Rgct.store(...)) at the local " + call + enc + " sets" + here);
    }

    /**
     * An injection at a MixinExtras expression: read, and matched against the game's method when the
     * game is here, to the point it comes to (a call, a field, a constant, a new, a store, a lambda).
     */
    static Item expression(String what, String handler, String target, String kind, MethodModel m, Annotation at,
                           List<String> methods, Function<String, byte[]> game, List<String> targets, String here) {
        String verb = switch (kind) {
            case "@Inject" -> "intercept";
            case "@ModifyVariable" -> "intercept, setting it,";
            case "@ModifyExpressionValue" -> "modifyResult";
            case "@WrapOperation" -> "wrap";
            case "@WrapWithCondition" -> "wrapVoid";
            case "@ModifyArg" -> "modifyArg";
            case "@ModifyArgs" -> "wrap (Args)";
            case "@ModifyReceiver" -> "wrap (its receiver)";
            case "@Redirect" -> "redirect";
            default -> null;
        };
        if (verb == null) {
            return needs(what, handler, target, "an expression for a " + kind);
        }
        String unread = Expressions.readable(m);
        if (unread != null) {
            return needs(what, handler, target, unread);
        }
        byte[] tb = game == null || targets.size() != 1 ? null : game.apply(targets.getFirst());
        if (tb == null) {
            return new Item(what, handler, target, Verdict.CAVEAT, verb + " where the expression comes to: matched against the game's "
                    + "method when translating" + here);
        }
        boolean inject = kind.equals("@Inject") || kind.equals("@ModifyVariable");
        List<String> where = new ArrayList<>();
        for (MethodModel tm : ClassFile.of().parse(tb).methods()) {
            for (String want : methods) {
                String plain = want.startsWith("L") && want.contains(";") ? want.substring(want.indexOf(';') + 1) : want;
                int paren = plain.indexOf('(');
                String name = paren < 0 ? plain : plain.substring(0, paren);
                if (!tm.methodName().equalsString(name) || paren >= 0 && !tm.methodType().equalsString(plain.substring(paren))) {
                    continue;
                }
                var found = Expressions.find(m, at, tm, inject);
                if (found.why() != null) {
                    return needs(what, handler, target, found.why());
                }
                for (var p : found.points()) {
                    String point = Expressions.describe(p);
                    if (!inject && (p.kind().equals("store") || p.kind().equals("lambda") && !kind.equals("@ModifyExpressionValue"))) {
                        return needs(what, handler, target, "the expression comes to " + point + ", which a " + kind + " can't change");
                    }
                    if (p.kind().equals("compare") && !kind.equals("@ModifyExpressionValue") && !kind.equals("@WrapOperation")) {
                        return needs(what, handler, target, "the expression comes to " + point + ", which a " + kind + " doesn't take yet");
                    }
                    where.add(inject ? (p.after() ? "interceptAfterCall(" : "interceptCall(") + point + ")" : verb + "(" + point + ")");
                }
            }
        }
        return where.isEmpty() ? needs(what, handler, target, "the expression's method isn't in the game")
                : ok(what, handler, target, String.join(", ", where) + here);
    }

    /**
     * A constant as RGCT names it ({@code Rgct.constant}): its type ({@code I}, {@code J}, {@code F},
     * {@code D}, {@code Ljava/lang/String;}) and its value as {@code String.valueOf} writes it; null
     * for what RGCT doesn't name (null, a class, none or several).
     */
    public static String[] constant(String key, String value) {
        try {
            return switch (key) {
                case "intValue" -> new String[] {"I", String.valueOf(Integer.parseInt(value.trim()))};
                case "longValue" -> new String[] {"J", String.valueOf(Long.parseLong(value.trim().replaceAll("[lL]$", "")))};
                case "floatValue" -> new String[] {"F", String.valueOf(Float.parseFloat(value.trim()))};
                case "doubleValue" -> new String[] {"D", String.valueOf(Double.parseDouble(value.trim()))};
                case "stringValue" -> value.contains("\t") || value.contains("\n") ? null : new String[] {"Ljava/lang/String;", value};
                default -> null;
            };
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * {@code @At("NEW")}'s class (internal name) and constructor descriptor, the descriptor null when
     * only the class is given: {@code "Lpkg/Foo;<init>(I)V"}, {@code "(I)Lpkg/Foo;"}, {@code "Lpkg/Foo;"},
     * {@code "pkg/Foo"}, or {@code args = "class=pkg.Foo"}.
     */
    public static String[] newTarget(String target, List<String> args) {
        String t = target;
        if (t.isEmpty()) {
            for (String a : args) {
                if (a.startsWith("class=")) {
                    t = a.substring(6);
                }
            }
        }
        if (t.isEmpty()) {
            return null;
        }
        String owner;
        String desc = null;
        if (t.startsWith("L") && t.contains(";")) {
            owner = t.substring(1, t.indexOf(';'));
            String rest = t.substring(t.indexOf(';') + 1);
            if (rest.startsWith("<init>(")) {
                desc = rest.substring("<init>".length());
            } else if (!rest.isEmpty()) {
                return null;
            }
        } else if (t.startsWith("(") && t.contains(")L") && t.endsWith(";")) {
            // the constructor as a factory's descriptor: its arguments, returning the class
            owner = t.substring(t.indexOf(")L") + 2, t.length() - 1);
            desc = t.substring(0, t.indexOf(')') + 1) + "V";
        } else if (t.startsWith("(")) {
            return null;
        } else {
            owner = t.replace('.', '/');
        }
        return new String[] {owner, desc};
    }

    /** {@code @At("CONSTANT", args = "intValue=5")}'s constant. */
    public static String[] constantArgs(List<String> args) {
        String[] found = null;
        for (String a : args) {
            int eq = a.indexOf('=');
            if (eq < 0) {
                continue;
            }
            String[] c = constant(a.substring(0, eq).trim(), a.substring(eq + 1));
            if (c == null || found != null) {
                return null;
            }
            found = c;
        }
        return found;
    }

    /** A {@code @Constant}'s constant, or null; ints may be given as Mixin's other whole types. */
    public static String[] constant(Annotation c) {
        String[] found = null;
        for (AnnotationElement e : c.elements()) {
            String key = e.name().stringValue();
            String v = switch (e.value()) {
                case AnnotationValue.OfInt x -> String.valueOf(x.intValue());
                case AnnotationValue.OfLong x -> String.valueOf(x.longValue());
                case AnnotationValue.OfFloat x -> String.valueOf(x.floatValue());
                case AnnotationValue.OfDouble x -> String.valueOf(x.doubleValue());
                case AnnotationValue.OfString x -> x.stringValue();
                default -> null;
            };
            if (key.equals("ordinal") || key.equals("log") || key.equals("slice")) {
                continue;
            }
            String[] k = v == null ? null : constant(key, v);
            if (k == null || found != null) {
                return null;                // a class, null, expandZeroConditions, or two at once
            }
            found = k;
        }
        return found;
    }

    /** A {@code @Constant(classValue = ...)}'s class (internal name), or null when it's another constant, or more. */
    public static String classValue(Annotation c) {
        String found = null;
        for (AnnotationElement e : c.elements()) {
            String key = e.name().stringValue();
            if (key.equals("ordinal") || key.equals("log") || key.equals("slice")) {
                continue;
            }
            if (!key.equals("classValue") || !(e.value() instanceof AnnotationValue.OfClass k)) {
                return null;
            }
            String d = k.className().stringValue();
            found = d.startsWith("L") ? d.substring(1, d.length() - 1) : d;
        }
        return found;
    }

    /**
     * Where a method's code has a class as a constant, as Mixin's {@code @Constant(classValue)} finds
     * it, in the code's order: {@code ldc} (a class literal), {@code checkcast}, {@code instanceof}.
     */
    public static List<String> classSites(MethodModel tm, String cls) {
        List<String> out = new ArrayList<>();
        for (CodeElement e : tm.code().map(c -> c.elementList()).orElse(List.of())) {
            if (e instanceof java.lang.classfile.instruction.ConstantInstruction ci
                    && ci.constantValue() instanceof java.lang.constant.ClassDesc cd && cd.descriptorString().equals(desc(cls))) {
                out.add("ldc");
            } else if (e instanceof java.lang.classfile.instruction.TypeCheckInstruction tc && tc.type().asInternalName().equals(cls)) {
                out.add(tc.opcode() == Opcode.CHECKCAST ? "checkcast" : "instanceof");
            }
        }
        return out;
    }

    private static String desc(String internal) {
        return internal.startsWith("[") ? internal : "L" + internal + ";";
    }

    /**
     * A class constant of an injection's methods, as the translator takes it: {@code {null, why}}
     * when it can't, {@code {"none", why}} when there's none of it, {@code {"caveat", ...}} without the
     * game's method to tell, else {@code {"ok", what it becomes}}. Mixin's {@code @ModifyConstant} redirects
     * an {@code instanceof} of the class to its handler, changes a class literal, and refuses a cast
     * ({@code InvalidInjectionException}); {@code ordinal} counts all three.
     */
    static String[] classConstant(String cls, int ordinal, List<String> methods, Function<String, byte[]> game, List<String> targets) {
        String name = cls.replace('/', '.');
        byte[] tb = game == null || targets.size() != 1 ? null : game.apply(targets.getFirst());
        if (tb == null) {
            return new String[] {"caveat", "the class " + name + ": an instanceof (wrap(Rgct.instanceOf)) or a class literal"
                    + " (modifyResult(Rgct.classLiteral)), as the game's method has it when translating"};
        }
        java.util.Set<String> kinds = new java.util.LinkedHashSet<>();
        for (MethodModel tm : ClassFile.of().parse(tb).methods()) {
            for (String want : methods) {
                String plain = want.startsWith("L") && want.contains(";") ? want.substring(want.indexOf(';') + 1) : want;
                int paren = plain.indexOf('(');
                String mname = paren < 0 ? plain : plain.substring(0, paren);
                if (!tm.methodName().equalsString(mname) || paren >= 0 && !tm.methodType().equalsString(plain.substring(paren))) {
                    continue;
                }
                List<String> sites = classSites(tm, cls);
                if (ordinal >= 0) {
                    sites = ordinal < sites.size() ? List.of(sites.get(ordinal)) : List.of();
                }
                kinds.addAll(sites);
            }
        }
        if (kinds.contains("checkcast")) {
            return new String[] {null, "the class constant " + name + " is a cast's there, which Mixin's @ModifyConstant"
                    + " refuses too (InvalidInjectionException)"};
        }
        if (kinds.isEmpty()) {
            return new String[] {"none", "the game's method has no " + name + " as a constant (an instanceof, a class literal)"};
        }
        List<String> out = new ArrayList<>();
        if (kinds.contains("instanceof")) {
            out.add("wrap(Rgct.instanceOf(\"" + name + "\")): its handler's test instead");
        }
        if (kinds.contains("ldc")) {
            out.add("modifyResult(Rgct.classLiteral(\"" + name + "\"))");
        }
        return new String[] {"ok", String.join(", ", out)};
    }

    /** The {@code @At} target as an RGCT call, or null when it isn't one (yet). */
    static String call(String atValue, String atTarget, Annotation at) {
        if (atValue.equals("CONSTANT")) {
            String[] c = constantArgs(strings(element(at, "args")));
            return c == null ? null : "Rgct.constant(" + c[1] + ":" + c[0] + ")";
        }
        if (atValue.equals("NEW")) {
            String[] n = newTarget(atTarget, strings(element(at, "args")));
            return n == null ? null : "Rgct.construct(\"" + n[0].replace('/', '.') + "\", " + (n[1] == null ? "its handler's" : "\"" + n[1] + "\"") + ")";
        }
        if (atTarget.isEmpty() || !atTarget.startsWith("L") || !atTarget.contains(";")) {
            return null;
        }
        int semi = atTarget.indexOf(';');
        String owner = atTarget.substring(1, semi).replace('/', '.');
        String rest = atTarget.substring(semi + 1);
        if (atValue.equals("INVOKE") && rest.contains("(")) {
            int paren = rest.indexOf('(');
            if (rest.startsWith("<init>(")) {
                // a constructor's call, as Mixin matches it (since 1.40): a this(...) or super(...), or a new's
                String d = "\"" + owner + "\", \"" + rest.substring(paren) + "\")";
                return "Rgct.constructorCall(" + d + " or a new's Rgct.construct(" + d;
            }
            return "Rgct.call(\"" + owner + "\", \"" + rest.substring(0, paren) + "\", \"" + rest.substring(paren) + "\")";
        }
        if (atValue.equals("FIELD") && rest.contains(":")) {
            int colon = rest.indexOf(':');
            List<String> args = strings(element(at, "args"));
            if (args.contains("array=get")) {
                return "Rgct.harvest(\"" + owner + "\", \"" + rest.substring(0, colon) + "\", \"" + rest.substring(colon + 1) + "\").element()";
            }
            if (args.stream().anyMatch(x -> x.startsWith("array="))) {
                return null;            // array=set, array=length: not yet
            }
            String op = intValue(element(at, "opcode"), -1) == -1 ? "both" : switch (intValue(element(at, "opcode"), -1)) {
                case 0xb4, 0xb2 -> "harvest";        // getfield, getstatic
                case 0xb5, 0xb3 -> "sow";            // putfield, putstatic
                default -> "both";
            };
            String fn = op.equals("both") ? "harvest+sow" : op;
            return "Rgct." + fn + "(\"" + owner + "\", \"" + rest.substring(0, colon) + "\", \"" + rest.substring(colon + 1) + "\")";
        }
        return null;
    }

    /**
     * Why the game doesn't have a target method, or null when it does (or there's no game to ask):
     * a mixin for another version, most likely. Mixin's {@code require} would fail the same way.
     */
    static String missingMethod(List<String> methods, Function<String, byte[]> game, List<String> targets) {
        methods = methods.stream().filter(x -> !pattern(x)).toList();       // a pattern may pick none, as under Mixin
        if (game == null || targets.size() != 1) {
            return null;
        }
        byte[] tb = game.apply(targets.getFirst());
        if (tb == null) {
            return null;
        }
        ClassModel t = ClassFile.of().parse(tb);
        for (String want : methods) {
            String plain = want.startsWith("L") && want.contains(";") ? want.substring(want.indexOf(';') + 1) : want;
            int paren = plain.indexOf('(');
            String name = paren < 0 ? plain : plain.substring(0, paren);
            String desc = paren < 0 ? null : plain.substring(paren);
            if (name.endsWith("*")) {
                continue;
            }
            boolean found = t.methods().stream().anyMatch(tm -> tm.methodName().equalsString(name)
                    && (desc == null || tm.methodType().equalsString(desc)));
            if (!found) {
                return "the game's " + targets.getFirst().replace('/', '.') + " has no " + plain + ": another version's mixin?";
            }
        }
        return null;
    }

    /** Mixin's {@code MemberMatcher}: {@code /name/}, {@code owner=/.../}, {@code name=/.../}, {@code desc=/.../}, in any order. */
    private static final java.util.regex.Pattern PATTERNS = java.util.regex.Pattern.compile("((owner|name|desc)\\s*=\\s*)?/(.*?)(?<!\\\\)/");

    /** Whether a selector is one of regular expressions: Mixin goes by the slash it ends with. */
    public static boolean pattern(String selector) {
        return selector.endsWith("/");
    }

    /** What's wrong with a selector of patterns, as Mixin would throw; null when nothing is. */
    static String badPattern(String selector) {
        java.util.Set<String> seen = new java.util.HashSet<>();
        var m = PATTERNS.matcher(selector);
        while (m.find()) {
            if (!seen.add(m.group(2) == null ? "name" : m.group(2))) {
                return "a pattern target naming its " + (m.group(2) == null ? "name" : m.group(2)) + " twice, which Mixin refuses too: " + selector;
            }
            try {
                java.util.regex.Pattern.compile(m.group(3));
            } catch (java.util.regex.PatternSyntaxException e) {
                return "a pattern target that isn't a regular expression, which Mixin refuses too: " + selector;
            }
        }
        return seen.isEmpty() ? "a pattern target it can't read, which Mixin refuses too: " + selector : null;
    }

    /**
     * Whether a selector of patterns picks a method. Mixin's {@code MemberMatcher} asks owner, name
     * and descriptor in turn and keeps the last answer, not all of them: with both a name and a
     * descriptor given, the descriptor alone decides (sponge-mixin 0.17.5). So it does here.
     */
    public static boolean picks(String selector, String owner, String name, String desc) {
        java.util.regex.Pattern[] want = new java.util.regex.Pattern[3];
        var m = PATTERNS.matcher(selector);
        while (m.find()) {
            want["owner".equals(m.group(2)) ? 0 : "desc".equals(m.group(2)) ? 2 : 1] = java.util.regex.Pattern.compile(m.group(3));
        }
        String[] have = {owner, name, desc};
        boolean picked = false;
        for (int i = 0; i < 3; i++) {
            if (want[i] != null) {
                picked = want[i].matcher(have[i]).find();
            }
        }
        return picked;
    }

    /** Whether a mixin of the jar adds the method an injection names (a name alone: any of that name) to its target. */
    static boolean graftedMethod(String want, List<String> targets, Map<String, java.util.Set<String>> grafted) {
        if (targets.size() != 1 || grafted == null) {
            return false;
        }
        String plain = want.startsWith("L") && want.contains(";") ? want.substring(want.indexOf(';') + 1) : want;
        int paren = plain.indexOf('(');
        String name = paren < 0 ? plain : plain.substring(0, paren);
        for (String m : grafted.getOrDefault(targets.getFirst(), java.util.Set.of())) {
            if (paren < 0 ? m.substring(0, m.indexOf('(')).equals(name) : m.equals(plain)) {
                return true;
            }
        }
        return false;
    }

    /** TAIL: the last return. The same as RGCT's returns when the method has one; checked against the game when it can be. */
    static Item tail(String what, String handler, String target, List<String> methods, Function<String, byte[]> game,
                     List<String> targets, String here) {
        if (game != null && targets.size() == 1 && game.apply(targets.getFirst()) != null) {
            ClassModel t = ClassFile.of().parse(game.apply(targets.getFirst()));
            long most = 0;
            boolean found = false;
            for (String want : methods) {
                int paren = want.indexOf('(');
                String name = paren < 0 ? want : want.substring(0, paren);
                String desc = paren < 0 ? null : want.substring(paren);
                for (MethodModel tm : t.methods()) {
                    if (tm.methodName().equalsString(name) && (desc == null || tm.methodType().equalsString(desc))) {
                        found = true;
                        most = Math.max(most, tm.code().map(c -> c.elementList().stream()
                                .filter(e -> e instanceof ReturnInstruction).count()).orElse(0L));
                    }
                }
            }
            if (found && most == 1) {
                return ok(what, handler, target, "interceptReturn (one return each)" + here);
            }
            if (found) {
                return new Item(what, handler, target, Verdict.CAVEAT, "interceptReturn: at all " + most
                        + " returns, where TAIL is the last one only" + here);
            }
        }
        return new Item(what, handler, target, Verdict.CAVEAT,
                "interceptReturn: at every return, where TAIL is the last one only (the same when there's one)" + here);
    }

    static Item ok(String what, String handler, String target, String rgct) {
        return new Item(what, handler, target, Verdict.OK, rgct);
    }

    static Item needs(String what, String handler, String target, String need) {
        return new Item(what, handler, target, Verdict.NEEDS, need);
    }

    // --- annotations ----------------------------------------------------------------------------------

    public static List<Annotation> annotations(Optional<RuntimeInvisibleAnnotationsAttribute> in, Optional<RuntimeVisibleAnnotationsAttribute> vis) {
        List<Annotation> out = new ArrayList<>();
        in.ifPresent(a -> out.addAll(a.annotations()));
        vis.ifPresent(a -> out.addAll(a.annotations()));
        return out;
    }

    public static Annotation find(List<Annotation> list, String desc) {
        for (Annotation a : list) {
            if (a.className().equalsString(desc)) {
                return a;
            }
        }
        return null;
    }

    public static boolean hasLocalParams(MethodModel m) {
        List<List<Annotation>> params = new ArrayList<>();
        m.findAttribute(Attributes.runtimeInvisibleParameterAnnotations()).ifPresent(a -> params.addAll(a.parameterAnnotations()));
        m.findAttribute(Attributes.runtimeVisibleParameterAnnotations()).ifPresent(a -> params.addAll(a.parameterAnnotations()));
        for (List<Annotation> p : params) {
            for (Annotation a : p) {
                if (a.className().stringValue().startsWith(EXTRAS + "sugar/Local")) {
                    return true;
                }
            }
        }
        return false;
    }

    public static AnnotationValue element(Annotation a, String name) {
        for (AnnotationElement e : a.elements()) {
            if (e.name().equalsString(name)) {
                return e.value();
            }
        }
        return null;
    }

    public static List<AnnotationValue> values(AnnotationValue v) {
        if (v == null) {
            return List.of();
        }
        return v instanceof AnnotationValue.OfArray arr ? arr.values() : List.of(v);
    }

    /** An @At's target, as {@link #target} reads it. */
    public static String atTarget(Annotation at) {
        return target(strings(element(at, "target")).stream().findFirst().orElse(""));
    }

    /**
     * A member's selector as Mixin's {@code MemberInfo.parse} reads it, said the one way the
     * translator reads: {@code Lowner;name(desc)}. Mixin takes the part before the descriptor's
     * {@code (} (or a field's {@code :}); when it has a dot, its owner is before the last one, in
     * slashes or in dots ({@code com/mojang/datafixers/util/Pair.of(...)}, {@code a.b.C.d(...)}).
     * Else it's left as it is ({@code Lowner;name(desc)}, or a name alone).
     */
    public static String target(String t) {
        String s = t.replaceAll("\\s", "");
        int paren = s.indexOf('(');
        int colon = s.indexOf(':');
        int end = paren > -1 ? paren : colon > -1 ? colon : s.length();
        String head = s.substring(0, end);
        int dot = head.lastIndexOf('.');
        if (dot <= 0 || head.contains(";")) {
            return t;
        }
        return "L" + head.substring(0, dot).replace('.', '/') + ";" + head.substring(dot + 1) + s.substring(end);
    }

    public static List<String> strings(AnnotationValue v) {
        List<String> out = new ArrayList<>();
        for (AnnotationValue x : values(v)) {
            if (x instanceof AnnotationValue.OfString s) {
                out.add(s.stringValue());
            }
        }
        return out;
    }

    public static int intValue(AnnotationValue v, int otherwise) {
        return v instanceof AnnotationValue.OfInt i ? i.intValue() : otherwise;
    }

    public static boolean boolValue(AnnotationValue v) {
        return v instanceof AnnotationValue.OfBoolean b && b.booleanValue();
    }

    public static String enumValue(AnnotationValue v) {
        return v instanceof AnnotationValue.OfEnum e ? e.constantName().stringValue() : "";
    }
}
