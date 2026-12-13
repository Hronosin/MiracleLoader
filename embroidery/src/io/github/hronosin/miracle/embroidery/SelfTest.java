package io.github.hronosin.miracle.embroidery;

import io.github.hronosin.miracle.embroidery.applique.Applique;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableMesh;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadAtlas;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.model.ModelHelper;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.resource.v1.reloader.ResourceReloaderKeys;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.PreparableReloadListener;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.MethodModel;
import java.lang.reflect.AccessFlag;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The parts of Embroidery that need no running game: events and their phases, the renderer's
 * quads, emitters and meshes, and its lists of
 * what Fabric API injects and opens. Run by test.sh with the game's classes on the class path:
 * {@code java -cp miracle-loader.jar:miracle-embroidery.jar:<26.3's> io.github.hronosin.miracle.embroidery.SelfTest}.
 * One line per check; exits 1 if any failed.
 */
final class SelfTest {

    private static int passed;
    private static int failed;

    private SelfTest() {
    }

    interface Ping {
        void ping(List<String> out);
    }

    private static Event<Ping> event(Identifier... phases) {
        return phases.length == 0
                ? EventFactory.createArrayBacked(Ping.class, all -> out -> {
                    for (Ping p : all) {
                        p.ping(out);
                    }
                })
                : EventFactory.createWithPhases(Ping.class, all -> out -> {
                    for (Ping p : all) {
                        p.ping(out);
                    }
                }, phases);
    }

    private static List<String> fire(Event<Ping> e) {
        List<String> out = new ArrayList<>();
        e.invoker().ping(out);
        return out;
    }

    public static void main(String[] args) throws IOException {
        Event<Ping> plain = event();
        check("an event with no listeners does nothing", fire(plain).isEmpty());
        plain.register(out -> out.add("a"));
        plain.register(out -> out.add("b"));
        check("listeners hear it in the order they came", fire(plain).equals(List.of("a", "b")));

        Identifier early = Identifier.fromNamespaceAndPath("test", "early");
        Identifier late = Identifier.fromNamespaceAndPath("test", "late");
        Event<Ping> phased = event(early, Event.DEFAULT_PHASE, late);
        phased.register(late, out -> out.add("late"));
        phased.register(out -> out.add("default"));
        phased.register(early, out -> out.add("early"));
        check("default phases go in the order given", fire(phased).equals(List.of("early", "default", "late")));

        Identifier last = Identifier.fromNamespaceAndPath("test", "last");
        phased.register(last, out -> out.add("last"));
        phased.addPhaseOrdering(late, last);
        Identifier first = Identifier.fromNamespaceAndPath("test", "first");
        phased.addPhaseOrdering(first, early);
        phased.register(first, out -> out.add("first"));
        check("phases ordered later fall in place", fire(phased).equals(List.of("first", "early", "default", "late", "last")));

        Event<Ping> cycle = event();
        Identifier x = Identifier.fromNamespaceAndPath("test", "x");
        Identifier y = Identifier.fromNamespaceAndPath("test", "y");
        cycle.addPhaseOrdering(x, y);
        cycle.addPhaseOrdering(y, x);
        cycle.register(x, out -> out.add("x"));
        cycle.register(y, out -> out.add("y"));
        cycle.register(out -> out.add("d"));
        List<String> heard = fire(cycle);
        check("a cycle of phases still has everyone heard", heard.size() == 3 && heard.containsAll(List.of("x", "y", "d")));
        check("a phase can't come before itself", throwsWith(() -> cycle.addPhaseOrdering(x, x), "can't come before itself"));

        // Embroidery's renderer (Applique): quads, as far as they go without a running game
        Renderer renderer = Renderer.get();
        check("the renderer is Embroidery's own (Applique) until a mod brings one", renderer instanceof Applique && Applique.ours());
        List<Direction> lit = new ArrayList<>();
        List<Direction> culled = new ArrayList<>();
        QuadEmitter emitter = renderer.quadEmitter(q -> {
            lit.add(q.lightFace());
            culled.add(q.cullFace());
        });
        for (Direction d : Direction.values()) {
            emitter.square(d, 0, 0, 1, 1, 0).emit();
        }
        check("a square on each face faces out of it (lit as that face)", lit.equals(List.of(Direction.values())));
        check("a square on a face is culled with it", culled.equals(List.of(Direction.values())));
        emitter.square(Direction.UP, 0.25f, 0.25f, 0.75f, 0.75f, 0.5f);
        check("a square in from the face isn't culled; it's where it was asked", emitter.cullFace() == null
                && emitter.y(0) == 0.5f && emitter.x(0) == 0.25f && emitter.z(0) == 0.25f && emitter.nominalFace() == Direction.UP);
        emitter.clear();
        check("a clear quad is white, unlit, untinted, of the block atlas", emitter.color(2) == -1 && emitter.lightmap(1) == 0
                && emitter.tintIndex() == -1 && emitter.atlas() == QuadAtlas.BLOCK && emitter.ambientOcclusion() == TriState.DEFAULT);
        emitter.square(Direction.NORTH, 0, 0, 1, 1, 0).translate(1, 2, 3).multiplyColor(0xFF808080);
        check("translate moves, multiplyColor darkens", emitter.x(0) == 2 && emitter.y(0) == 3 && emitter.z(0) == 3
                && emitter.color(0) == 0xFF808080);
        emitter.uvUnitSquare();
        check("uvUnitSquare goes round the corners as the game's quads do", emitter.u(0) == 0 && emitter.v(1) == 1
                && emitter.u(2) == 1 && emitter.v(3) == 0);
        boolean[] glowing = {true};
        QuadEmitter watched = renderer.quadEmitter(q -> glowing[0] &= q.emissive());
        watched.pushTransform(q -> q.nominalFace() != Direction.DOWN);
        watched.pushTransform(q -> {
            q.emissive(true);
            return true;
        });
        for (Direction d : Direction.values()) {
            watched.square(d, 0, 0, 1, 1, 0).emit();
        }
        check("transforms change each quad emitted", glowing[0]);
        int[] count = {0};
        QuadEmitter dropping = renderer.quadEmitter(q -> count[0]++);
        dropping.pushTransform(q -> q.nominalFace() != Direction.DOWN);
        for (Direction d : Direction.values()) {
            dropping.square(d, 0, 0, 1, 1, 0).emit();
        }
        dropping.popTransform();
        dropping.square(Direction.DOWN, 0, 0, 1, 1, 0).emit();
        check("a transform saying false drops the quad; popped, it's gone", count[0] == 6);
        MutableMesh mesh = renderer.mutableMesh();
        mesh.emitter().square(Direction.EAST, 0, 0, 1, 1, 0).color(0, 0xFF00FF00).emit();
        mesh.emitter().square(Direction.WEST, 0, 0, 1, 1, 0).emit();
        Mesh fixed = mesh.immutableCopy();
        mesh.clear();
        List<Direction> out = new ArrayList<>();
        fixed.outputTo(renderer.quadEmitter(q -> out.add(q.nominalFace())));
        List<Integer> colors = new ArrayList<>();
        fixed.forEach(q -> colors.add(q.color(0)));
        check("a mesh keeps copies of what was emitted into it, cleared or not", fixed.size() == 2 && mesh.size() == 0
                && out.equals(List.of(Direction.EAST, Direction.WEST)));
        check("a mesh's quads are read as they were made", colors.equals(List.of(0xFF00FF00, -1)));
        check("face indexes go both ways; 6 is no face", ModelHelper.toFaceIndex(null) == ModelHelper.NULL_FACE_ID
                && ModelHelper.faceFromIndex(ModelHelper.toFaceIndex(Direction.SOUTH)) == Direction.SOUTH
                && ModelHelper.faceFromIndex(6) == null);
        check("a second renderer can't be registered", throwsWith(() -> {
            Renderer.register(renderer);
            Renderer.register(renderer);
        }, "registered already"));

        // reload listeners in order: the game's as they are, mods' after them unless ordered otherwise
        Reloads loader = new Reloads();
        List<PreparableReloadListener> game = List.of(listener("game1"), listener("game2"));
        PreparableReloadListener a = listener("a");
        PreparableReloadListener b = listener("b");
        PreparableReloadListener leader = listener("leader");
        loader.registerReloadListener(Identifier.fromNamespaceAndPath("test", "a"), a);
        loader.registerReloadListener(Identifier.fromNamespaceAndPath("test", "b"), b);
        loader.registerReloadListener(Identifier.fromNamespaceAndPath("test", "leader"), leader);
        check("mods' listeners go after the game's, as registered", loader.order(game).equals(List.of(game.get(0), game.get(1), a, b, leader)));
        loader.addListenerOrdering(Identifier.fromNamespaceAndPath("test", "b"), Identifier.fromNamespaceAndPath("test", "a"));
        loader.addListenerOrdering(Identifier.fromNamespaceAndPath("test", "leader"), ResourceReloaderKeys.BEFORE_VANILLA);
        List<PreparableReloadListener> ordered = loader.order(new ArrayList<>(List.of(game.get(0), a, game.get(1))));
        check("orderings are kept: among mods', and before the game's", ordered.equals(List.of(leader, game.get(0), game.get(1), b, a)));
        loader.addListenerOrdering(Identifier.fromNamespaceAndPath("test", "a"), Identifier.fromNamespaceAndPath("test", "b"));
        check("orderings in a circle leave the mods' after the game's, as registered",
                loader.order(game).equals(List.of(game.get(0), game.get(1), a, b, leader)));

        // what Embroidery stands in for of Fabric API's injected interfaces: only what Fabric API has, as it has it
        String injects = resource(Injects.FILE);
        Set<String> members = new HashSet<>();
        Set<String> ifaces = new HashSet<>();
        for (String line : injects.lines().toList()) {
            String[] f = line.trim().split(" ");
            if (f[0].equals("member")) {
                members.add(f[1] + " " + f[2] + " " + f[3]);
            } else if (f[0].equals("inject")) {
                ifaces.add(f[2]);
            }
        }
        check("the injects list reads", ifaces.size() > 50 && members.size() > 100);
        List<String> strays = new ArrayList<>();
        int mine = 0;
        for (String iface : ifaces) {
            byte[] bytes = bytes(iface);
            if (bytes == null) {
                continue;
            }
            mine++;
            ClassModel cm = ClassFile.of().parse(bytes);
            for (MethodModel m : cm.methods()) {
                if (m.flags().has(AccessFlag.STATIC) || m.flags().has(AccessFlag.PRIVATE)) {
                    continue;
                }
                String key = iface + " " + m.methodName().stringValue() + " " + m.methodType().stringValue();
                if (!members.contains(key)) {
                    strays.add(key);
                }
            }
        }
        check("each injected interface stood in for has only Fabric API's methods" + (strays.isEmpty() ? "" : ": " + strays),
                mine > 0 && strays.isEmpty());
        boolean opens = resource("META-INF/embroidery/opens.txt").lines()
                .filter(l -> !l.isBlank() && !l.startsWith("#"))
                .allMatch(l -> l.matches("(accessible|extendable|mutable) (class \\S+|field \\S+ \\S+ \\S+|method \\S+ \\S+ \\S+)"));
        check("every line of the opens list reads", opens);

        System.out.println("Embroidery self-test: " + passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = SelfTest.class.getClassLoader().getResourceAsStream(name)) {
            if (in == null) {
                throw new IOException("no " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static byte[] bytes(String internal) throws IOException {
        try (InputStream in = SelfTest.class.getClassLoader().getResourceAsStream(internal + ".class")) {
            return in == null ? null : in.readAllBytes();
        }
    }

    private static boolean throwsWith(Runnable r, String part) {
        try {
            r.run();
            return false;
        } catch (RuntimeException e) {
            return String.valueOf(e.getMessage()).contains(part);
        }
    }

    /** A reload listener that does nothing; its class's name is {@code name}'s place in nothing. */
    private static PreparableReloadListener listener(String name) {
        return new PreparableReloadListener() {
            @Override
            public java.util.concurrent.CompletableFuture<Void> reload(PreparableReloadListener.SharedState state,
                    java.util.concurrent.Executor prepare, PreparableReloadListener.PreparationBarrier barrier,
                    java.util.concurrent.Executor apply) {
                return java.util.concurrent.CompletableFuture.completedFuture(null);
            }

            @Override
            public String toString() {
                return name;
            }
        };
    }

    private static void check(String what, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("ok    " + what);
        } else {
            failed++;
            System.out.println("FAIL  " + what);
        }
    }
}
