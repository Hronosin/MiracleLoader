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
import net.fabricmc.fabric.api.item.v1.BlockTransformerHelper;
import net.fabricmc.fabric.api.item.v1.DefaultItemComponentEvents;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.fabric.api.registry.OxidizableBlocksRegistry;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.PreparableReloadListener;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.reflect.AccessFlag;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The parts of Embroidery that need no running game: events and their phases, the renderer's
 * quads, emitters and meshes, and its lists of
 * what Fabric API injects and opens. Run by test.sh with the game's classes on the class path:
 * {@code java -cp miracle-loader.jar:miracle-embroidery.jar:<26.3's> io.github.hronosin.miracle.embroidery.SelfTest}.
 * Run from the repository: Fabric API's members it checks every stand-in against are in
 * {@value #REFERENCE}. One line per check; exits 1 if any failed.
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

        contents();
        lifecycle();
        behaviors();
        interaction();
        itemsBound();
        transactions();
        containerStorage();
        variants();
        vessels();
        lookups();
        wholeModules();
        fabricApi();
        witness();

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

    /** Fabric API 0.170.0's public members of the content registries Embroidery stands in for (javap'd). */
    private static final String FABRIC_CONTENT = """
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry static getDefaultInstance()Lnet/fabricmc/fabric/api/registry/FlammableBlockRegistry;
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry static getInstance(Lnet/minecraft/world/level/block/Block;)Lnet/fabricmc/fabric/api/registry/FlammableBlockRegistry;
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry add(Lnet/minecraft/world/level/block/Block;II)V
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry add(Lnet/minecraft/tags/TagKey;II)V
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry$Entry <init>(II)V
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry$Entry getIgniteOdds()I
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry$Entry getBurnOdds()I
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry$Entry equals(Ljava/lang/Object;)Z
                net/fabricmc/fabric/api/registry/FlammableBlockRegistry$Entry hashCode()I
                net/fabricmc/fabric/api/registry/OxidizableBlocksRegistry static registerNextStage(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/registry/OxidizableBlocksRegistry static registerWaxable(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/registry/OxidizableBlocksRegistry static registerWeatheringCopperBlocks(Lnet/minecraft/world/level/block/WeatheringCopperCollection;)V
                net/fabricmc/fabric/api/util/Block2ObjectMap get(Lnet/minecraft/world/level/block/Block;)Ljava/lang/Object;
                net/fabricmc/fabric/api/util/Block2ObjectMap add(Lnet/minecraft/world/level/block/Block;Ljava/lang/Object;)V
                net/fabricmc/fabric/api/util/Block2ObjectMap add(Lnet/minecraft/tags/TagKey;Ljava/lang/Object;)V
                net/fabricmc/fabric/api/util/Block2ObjectMap remove(Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/util/Block2ObjectMap remove(Lnet/minecraft/tags/TagKey;)V
                net/fabricmc/fabric/api/util/Block2ObjectMap clear(Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/util/Block2ObjectMap clear(Lnet/minecraft/tags/TagKey;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerAxe(Lnet/minecraft/core/component/BlockTransformer;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerHoe(Lnet/minecraft/core/component/BlockTransformer;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerShovel(Lnet/minecraft/core/component/BlockTransformer;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerAxe(Lnet/minecraft/core/component/BlockTransformer$BlockTransformData;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerHoe(Lnet/minecraft/core/component/BlockTransformer$BlockTransformData;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerShovel(Lnet/minecraft/core/component/BlockTransformer$BlockTransformData;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/levelgen/feature/stateproviders/BlockStateProvider;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/world/level/levelgen/blockpredicates/BlockPredicate;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening([Lnet/minecraft/world/level/block/Block;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerStripping(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerTilling(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerHelper static registerFlattening(Lnet/minecraft/tags/TagKey;Lnet/minecraft/world/level/block/Block;)V
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents field MODIFY Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyCallback modify(Lnet/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyContext;)V
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyConsumer modify(Lnet/minecraft/core/component/DataComponentMap$Builder;Lnet/minecraft/core/HolderLookup$Provider;Lnet/minecraft/world/item/Item;)V
                net/fabricmc/fabric/api/item/v1/BlockTransformerEvents field MODIFY Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/item/v1/BlockTransformerEvents <init>()V
                net/fabricmc/fabric/api/item/v1/BlockTransformerEvents$Modify modify(Lnet/minecraft/resources/ResourceKey;Ljava/util/List;Lnet/fabricmc/fabric/api/item/v1/ResourceSource;Lnet/minecraft/core/HolderGetter$Provider;)V
                net/fabricmc/fabric/api/item/v1/ResourceSource field VANILLA Lnet/fabricmc/fabric/api/item/v1/ResourceSource;
                net/fabricmc/fabric/api/item/v1/ResourceSource field MOD Lnet/fabricmc/fabric/api/item/v1/ResourceSource;
                net/fabricmc/fabric/api/item/v1/ResourceSource field DATA_PACK Lnet/fabricmc/fabric/api/item/v1/ResourceSource;
                net/fabricmc/fabric/api/item/v1/ResourceSource static values()[Lnet/fabricmc/fabric/api/item/v1/ResourceSource;
                net/fabricmc/fabric/api/item/v1/ResourceSource static valueOf(Ljava/lang/String;)Lnet/fabricmc/fabric/api/item/v1/ResourceSource;
                net/fabricmc/fabric/api/item/v1/ResourceSource isBuiltIn()Z
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyContext modify(Ljava/util/function/Predicate;Lnet/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyConsumer;)V
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyContext modify(Lnet/minecraft/world/item/Item;Lnet/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyConsumer;)V
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyContext modify(Ljava/util/Collection;Lnet/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyConsumer;)V
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyContext modify(Ljava/util/function/Predicate;Ljava/util/function/BiConsumer;)V
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyContext modify(Lnet/minecraft/world/item/Item;Ljava/util/function/Consumer;)V
                net/fabricmc/fabric/api/item/v1/DefaultItemComponentEvents$ModifyContext modify(Ljava/util/Collection;Ljava/util/function/BiConsumer;)V
            """;

    /** Fabric API 0.170.0's public members of the interaction events module, whole (javap'd). */
    private static final String FABRIC_INTERACTION = """
                net/fabricmc/fabric/api/block/BlockAttackInteractionAware onAttackInteraction(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/core/Direction;)Z
                net/fabricmc/fabric/api/entity/FakePlayer awardStat(Lnet/minecraft/stats/Stat;I)V
                net/fabricmc/fabric/api/entity/FakePlayer field DEFAULT_UUID Ljava/util/UUID;
                net/fabricmc/fabric/api/entity/FakePlayer getTeam()Lnet/minecraft/world/scores/PlayerTeam;
                net/fabricmc/fabric/api/entity/FakePlayer isInvulnerableTo(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;)Z
                net/fabricmc/fabric/api/entity/FakePlayer openHorseInventory(Lnet/minecraft/world/entity/animal/equine/AbstractHorse;Lnet/minecraft/world/Container;)V
                net/fabricmc/fabric/api/entity/FakePlayer openMenu(Lnet/minecraft/world/MenuProvider;)Ljava/util/OptionalInt;
                net/fabricmc/fabric/api/entity/FakePlayer openTextEdit(Lnet/minecraft/world/level/block/entity/SignBlockEntity;Lnet/minecraft/world/level/block/entity/SignTextSlot;)V
                net/fabricmc/fabric/api/entity/FakePlayer resetStat(Lnet/minecraft/stats/Stat;)V
                net/fabricmc/fabric/api/entity/FakePlayer startRiding(Lnet/minecraft/world/entity/Entity;ZZ)Z
                net/fabricmc/fabric/api/entity/FakePlayer startSleeping(Lnet/minecraft/core/BlockPos;)Z
                net/fabricmc/fabric/api/entity/FakePlayer static get(Lnet/minecraft/server/level/ServerLevel;)Lnet/fabricmc/fabric/api/entity/FakePlayer;
                net/fabricmc/fabric/api/entity/FakePlayer static get(Lnet/minecraft/server/level/ServerLevel;Lcom/mojang/authlib/GameProfile;)Lnet/fabricmc/fabric/api/entity/FakePlayer;
                net/fabricmc/fabric/api/entity/FakePlayer tick()V
                net/fabricmc/fabric/api/entity/FakePlayer updateOptions(Lnet/minecraft/server/level/ClientInformation;)V
                net/fabricmc/fabric/api/entity/FakePlayer$FakePlayerKey equals(Ljava/lang/Object;)Z
                net/fabricmc/fabric/api/entity/FakePlayer$FakePlayerKey hashCode()I
                net/fabricmc/fabric/api/entity/FakePlayer$FakePlayerKey level()Lnet/minecraft/server/level/ServerLevel;
                net/fabricmc/fabric/api/entity/FakePlayer$FakePlayerKey profile()Lcom/mojang/authlib/GameProfile;
                net/fabricmc/fabric/api/entity/FakePlayer$FakePlayerKey toString()Ljava/lang/String;
                net/fabricmc/fabric/api/event/client/player/ClientHotbarScrollEvents field AFTER Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/client/player/ClientHotbarScrollEvents field ALLOW Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/client/player/ClientHotbarScrollEvents field BEFORE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/client/player/ClientHotbarScrollEvents$After afterScroll(Lnet/minecraft/world/entity/player/Inventory;IIDD)V
                net/fabricmc/fabric/api/event/client/player/ClientHotbarScrollEvents$Allow allowScroll(Lnet/minecraft/world/entity/player/Inventory;IIDD)Z
                net/fabricmc/fabric/api/event/client/player/ClientHotbarScrollEvents$Before beforeScroll(Lnet/minecraft/world/entity/player/Inventory;IIDD)V
                net/fabricmc/fabric/api/event/client/player/ClientPlayerBlockBreakEvents field AFTER Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/client/player/ClientPlayerBlockBreakEvents$After afterBlockBreak(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/client/player/LocalPlayer;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V
                net/fabricmc/fabric/api/event/client/player/ClientPreAttackCallback field EVENT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/client/player/ClientPreAttackCallback onClientPlayerPreAttack(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/player/LocalPlayer;I)Z
                net/fabricmc/fabric/api/event/player/AttackBlockCallback field EVENT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/AttackBlockCallback interact(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Lnet/minecraft/world/InteractionResult;
                net/fabricmc/fabric/api/event/player/AttackEntityCallback field EVENT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/AttackEntityCallback interact(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/EntityHitResult;)Lnet/minecraft/world/InteractionResult;
                net/fabricmc/fabric/api/event/player/BlockEvents field USE_ITEM_ON Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/BlockEvents field USE_WITHOUT_ITEM Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/BlockEvents$UseItemOnCallback useItemOn(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;
                net/fabricmc/fabric/api/event/player/BlockEvents$UseWithoutItemCallback useWithoutItem(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;
                net/fabricmc/fabric/api/event/player/ItemEvents field USE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/ItemEvents field USE_ON Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/ItemEvents$UseCallback use(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;
                net/fabricmc/fabric/api/event/player/ItemEvents$UseOnCallback useOn(Lnet/minecraft/world/item/context/UseOnContext;)Lnet/minecraft/world/InteractionResult;
                net/fabricmc/fabric/api/event/player/PlayerBlockBreakEvents field AFTER Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/PlayerBlockBreakEvents field BEFORE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/PlayerBlockBreakEvents field CANCELED Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/PlayerBlockBreakEvents$After afterBlockBreak(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)V
                net/fabricmc/fabric/api/event/player/PlayerBlockBreakEvents$Before beforeBlockBreak(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)Z
                net/fabricmc/fabric/api/event/player/PlayerBlockBreakEvents$Canceled onBlockBreakCanceled(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)V
                net/fabricmc/fabric/api/event/player/PlayerPickItemEvents field BLOCK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/PlayerPickItemEvents field ENTITY Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/PlayerPickItemEvents$PickItemFromBlock onPickItemFromBlock(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/item/ItemStack;
                net/fabricmc/fabric/api/event/player/PlayerPickItemEvents$PickItemFromEntity onPickItemFromEntity(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/Entity;Z)Lnet/minecraft/world/item/ItemStack;
                net/fabricmc/fabric/api/event/player/UseBlockCallback field EVENT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/UseBlockCallback interact(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;
                net/fabricmc/fabric/api/event/player/UseEntityCallback field EVENT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/UseEntityCallback interact(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/EntityHitResult;)Lnet/minecraft/world/InteractionResult;
                net/fabricmc/fabric/api/event/player/UseItemCallback field EVENT Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/player/UseItemCallback interact(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/world/InteractionResult;
            """;

    /** Fabric API 0.170.0's public members of Event and EventFactory, its behaviors and exception handlings (javap'd). */
    private static final String FABRIC_EVENT_BASE = """
                net/fabricmc/fabric/api/event/Event <init>()V
                net/fabricmc/fabric/api/event/Event addPhaseOrdering(Lnet/minecraft/resources/Identifier;Lnet/minecraft/resources/Identifier;)V
                net/fabricmc/fabric/api/event/Event field DEFAULT_PHASE Lnet/minecraft/resources/Identifier;
                net/fabricmc/fabric/api/event/Event invoker()Ljava/lang/Object;
                net/fabricmc/fabric/api/event/Event register(Ljava/lang/Object;)V
                net/fabricmc/fabric/api/event/Event register(Lnet/minecraft/resources/Identifier;Ljava/lang/Object;)V
                net/fabricmc/fabric/api/event/EventFactory static create(Ljava/lang/Class;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/EventFactory static create(Ljava/lang/Class;Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/EventFactory static create(Ljava/lang/Class;Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/EventFactory static createArrayBacked(Ljava/lang/Class;Ljava/lang/Object;Ljava/util/function/Function;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/EventFactory static createArrayBacked(Ljava/lang/Class;Ljava/util/function/Function;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/EventFactory static createWithPhases(Ljava/lang/Class;Ljava/util/function/Function;[Lnet/minecraft/resources/Identifier;)Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/EventFactory static getHandlerName(Ljava/lang/Object;)Ljava/lang/String;
                net/fabricmc/fabric/api/event/EventFactory static invalidate()V
                net/fabricmc/fabric/api/event/EventFactory static invoker(Ljava/lang/Class;Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invoker(Ljava/lang/Class;Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;D)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;DLnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;F)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;FLnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;I)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;ILnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;J)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;JLnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;Ljava/lang/Object;)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static invokerUntil(Ljava/lang/Class;Ljava/lang/Object;Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;)Ljava/util/function/Function;
                net/fabricmc/fabric/api/event/EventFactory static isProfilingEnabled()Z
                net/fabricmc/fabric/api/event/EventFactory$Behavior field ALL_TRUE Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$Behavior field ANY_TRUE Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$Behavior field CHAIN Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$Behavior field FIRST_NON_NULL Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$Behavior field INVOKE_ALL Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$Behavior field STOP_ON_FALSE Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$Behavior field STOP_ON_TRUE Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$Behavior static valueOf(Ljava/lang/String;)Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$Behavior static values()[Lnet/fabricmc/fabric/api/event/EventFactory$Behavior;
                net/fabricmc/fabric/api/event/EventFactory$ExceptionHandling field ADD_SUPPRESSED Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;
                net/fabricmc/fabric/api/event/EventFactory$ExceptionHandling field PROPAGATE Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;
                net/fabricmc/fabric/api/event/EventFactory$ExceptionHandling field SUPPRESS Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;
                net/fabricmc/fabric/api/event/EventFactory$ExceptionHandling field SUPPRESS_AND_LOG Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;
                net/fabricmc/fabric/api/event/EventFactory$ExceptionHandling static valueOf(Ljava/lang/String;)Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;
                net/fabricmc/fabric/api/event/EventFactory$ExceptionHandling static values()[Lnet/fabricmc/fabric/api/event/EventFactory$ExceptionHandling;
            """;

    /** Fabric API 0.170.0's public members of the lifecycle events Embroidery stands in for whole (javap'd). */
    private static final String FABRIC_LIFECYCLE = """
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientBlockEntityEvents field BLOCK_ENTITY_LOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientBlockEntityEvents field BLOCK_ENTITY_UNLOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientBlockEntityEvents$Load onLoad(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/client/multiplayer/ClientLevel;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientBlockEntityEvents$Unload onUnload(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/client/multiplayer/ClientLevel;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientChunkEvents field CHUNK_LOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientChunkEvents field CHUNK_UNLOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientChunkEvents$Load onChunkLoad(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/world/level/chunk/LevelChunk;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientChunkEvents$Unload onChunkUnload(Lnet/minecraft/client/multiplayer/ClientLevel;Lnet/minecraft/world/level/chunk/LevelChunk;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientEntityEvents field ENTITY_LOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientEntityEvents field ENTITY_UNLOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientEntityEvents$Load onLoad(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/multiplayer/ClientLevel;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientEntityEvents$Unload onUnload(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/multiplayer/ClientLevel;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientLevelEvents field AFTER_CLIENT_LEVEL_CHANGE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientLevelEvents$AfterClientLevelChange afterLevelChange(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/multiplayer/ClientLevel;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientLifecycleEvents field CLIENT_STARTED Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientLifecycleEvents field CLIENT_STOPPING Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientLifecycleEvents$ClientStarted onClientStarted(Lnet/minecraft/client/Minecraft;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientLifecycleEvents$ClientStopping onClientStopping(Lnet/minecraft/client/Minecraft;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents field END_CLIENT_TICK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents field END_LEVEL_TICK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents field START_CLIENT_TICK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents field START_LEVEL_TICK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents$EndLevelTick onEndTick(Lnet/minecraft/client/multiplayer/ClientLevel;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents$EndTick onEndTick(Lnet/minecraft/client/Minecraft;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents$StartLevelTick onStartTick(Lnet/minecraft/client/multiplayer/ClientLevel;)V
                net/fabricmc/fabric/api/client/event/lifecycle/v1/ClientTickEvents$StartTick onStartTick(Lnet/minecraft/client/Minecraft;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/CommonLifecycleEvents field TAGS_LOADED Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/CommonLifecycleEvents$TagsLoaded onTagsLoaded(Lnet/minecraft/core/RegistryAccess;Z)V
                net/fabricmc/fabric/api/event/lifecycle/v1/EntityLoadData isLoadedFromDisk()Z
                net/fabricmc/fabric/api/event/lifecycle/v1/EntityLoadData spawnReason()Lnet/minecraft/world/entity/EntitySpawnReason;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerBlockEntityEvents field BLOCK_ENTITY_LOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerBlockEntityEvents field BLOCK_ENTITY_UNLOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerBlockEntityEvents$Load onLoad(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/server/level/ServerLevel;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerBlockEntityEvents$Unload onUnload(Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/server/level/ServerLevel;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerChunkEvents field CHUNK_GENERATE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerChunkEvents field CHUNK_LOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerChunkEvents field CHUNK_UNLOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerChunkEvents field FULL_CHUNK_STATUS_CHANGE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerChunkEvents$FullChunkStatusChange onFullChunkStatusChange(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/server/level/FullChunkStatus;Lnet/minecraft/server/level/FullChunkStatus;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerChunkEvents$Generate onChunkGenerate(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/LevelChunk;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerChunkEvents$Load onChunkLoad(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/LevelChunk;Z)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerChunkEvents$Unload onChunkUnload(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/LevelChunk;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerEntityEvents field ALLOW_LOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerEntityEvents field ENTITY_LOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerEntityEvents field ENTITY_UNLOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerEntityEvents field EQUIPMENT_CHANGE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerEntityEvents$AllowLoad onAllowLoad(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/EntitySpawnReason;Z)Z
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerEntityEvents$EquipmentChange onChange(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemStack;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerEntityEvents$Load onLoad(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/server/level/ServerLevel;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerEntityEvents$Unload onUnload(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/server/level/ServerLevel;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLevelEvents field LOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLevelEvents field UNLOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLevelEvents$Load onLevelLoad(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/server/level/ServerLevel;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLevelEvents$Unload onLevelUnload(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/server/level/ServerLevel;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field AFTER_SAVE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field BEFORE_SAVE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field END_DATA_PACK_RELOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field SERVER_STARTED Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field SERVER_STARTING Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field SERVER_STOPPED Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field SERVER_STOPPING Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field START_DATA_PACK_RELOAD Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents field SYNC_DATA_PACK_CONTENTS Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$AfterSave onAfterSave(Lnet/minecraft/server/MinecraftServer;ZZ)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$BeforeSave onBeforeSave(Lnet/minecraft/server/MinecraftServer;ZZ)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$EndDataPackReload endDataPackReload(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/server/packs/resources/CloseableResourceManager;Z)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$ServerStarted onServerStarted(Lnet/minecraft/server/MinecraftServer;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$ServerStarting onServerStarting(Lnet/minecraft/server/MinecraftServer;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$ServerStopped onServerStopped(Lnet/minecraft/server/MinecraftServer;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$ServerStopping onServerStopping(Lnet/minecraft/server/MinecraftServer;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$StartDataPackReload startDataPackReload(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/server/packs/resources/CloseableResourceManager;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents$SyncDataPackContents onSyncDataPackContents(Lnet/minecraft/server/level/ServerPlayer;Z)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents field END_LEVEL_TICK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents field END_SERVER_TICK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents field START_LEVEL_TICK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents field START_SERVER_TICK Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents$EndLevelTick onEndTick(Lnet/minecraft/server/level/ServerLevel;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents$EndTick onEndTick(Lnet/minecraft/server/MinecraftServer;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents$StartLevelTick onStartTick(Lnet/minecraft/server/level/ServerLevel;)V
                net/fabricmc/fabric/api/event/lifecycle/v1/ServerTickEvents$StartTick onStartTick(Lnet/minecraft/server/MinecraftServer;)V
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents field COPY_FROM Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents field AFTER_RESPAWN Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents field JOIN Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents field LEAVE Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents field ALLOW_DEATH Lnet/fabricmc/fabric/api/event/Event;
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents$AfterRespawn afterRespawn(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/server/level/ServerPlayer;Z)V
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents$AllowDeath allowDeath(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/damagesource/DamageSource;F)Z
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents$CopyFrom copyFromPlayer(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/server/level/ServerPlayer;Z)V
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents$Join onJoin(Lnet/minecraft/server/level/ServerPlayer;)V
                net/fabricmc/fabric/api/entity/event/v1/ServerPlayerEvents$Leave onLeave(Lnet/minecraft/server/level/ServerPlayer;)V
            """;

    private static BlockState wetFarmland() {
        return Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmlandBlock.MOISTURE, 7);
    }

    /** Public members of a class of ours, as Fabric's list writes them. */
    private static List<String> publicMembers(String internal) throws IOException {
        List<String> out = new ArrayList<>();
        ClassModel cm = ClassFile.of().parse(bytes(internal));
        for (MethodModel m : cm.methods()) {
            if (m.flags().has(AccessFlag.PUBLIC) && !m.flags().has(AccessFlag.SYNTHETIC) && !m.flags().has(AccessFlag.BRIDGE)) {
                out.add(internal + " " + (m.flags().has(AccessFlag.STATIC) ? "static " : "") + m.methodName().stringValue()
                        + m.methodType().stringValue());
            }
        }
        for (FieldModel f : cm.fields()) {
            if (f.flags().has(AccessFlag.PUBLIC)) {
                out.add(internal + " field " + f.fieldName().stringValue() + " " + f.fieldType().stringValue());
            }
        }
        return out;
    }

    /** Our public members of {@code list}'s classes against it: none invented, none missing, {@code n} in all. */
    private static void conformance(String what, String list, int n) throws IOException {
        java.util.Set<String> fabric = new java.util.HashSet<>(list.strip().lines().map(String::strip).toList());
        java.util.Set<String> classes = new java.util.TreeSet<>();
        fabric.forEach(m -> classes.add(m.substring(0, m.indexOf(' '))));
        java.util.Set<String> ours = new java.util.HashSet<>();
        List<String> invented = new ArrayList<>();
        for (String c : classes) {
            for (String m : publicMembers(c)) {
                ours.add(m);
                if (!fabric.contains(m)) {
                    invented.add(m);
                }
            }
        }
        check(what + ": every public member is Fabric API's own, signature and all" + (invented.isEmpty() ? "" : ": " + invented),
                ours.size() > 30 && invented.isEmpty());
        List<String> missing = fabric.stream().filter(m -> !ours.contains(m)).sorted().toList();
        check(what + ": all of Fabric's is here" + (missing.isEmpty() ? "" : ": " + missing), missing.isEmpty());
        check(what + ": nothing more, nothing less (" + fabric.size() + " members)", ours.equals(fabric) && fabric.size() == n);
    }

    /** Fabric API's members, per module, of every module Embroidery stands in for (written by the bench's apireference.py). */
    private static final String REFERENCE = "test-fixtures/fabric-api-members.txt";

    /** The modules Embroidery stands in for whole: each of their members is here. */
    private static final Set<String> WHOLE = Set.of("fabric-lifecycle-events-v1", "fabric-events-interaction-v0",
            "fabric-api-lookup-api-v1", "fabric-transfer-api-v1");

    /** Public classes, or members, of ours under Fabric's api packages that Fabric API doesn't have, and why. */
    private static final Map<String, String> NOT_FABRICS = Map.of(
            "net/fabricmc/fabric/api/client/renderer/v1/model/MeshQuadCollection getQuads(Lnet/minecraft/core/Direction;)Ljava/util/List;",
            "the game's QuadCollection's, overridden: Fabric's gives the game empty lists (its quads go only through the mesh),"
                    + " ours bakes the mesh's quads for whoever asks the game's way",
            "net/fabricmc/fabric/api/client/renderer/v1/model/MeshQuadCollection getAll()Ljava/util/List;",
            "the same");

    /**
     * Every public class of ours under {@code net/fabricmc/fabric/api/}, as the jar has it for the
     * game Fabric API's reference is for (that version's baked variant, if there is one): each is
     * Fabric API's, and each public or protected member of it is too, with its descriptor and
     * static or not. Then how much of each module is here.
     */
    private static void fabricApi() throws IOException {
        java.nio.file.Path ref = java.nio.file.Path.of(System.getProperty("embroidery.reference", REFERENCE));
        if (!java.nio.file.Files.isRegularFile(ref)) {
            check("Fabric API's reference is at " + ref.toAbsolutePath() + " (run from the repository, or -Dembroidery.reference=...)", false);
            return;
        }
        Map<String, String> moduleOf = new java.util.HashMap<>();
        Map<String, List<String>> modules = new java.util.TreeMap<>();
        Set<String> fabric = new HashSet<>();
        Set<String> fabricClasses = new HashSet<>();
        String version = null;
        String module = null;
        for (String l : java.nio.file.Files.readAllLines(ref)) {
            if (l.startsWith("#") || l.isBlank()) {
                continue;
            }
            if (l.startsWith("== ")) {
                module = l.split(" ")[1];
                version = l.substring(l.indexOf("(Fabric API ") + 12, l.length() - 1);
                modules.put(module, new ArrayList<>());
                continue;
            }
            String c = l.substring(0, l.indexOf(' '));
            moduleOf.put(c, module);
            if (l.endsWith(" class")) {
                fabricClasses.add(c);
            } else {
                fabric.add(l);
                modules.get(module).add(l);
            }
        }
        check("Fabric API " + version + "'s reference read: " + modules.size() + " modules, " + fabricClasses.size()
                + " classes, " + fabric.size() + " members", version != null && !fabric.isEmpty());

        // ours, from the jar this class came from: the variant baked for Fabric API's game, if any
        java.nio.file.Path jar;
        try {
            jar = java.nio.file.Path.of(SelfTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (java.net.URISyntaxException e) {
            throw new IOException(e);
        }
        String game = version.substring(version.indexOf('+') + 1);
        String api = "net/fabricmc/fabric/api/";
        Map<String, byte[]> classes = new java.util.TreeMap<>();
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(jar.toFile())) {
            for (String prefix : List.of("META-INF/miracle/baked/" + game + "/", "")) {
                for (var e : java.util.Collections.list(z.entries())) {
                    String n = e.getName();
                    if (n.startsWith(prefix + api) && n.endsWith(".class") && !n.endsWith("package-info.class")) {
                        try (InputStream in = z.getInputStream(e)) {
                            classes.put(n.substring(prefix.length(), n.length() - 6), in.readAllBytes());
                        }
                    }
                }
                if (!classes.isEmpty()) {
                    break;
                }
            }
        }
        Set<String> ours = new HashSet<>();
        List<String> foreign = new ArrayList<>();
        List<String> invented = new ArrayList<>();
        int publicClasses = 0;
        for (var e : classes.entrySet()) {
            ClassModel cm = ClassFile.of().parse(e.getValue());
            if (!cm.flags().has(AccessFlag.PUBLIC)) {
                continue;
            }
            publicClasses++;
            String c = e.getKey();
            if (!fabricClasses.contains(c)) {
                if (!NOT_FABRICS.containsKey(c)) {
                    foreign.add(c);
                }
                continue;
            }
            for (String m : visibleMembers(c, cm)) {
                ours.add(m);
                if (!fabric.contains(m) && !NOT_FABRICS.containsKey(m)) {
                    invented.add(m);
                }
            }
        }
        check("every public class of ours under " + api + " is Fabric API's (" + publicClasses + " classes, "
                + NOT_FABRICS.size() + " classes or members known otherwise)" + (foreign.isEmpty() ? "" : ": not Fabric's: " + foreign),
                publicClasses > 100 && foreign.isEmpty());
        for (String m : invented) {
            String c = m.substring(0, m.indexOf(' '));
            String rest = m.substring(c.length() + 1).replaceFirst("^(protected )?(static )?", "");
            String member = rest.startsWith("field ") ? rest.split(" ")[1] : rest.substring(0, rest.indexOf('('));
            List<String> theirs = fabric.stream().filter(f -> f.startsWith(c + " ")
                    && (f.contains(" " + member + "(") || f.contains(" field " + member + " "))).sorted().toList();
            check("not Fabric API's: " + m + (theirs.isEmpty() ? " (Fabric has no member so named)" : " (Fabric's: " + theirs + ")"), false);
        }
        check("every public or protected member of theirs is Fabric API's own, signature and all (" + ours.size() + " members)",
                ours.size() > 500 && invented.isEmpty());
        for (var e : modules.entrySet()) {
            long here = e.getValue().stream().filter(ours::contains).count();
            int all = e.getValue().size();
            if (WHOLE.contains(e.getKey())) {
                check("Fabric API " + version + ", " + e.getKey() + ": whole (" + all + " members)", here == all);
            } else {
                check("Fabric API " + version + ", " + e.getKey() + ": " + here + " of " + all + " members", here > 0);
            }
        }
    }

    /** Public and protected members of a class of ours, as Fabric API's reference writes them. */
    private static List<String> visibleMembers(String internal, ClassModel cm) {
        List<String> out = new ArrayList<>();
        for (MethodModel m : cm.methods()) {
            String access = m.flags().has(AccessFlag.PUBLIC) ? "" : m.flags().has(AccessFlag.PROTECTED) ? "protected " : null;
            // a bridge is the compiler's, but it's there for mods to call, and Fabric API's reference has them
            boolean bridge = m.flags().has(AccessFlag.BRIDGE);
            if (access != null && (bridge || !m.flags().has(AccessFlag.SYNTHETIC))
                    && !m.methodName().equalsString("<clinit>")) {
                out.add(internal + " " + access + (m.flags().has(AccessFlag.STATIC) ? "static " : "") + m.methodName().stringValue()
                        + m.methodType().stringValue());
            }
        }
        for (FieldModel f : cm.fields()) {
            String access = f.flags().has(AccessFlag.PUBLIC) ? "" : f.flags().has(AccessFlag.PROTECTED) ? "protected " : null;
            if (access != null && !f.flags().has(AccessFlag.SYNTHETIC)) {
                out.add(internal + " " + access + (f.flags().has(AccessFlag.STATIC) ? "static " : "") + "field "
                        + f.fieldName().stringValue() + " " + f.fieldType().stringValue());
            }
        }
        return out;
    }

    /** An object that, like an entity before it's given an id, can't say its hashCode, and equals anything. */
    private static Object noId() {
        return new Object() {
            @Override
            public int hashCode() {
                throw new IllegalStateException("Tried to access entity ID before ID assignment");
            }

            @Override
            public boolean equals(Object o) {
                return true;
            }
        };
    }

    /**
     * The lifecycle events: their shapes (Fabric's whole lifecycle module, every class of it, as its
     * jar lists them, and its player events), and what can be asked of them without a game running.
     */
    private static void lifecycle() throws IOException {
        conformance("lifecycle events", FABRIC_LIFECYCLE, 90);
        List<String> heard = new ArrayList<>();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ALLOW_LOAD.register((e, l, r, d) -> {
            heard.add("no");
            return false;
        });
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ALLOW_LOAD.register((e, l, r, d) -> {
            heard.add("asked anyway");
            return true;
        });
        boolean let = net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ALLOW_LOAD.invoker().onAllowLoad(null, null, null, true);
        check("ALLOW_LOAD: the first no keeps the entity out, and nobody after is asked", !let && heard.equals(List.of("no")));
        heard.clear();
        net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.ALLOW_DEATH.register((pl, src, amount) -> {
            heard.add("yes " + amount);
            return true;
        });
        boolean dies = net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.ALLOW_DEATH.invoker().allowDeath(null, null, 3f);
        check("ALLOW_DEATH: every yes, and the player dies", dies && heard.equals(List.of("yes 3.0")));
        heard.clear();
        check("ALLOW_DEATH: anything but a player dies as the game says, nobody asked",
                Selvage.dying("not a player", true, null, 1f) && !Selvage.dying("not a player", false, null, 1f) && heard.isEmpty());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((b, l) -> heard.add("server unload"));
        Selvage.blockEntityGone(null, new net.minecraft.nbt.CompoundTag());
        check("BLOCK_ENTITY_UNLOAD: a pending tag taken out of a chunk is no block entity, and says nothing", heard.isEmpty());
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents.CHUNK_UNLOAD.register((l, c) -> heard.add("unload"));
        Selvage.chunkUnloaded(null);
        check("CHUNK_UNLOAD: an empty slot let go of says nothing", heard.isEmpty());
        Selvage.Weak<Object, String> weak = new Selvage.Weak<>();
        Object a = noId();
        Object b = noId();
        weak.put(a, "a");
        weak.put(b, "b");
        weak.put(a, "a again");
        check("EntityLoadData: what's kept of an entity goes by the object itself, never its hashCode (an entity's id, not yet given as it's made)",
                "a again".equals(weak.get(a)) && "b".equals(weak.get(b)) && weak.get(noId()) == null && weak.size() == 2);
        weak.remove(a);
        check("a chunk holder's status forgotten goes by the object itself, the other kept", weak.get(a) == null && "b".equals(weak.get(b)) && weak.size() == 1);
        check("EntityLoadData: an entity nobody saw made has no reason and didn't come from disk",
                Selvage.spawnReason(new Object()) == null && !Selvage.isLoadedFromDisk(new Object()));
    }

    /** Fabric API's content registries, as far as they go without a running game: its classes bootstrapped. */
    private static void contents() throws IOException {
        conformance("content registries", FABRIC_CONTENT, 79);

        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        FlammableBlockRegistry fire = FlammableBlockRegistry.getDefaultInstance();
        check("flammable: a block no mod spoke of has the game's odds (planks 5/20, leaves 30/60, TNT 15/100, stone none)",
                fire.get(Blocks.OAK_PLANKS).equals(new FlammableBlockRegistry.Entry(5, 20))
                        && fire.get(Blocks.OAK_LEAVES).equals(new FlammableBlockRegistry.Entry(30, 60))
                        && fire.get(Blocks.TNT).equals(new FlammableBlockRegistry.Entry(15, 100))
                        && fire.get(Blocks.STONE).equals(new FlammableBlockRegistry.Entry(0, 0)));
        FlammableBlockRegistry.Entry e = new FlammableBlockRegistry.Entry(5, 20);
        check("flammable: an entry is ignite odds, then burn odds, as Fabric's", e.getIgniteOdds() == 5 && e.getBurnOdds() == 20);
        check("flammable: entries are values", e.equals(new FlammableBlockRegistry.Entry(5, 20)) && e.hashCode() == new FlammableBlockRegistry.Entry(5, 20).hashCode()
                && !e.equals(new FlammableBlockRegistry.Entry(20, 5)) && !e.equals(null) && !e.equals("5/20"));
        check("flammable: every fire block reads one book", FlammableBlockRegistry.getInstance(Blocks.FIRE) == fire);
        check("flammable: soul fire isn't a fire block, as in Fabric", throwsWith(() -> FlammableBlockRegistry.getInstance(Blocks.SOUL_FIRE), "not a fire block"));
        check("flammable: nor is stone", throwsWith(() -> FlammableBlockRegistry.getInstance(Blocks.STONE), "not a fire block"));
        check("flammable: null is refused by name", throwsWith(() -> fire.get(null), "get(null)")
                && throwsWith(() -> fire.add((Block) null, e), "add(null") && throwsWith(() -> fire.add(Blocks.STONE, (FlammableBlockRegistry.Entry) null), ", null)")
                && throwsWith(() -> fire.remove((Block) null), "remove(null)") && throwsWith(() -> fire.clear((Block) null), "clear(null)"));
        net.minecraft.tags.TagKey<Block> logs = net.minecraft.tags.BlockTags.LOGS;
        check("flammable: a null tag is refused by name, as a null block",
                throwsWith(() -> fire.add((net.minecraft.tags.TagKey<Block>) null, e), "add(null") && throwsWith(() -> fire.add(logs, (FlammableBlockRegistry.Entry) null), ", null)")
                        && throwsWith(() -> fire.remove((net.minecraft.tags.TagKey<Block>) null), "remove(null)")
                        && throwsWith(() -> fire.clear((net.minecraft.tags.TagKey<Block>) null), "clear(null)"));
        check("flammable: a tag's word with no mods discovered is refused, saying so", throwsWith(() -> fire.add(logs, 5, 5), "hasn't discovered mods yet"));
        check("tools: a null tag, or into a null block or a wet state, is refused before anyone is asked",
                throwsWith(() -> BlockTransformerHelper.registerStripping((net.minecraft.tags.TagKey<Block>) null, Blocks.STONE), "registerStripping(null")
                        && throwsWith(() -> BlockTransformerHelper.registerTilling(logs, (Block) null), "a null block")
                        && throwsWith(() -> BlockTransformerHelper.registerFlattening(logs, wetFarmland()), "isn't"));
        check("flammable: a word with no mods discovered is refused, saying so", throwsWith(() -> fire.add(Blocks.STONE, 5, 5), "hasn't discovered mods yet"));
        check("flammable: nothing outside a mod was written", fire.get(Blocks.STONE).equals(new FlammableBlockRegistry.Entry(0, 0)));

        BlockState farmland = Blocks.FARMLAND.defaultBlockState();
        check("tools: a block's default state names the block", Sampler.byDefault("X", farmland) == Blocks.FARMLAND);
        BlockState wet = farmland.setValue(net.minecraft.world.level.block.FarmlandBlock.MOISTURE, 7);
        check("tools: a state that isn't the default is refused, naming the call and the state",
                throwsWith(() -> BlockTransformerHelper.registerTilling(Blocks.DIRT, wet), "BlockTransformerHelper.registerTilling(..., Block{minecraft:farmland}[moisture=7])"));
        check("tools: the same for stripping and flattening", throwsWith(() -> BlockTransformerHelper.registerStripping(Blocks.OAK_LOG, Blocks.STRIPPED_OAK_LOG.defaultBlockState()
                .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, net.minecraft.core.Direction.Axis.X)), "isn't")
                && throwsWith(() -> BlockTransformerHelper.registerFlattening(new Block[]{Blocks.DIRT}, wet), "registerFlattening"));
        check("tools: no blocks, or a null one, is refused before anyone is asked",
                throwsWith(() -> BlockTransformerHelper.registerStripping(new Block[0], Blocks.STONE), "no blocks")
                        && throwsWith(() -> BlockTransformerHelper.registerTilling(new Block[]{Blocks.DIRT, null}, Blocks.FARMLAND), "a null block")
                        && throwsWith(() -> BlockTransformerHelper.registerFlattening(Blocks.DIRT, (Block) null), "a null block")
                        && throwsWith(() -> BlockTransformerHelper.registerStripping((Block) null, Blocks.STONE), "a null block"));
        check("tools: a good call with no mods discovered is refused, saying so",
                throwsWith(() -> BlockTransformerHelper.registerTilling(Blocks.DIRT, farmland), "hasn't discovered mods yet")
                        && throwsWith(() -> OxidizableBlocksRegistry.registerWaxable(Blocks.IRON_BLOCK, Blocks.GOLD_BLOCK), "hasn't discovered mods yet"));
        // 0.9: Fabric's own transforms, made as Fabric makes them
        var predicate = net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.matchesBlocks(Blocks.GRAVEL);
        var provider = net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider.of(Blocks.MOSS_BLOCK);
        var stripping = Sampler.stripping("X", predicate, provider);
        var tilling = Sampler.tilling("X", predicate, provider);
        var flattening = Sampler.flattening("X", predicate, provider);
        // Fabric's recipe, written out here: BlockTransformerHelperImpl.createStripping, createTilling, createFlattening (0.170.0)
        var fabricStripping = net.minecraft.core.component.BlockTransformer.BlockTransformData.builder(
                        net.minecraft.world.level.levelgen.feature.stateproviders.RuleBasedStateProvider.builder().ifTrueThenProvide(predicate,
                                new net.minecraft.world.level.levelgen.feature.stateproviders.CopyPropertiesProvider(net.minecraft.core.Holder.direct(provider))).build())
                .sound(sound("item.axe.strip")).build();
        var above = net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.allOf(predicate,
                net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.matchesTag(net.minecraft.core.Direction.UP, net.minecraft.tags.BlockTags.AIR));
        var fabricTilling = net.minecraft.core.component.BlockTransformer.BlockTransformData.builder(
                        net.minecraft.world.level.levelgen.feature.stateproviders.RuleBasedStateProvider.builder().ifTrueThenProvide(above, provider).build())
                .sound(sound("item.hoe.till")).disallowedFaces(List.of(net.minecraft.core.Direction.DOWN)).build();
        var fabricFlattening = net.minecraft.core.component.BlockTransformer.BlockTransformData.builder(
                        net.minecraft.world.level.levelgen.feature.stateproviders.RuleBasedStateProvider.builder().ifTrueThenProvide(above, provider).build())
                .sound(sound("item.shovel.flatten")).disallowedFaces(List.of(net.minecraft.core.Direction.DOWN)).build();
        String ourStrip = json(stripping), ourTill = json(tilling), ourFlat = json(flattening);
        check("tools: a stripping transform is Fabric's, to the last field (the axe's sound, properties copied)",
                ourStrip.equals(json(fabricStripping)) && ourStrip.contains("item.axe.strip") && ourStrip.contains("copy_properties"));
        check("tools: tilling and flattening are Fabric's, to the last field (their sounds, never from below, only with air above)",
                ourTill.equals(json(fabricTilling)) && ourFlat.equals(json(fabricFlattening))
                        && ourTill.contains("item.hoe.till") && ourFlat.contains("item.shovel.flatten") && ourTill.contains("minecraft:air")
                        && !ourTill.equals(ourFlat));
        check("tools: a predicate's or a provider's null is refused, naming the call",
                throwsWith(() -> BlockTransformerHelper.registerTilling((net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate) null, provider),
                        "BlockTransformerHelper.registerTilling(null, ...)")
                        && throwsWith(() -> BlockTransformerHelper.registerStripping(predicate,
                                (net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider) null), "BlockTransformerHelper.registerStripping(..., null)")
                        && throwsWith(() -> BlockTransformerHelper.registerFlattening(predicate, (BlockState) null), "BlockTransformerHelper.registerFlattening(..., null)")
                        && throwsWith(() -> BlockTransformerHelper.registerFlattening(predicate, (Block) null), "BlockTransformerHelper.registerFlattening: a null block")
                        && throwsWith(() -> BlockTransformerHelper.registerStripping(new Block[0], provider), "BlockTransformerHelper.registerStripping: no blocks")
                        && throwsWith(() -> BlockTransformerHelper.registerTilling((net.minecraft.tags.TagKey<Block>) null, provider), "BlockTransformerHelper.registerTilling(null, ...)")
                        && throwsWith(() -> BlockTransformerHelper.registerAxe((net.minecraft.core.component.BlockTransformer) null), "BlockTransformerHelper.registerAxe(null)")
                        && throwsWith(() -> BlockTransformerHelper.registerShovel((net.minecraft.core.component.BlockTransformer.BlockTransformData) null), "BlockTransformerHelper.registerShovel(null)"));
        check("tools: a good transform with no mods discovered is refused, saying so",
                throwsWith(() -> BlockTransformerHelper.registerTilling(predicate, provider), "hasn't discovered mods yet")
                        && throwsWith(() -> BlockTransformerHelper.registerHoe(tilling), "hasn't discovered mods yet")
                        && throwsWith(() -> BlockTransformerHelper.registerAxe(new net.minecraft.core.component.BlockTransformer(List.of(stripping))), "hasn't discovered mods yet"));
        // 0.10: BlockTransformerEvents.MODIFY, as the game loads a transformer
        check("transformer events: where a transformer came from, as Fabric names it (the game's and mods' built in, a datapack's not)",
                Sampler.fabric(io.github.hronosin.miracle.toolchain.Vicar.Source.GAME) == net.fabricmc.fabric.api.item.v1.ResourceSource.VANILLA
                        && Sampler.fabric(io.github.hronosin.miracle.toolchain.Vicar.Source.MOD) == net.fabricmc.fabric.api.item.v1.ResourceSource.MOD
                        && Sampler.fabric(io.github.hronosin.miracle.toolchain.Vicar.Source.DATA_PACK) == net.fabricmc.fabric.api.item.v1.ResourceSource.DATA_PACK
                        && net.fabricmc.fabric.api.item.v1.ResourceSource.VANILLA.isBuiltIn() && net.fabricmc.fabric.api.item.v1.ResourceSource.MOD.isBuiltIn()
                        && !net.fabricmc.fabric.api.item.v1.ResourceSource.DATA_PACK.isBuiltIn()
                        && java.util.Arrays.toString(net.fabricmc.fabric.api.item.v1.ResourceSource.values()).equals("[VANILLA, MOD, DATA_PACK]"));
        List<String> heardModify = new ArrayList<>();
        var axeKey = net.minecraft.world.item.component.BlockTransformers.AXE;
        net.fabricmc.fabric.api.item.v1.BlockTransformerEvents.MODIFY.register((key, list, source, registries) -> {
            heardModify.add("first " + key.identifier() + " " + source + " " + list.size() + " " + (registries == null));
            if (source == net.fabricmc.fabric.api.item.v1.ResourceSource.DATA_PACK) {
                list.clear();
            } else {
                list.add(stripping);
            }
        });
        net.fabricmc.fabric.api.item.v1.BlockTransformerEvents.MODIFY.register((key, list, source, registries) -> heardModify.add("then " + list.size()));
        List<Object> axeList = new ArrayList<>(List.of(tilling));
        Sampler.transformers(axeKey, axeList, io.github.hronosin.miracle.toolchain.Vicar.Source.GAME, null);
        List<Object> packList = new ArrayList<>(List.of(tilling, flattening));
        Sampler.transformers(axeKey, packList, io.github.hronosin.miracle.toolchain.Vicar.Source.DATA_PACK, null);
        check("transformer events: listeners in the order registered, each seeing the list as the one before left it, changing it in place",
                heardModify.equals(List.of("first minecraft:axe VANILLA 1 true", "then 2", "first minecraft:axe DATA_PACK 2 true", "then 0"))
                        && axeList.equals(List.of(tilling, stripping)) && packList.isEmpty());
        var invoker = net.fabricmc.fabric.api.item.v1.BlockTransformerEvents.MODIFY.invoker();
        check("transformer events: the invoker is its own object, naming its event, equal only to itself",
                invoker.toString().contains("BlockTransformerEvents$Modify") && invoker.equals(invoker) && !invoker.equals(axeList)
                        && invoker.hashCode() == System.identityHashCode(invoker));
        var boom = net.fabricmc.fabric.api.event.EventFactory.create(Runnable.class);
        List<String> ran = new ArrayList<>();
        boom.register(() -> ran.add("a"));
        boom.register(() -> {
            throw new IllegalStateException("b fell");
        });
        boom.register(() -> ran.add("c"));
        check("events: create's invoker calls each listener in order, and a listener's exception is passed on as it was (Fabric's INVOKE_ALL, PROPAGATE)",
                throwsWith(() -> boom.invoker().run(), "b fell") && ran.equals(List.of("a"))
                        && throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.create(Object.class), "java.lang.Object is not an interface"));
        check("wax: nulls are refused as Fabric refuses them", throwsWith(() -> OxidizableBlocksRegistry.registerWaxable(null, Blocks.STONE), "Unwaxed block cannot be null!")
                && throwsWith(() -> OxidizableBlocksRegistry.registerWaxable(Blocks.STONE, null), "Waxed block cannot be null!"));
        check("weather: nulls are refused as Fabric refuses them",
                throwsWith(() -> OxidizableBlocksRegistry.registerNextStage(null, Blocks.STONE), "Oxidizable block cannot be null!")
                        && throwsWith(() -> OxidizableBlocksRegistry.registerNextStage(Blocks.STONE, null), "Oxidizable block cannot be null!")
                        && throwsWith(() -> OxidizableBlocksRegistry.registerWeatheringCopperBlocks(null), "copperBlocks cannot be null!"));
        check("weather: a word with no mods discovered is refused, saying so, a family's first word included",
                throwsWith(() -> OxidizableBlocksRegistry.registerNextStage(Blocks.IRON_BLOCK, Blocks.GOLD_BLOCK), "hasn't discovered mods yet")
                        && throwsWith(() -> OxidizableBlocksRegistry.registerWeatheringCopperBlocks(Blocks.COPPER_BLOCK), "hasn't discovered mods yet"));

        // default item components: the context's shorthands, and Embroidery's pass over the game's builders
        List<Item> offered = List.of(Items.STICK, Items.COAL, Items.APPLE);
        List<String> seen = new ArrayList<>();
        DefaultItemComponentEvents.ModifyContext ctx = (which, how) -> {
            for (Item i : offered) {
                if (which.test(i)) {
                    how.modify(null, null, i);
                }
            }
        };
        ctx.modify(Items.COAL, (b, r, i) -> seen.add("one " + i));
        ctx.modify(List.of(Items.STICK, Items.APPLE), (b, r, i) -> seen.add("some " + i));
        ctx.modify(i -> i == Items.APPLE, (b, i) -> seen.add("bi " + i));
        ctx.modify(Items.STICK, b -> seen.add("builder only"));
        ctx.modify(List.of(Items.COAL), (b, i) -> seen.add("bis " + i));
        check("components: each shorthand picks its items and nothing else",
                seen.equals(List.of("one minecraft:coal", "some minecraft:stick", "some minecraft:apple", "bi minecraft:apple",
                        "builder only", "bis minecraft:coal")));

        Map<ResourceKey<?>, DataComponentMap.Builder> built = new java.util.HashMap<>();
        for (Item i : List.of(Items.STICK, Items.COAL, Items.DIAMOND)) {
            built.put(BuiltInRegistries.ITEM.getResourceKey(i).orElseThrow(), DataComponentMap.builder());
        }
        List<String> order = new ArrayList<>();
        DefaultItemComponentEvents.MODIFY.register(c -> {
            c.modify(Items.STICK, b -> b.set(DataComponents.MAX_STACK_SIZE, 16));
            c.modify(i -> true, (b, r, i) -> order.add(BuiltInRegistries.ITEM.getKey(i).getPath()));
        });
        DefaultItemComponentEvents.MODIFY.register(c -> c.modify(Items.STICK, b -> b.set(DataComponents.MAX_STACK_SIZE, 8)));
        Sampler.components(built, null);
        java.util.function.Function<Item, Integer> size = i -> built.get(BuiltInRegistries.ITEM.getResourceKey(i).orElseThrow())
                .build().get(DataComponents.MAX_STACK_SIZE);
        check("components: mods change them in the order they registered, the later on top", size.apply(Items.STICK) == 8);
        check("components: what no mod changes stays as built", size.apply(Items.COAL) == null && size.apply(Items.DIAMOND) == null);
        List<String> registryOrder = new ArrayList<>();
        for (Item i : BuiltInRegistries.ITEM) {
            if (i == Items.STICK || i == Items.COAL || i == Items.DIAMOND) {
                registryOrder.add(BuiltInRegistries.ITEM.getKey(i).getPath());
            }
        }
        check("components: a mod's predicate sees only the items built, in the registry's order", order.equals(registryOrder));
        Sampler.components(built, null);
        check("components: built again (a reload), the mods are asked again", order.size() == 6);
        check("components: a null predicate or change is refused by name",
                throwsWith(() -> Sampler.components(built, null, c -> c.modify((java.util.function.Predicate<Item>) null, (b, r, i) -> { })), "modify(null")
                        && throwsWith(() -> Sampler.components(built, null, c -> c.modify(i -> true, (DefaultItemComponentEvents.ModifyConsumer) null)), "null)"));
    }

    /** A sound of the game's, by id (its fields' types changed in 26.4). */
    private static net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound(String id) {
        return net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.get(net.minecraft.resources.Identifier.withDefaultNamespace(id)).orElseThrow();
    }

    /** A block transform as the game writes it, with the built-in registries (RegistryOps.create's lookup type changed in 26.4). */
    @SuppressWarnings("unchecked")
    private static String json(net.minecraft.core.component.BlockTransformer.BlockTransformData d) {
        Object lookup = net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(net.minecraft.core.registries.BuiltInRegistries.REGISTRY);
        try {
            for (var m : net.minecraft.resources.RegistryOps.class.getMethods()) {
                if (m.getName().equals("create") && m.getParameterCount() == 2 && m.getParameterTypes()[1].isInstance(lookup)) {
                    var ops = (com.mojang.serialization.DynamicOps<com.google.gson.JsonElement>) m.invoke(null, com.mojang.serialization.JsonOps.INSTANCE, lookup);
                    return net.minecraft.core.component.BlockTransformer.BlockTransformData.CODEC.encodeStart(ops, d).getOrThrow().toString();
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        throw new IllegalStateException("no RegistryOps.create for " + lookup.getClass());
    }

    interface Says {
        Object say(String s);

        default String twice(String s) {
            return s + s;
        }
    }

    interface Yes {
        boolean yes(List<String> out);
    }

    interface Count {
        int count(List<String> out);
    }

    interface Wide {
        float wide(List<String> out);
    }

    interface Grow {
        String grow(int n, String s);
    }

    interface Both {
        String both(String a, String b);
    }

    @SuppressWarnings("unchecked")
    private static <T> T invokerOf(java.util.function.Function<T[], T> f, Class<T> type, List<T> listeners) {
        T[] a = (T[]) java.lang.reflect.Array.newInstance(type, listeners.size());
        return f.apply(listeners.toArray(a));
    }

    /** EventFactory's invokers by behavior, as Fabric's combine answers, and their refusals in Fabric's words. */
    private static void behaviors() throws IOException {
        conformance("Event and EventFactory", FABRIC_EVENT_BASE, 42);
        java.util.function.Function<String, Says> answer = a -> s -> a;
        Says firstNonNull = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Says.class,
                net.fabricmc.fabric.api.event.EventFactory.Behavior.FIRST_NON_NULL), Says.class, List.of(s -> null, answer.apply("b"), s -> {
                    throw new IllegalStateException("not asked");
                }));
        Says nobody = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Says.class,
                net.fabricmc.fabric.api.event.EventFactory.Behavior.FIRST_NON_NULL), Says.class, List.of());
        check("FIRST_NON_NULL: the first answer that isn't null, the rest not asked; null if none; default methods as they are",
                "b".equals(firstNonNull.say("x")) && nobody.say("x") == null && firstNonNull.twice("ab").equals("abab")
                        && firstNonNull.toString().contains("Says") && firstNonNull.equals(firstNonNull) && !firstNonNull.equals(nobody));

        List<String> ran = new ArrayList<>();
        java.util.function.BiFunction<String, Boolean, Yes> yes = (n, b) -> out -> {
            out.add(n);
            return b;
        };
        java.util.function.BiFunction<net.fabricmc.fabric.api.event.EventFactory.Behavior, List<Yes>, Yes> yesBy =
                (b, ls) -> invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, b), Yes.class, ls);
        boolean stopTrue = yesBy.apply(net.fabricmc.fabric.api.event.EventFactory.Behavior.STOP_ON_TRUE,
                List.of(yes.apply("a", false), yes.apply("b", true), yes.apply("c", false))).yes(ran);
        String afterStopTrue = String.join("", ran);
        ran.clear();
        boolean stopFalse = yesBy.apply(net.fabricmc.fabric.api.event.EventFactory.Behavior.STOP_ON_FALSE,
                List.of(yes.apply("a", true), yes.apply("b", false), yes.apply("c", true))).yes(ran);
        String afterStopFalse = String.join("", ran);
        ran.clear();
        boolean allTrue = yesBy.apply(net.fabricmc.fabric.api.event.EventFactory.Behavior.ALL_TRUE,
                List.of(yes.apply("a", true), yes.apply("b", false), yes.apply("c", true))).yes(ran);
        String afterAll = String.join("", ran);
        ran.clear();
        boolean anyTrue = yesBy.apply(net.fabricmc.fabric.api.event.EventFactory.Behavior.ANY_TRUE,
                List.of(yes.apply("a", false), yes.apply("b", true), yes.apply("c", false))).yes(ran);
        String afterAny = String.join("", ran);
        check("STOP_ON_TRUE and STOP_ON_FALSE stop at the deciding answer; ALL_TRUE and ANY_TRUE ask everyone",
                stopTrue && afterStopTrue.equals("ab") && !stopFalse && afterStopFalse.equals("ab")
                        && !allTrue && afterAll.equals("abc") && anyTrue && afterAny.equals("abc"));
        check("with nobody listening: STOP_ON_TRUE false, STOP_ON_FALSE true, ALL_TRUE true, ANY_TRUE false",
                !yesBy.apply(net.fabricmc.fabric.api.event.EventFactory.Behavior.STOP_ON_TRUE, List.of()).yes(ran)
                        && yesBy.apply(net.fabricmc.fabric.api.event.EventFactory.Behavior.STOP_ON_FALSE, List.of()).yes(ran)
                        && yesBy.apply(net.fabricmc.fabric.api.event.EventFactory.Behavior.ALL_TRUE, List.of()).yes(ran)
                        && !yesBy.apply(net.fabricmc.fabric.api.event.EventFactory.Behavior.ANY_TRUE, List.of()).yes(ran));

        Grow chain = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Grow.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.CHAIN),
                Grow.class, List.of((n, s) -> s + n, (n, s) -> s + "-" + n * 2));
        Grow chainNobody = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Grow.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.CHAIN),
                Grow.class, List.of());
        check("CHAIN: each listener given what the one before returned, in the parameter of the return type; the value itself if nobody listens",
                chain.grow(3, "x").equals("x3-6") && chainNobody.grow(3, "x").equals("x"));

        Count until = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invokerUntil(Count.class, 0), Count.class,
                List.of(out -> 0, out -> 5, out -> {
                    throw new IllegalStateException("not asked");
                }));
        String same = new String("pass");
        Says identity = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invokerUntil(Says.class, (Object) same), Says.class,
                List.of(s -> same, s -> new String("pass")));
        Wide nan = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invokerUntil(Wide.class, Float.NaN), Wide.class, List.of(out -> Float.NaN));
        Wide zero = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invokerUntil(Wide.class, 0.0f), Wide.class, List.of(out -> -0.0f, out -> 2f));
        check("invokerUntil: the first answer other than the pass value; primitives by value as == compares (NaN never passes, -0 is 0), the rest by identity",
                until.count(ran) == 5 && invokerOf(net.fabricmc.fabric.api.event.EventFactory.invokerUntil(Count.class, 7), Count.class, List.of()).count(ran) == 7
                        && identity.say("x") != same && "pass".equals(identity.say("x"))
                        && Float.isNaN(nan.wide(ran)) && zero.wide(ran) == 2f);

        List<String> heard = new ArrayList<>();
        java.util.function.Function<String, Yes> boom = m -> out -> {
            out.add(m);
            throw new IllegalStateException(m);
        };
        Yes suppress = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.STOP_ON_TRUE,
                net.fabricmc.fabric.api.event.EventFactory.ExceptionHandling.SUPPRESS), Yes.class, List.of(boom.apply("one"), yes.apply("two", true)));
        Yes logged = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.ALL_TRUE,
                net.fabricmc.fabric.api.event.EventFactory.ExceptionHandling.SUPPRESS_AND_LOG), Yes.class, List.of(yes.apply("a", true), boom.apply("b")));
        Yes collected = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.ANY_TRUE,
                net.fabricmc.fabric.api.event.EventFactory.ExceptionHandling.ADD_SUPPRESSED), Yes.class,
                List.of(boom.apply("first"), yes.apply("mid", true), boom.apply("second")));
        Yes propagated = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.ANY_TRUE),
                Yes.class, List.of(boom.apply("at once"), yes.apply("never", true)));
        Yes errors = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.ANY_TRUE,
                net.fabricmc.fabric.api.event.EventFactory.ExceptionHandling.SUPPRESS), Yes.class, List.of(out -> {
                    throw new AssertionError("an error");
                }, yes.apply("never", true)));
        boolean suppressed = suppress.yes(heard);
        boolean loggedOk = logged.yes(heard);
        String thrown = null;
        int extra = -1;
        try {
            collected.yes(heard);
        } catch (IllegalStateException e) {
            thrown = e.getMessage();
            extra = e.getSuppressed().length == 1 && "second".equals(e.getSuppressed()[0].getMessage()) ? 1 : 0;
        }
        String errorSays = null;
        try {
            errors.yes(heard);
        } catch (AssertionError e) {
            errorSays = e.getMessage();
        }
        check("exceptions: SUPPRESS skips the listener, SUPPRESS_AND_LOG too, ADD_SUPPRESSED throws the first when all are done with the rest"
                        + " added, PROPAGATE at once, and an Error always goes on",
                suppressed && loggedOk && "first".equals(thrown) && extra == 1
                        && heard.equals(List.of("one", "two", "a", "b", "first", "mid", "second"))
                        && throwsWith(() -> propagated.yes(new ArrayList<>()), "at once") && "an error".equals(errorSays));
        // a short circuit still throws what was kept: Fabric's early return goes through the same rethrow
        Yes decided = invokerOf(net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.STOP_ON_TRUE,
                net.fabricmc.fabric.api.event.EventFactory.ExceptionHandling.ADD_SUPPRESSED), Yes.class,
                List.of(boom.apply("kept"), yes.apply("decides", true), boom.apply("never asked")));
        List<String> asked = new ArrayList<>();
        String keptSays = null;
        int keptWith = -1;
        try {
            decided.yes(asked);
        } catch (IllegalStateException e) {
            keptSays = e.getMessage();
            keptWith = e.getSuppressed().length;
        }
        check("ADD_SUPPRESSED: an answer that decides early still throws what was kept, the rest not asked",
                "kept".equals(keptSays) && keptWith == 0 && asked.equals(List.of("kept", "decides")));

        check("refusals, in Fabric's words: a class, a non-void INVOKE_ALL, a non-boolean ALL_TRUE, CHAIN without (or with two) parameters of its type",
                throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.create(Object.class), "java.lang.Object is not an interface")
                        && throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.create(Says.class),
                        Says.class.getName() + ".say returns java.lang.Object, but INVOKE_ALL needs void")
                        && throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.invoker(Says.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.ALL_TRUE),
                        "but ALL_TRUE needs boolean")
                        && throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.CHAIN),
                        "needs a parameter of its return type boolean for CHAIN")
                        && throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.invoker(Both.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.CHAIN),
                        "so CHAIN cannot tell which one receives the result of the previous listener"));
        check("refusals: a pass value of another type, two abstract methods, and nulls",
                throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.invokerUntil(Count.class, 1L),
                        "returns int, but the pass value is a java.lang.Long: only int, long, float and double pass values of the same type are supported")
                        && Integer.valueOf(3).equals(net.fabricmc.fabric.api.event.EventFactory.invokerUntil(Says.class, (Object) 3).apply(new Says[0]).say("x"))
                        && throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.invoker(java.util.Iterator.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.INVOKE_ALL),
                        "java.util.Iterator has more than one abstract method, write the invoker factory by hand")
                        && throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, null), "Tried to create an invoker factory with a null behavior!")
                        && throwsWith(() -> net.fabricmc.fabric.api.event.EventFactory.invoker(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.ANY_TRUE, null),
                        "Tried to create an invoker factory with a null exception handling!"));
        var made = net.fabricmc.fabric.api.event.EventFactory.create(Yes.class, net.fabricmc.fabric.api.event.EventFactory.Behavior.STOP_ON_TRUE);
        boolean before = made.invoker().yes(heard);
        made.register(yes.apply("late", true));
        check("create(type, behavior): an event like any, its invoker made again when a listener comes", !before && made.invoker().yes(heard));
    }

    /** Events of the witness's own test, named by their fields; made once the witness is on. */
    static final class Witnessed {
        static final Event<Yes> ASKED = EventFactory.create(Yes.class, EventFactory.Behavior.STOP_ON_TRUE);
        static final Event<Ping> TICK = EventFactory.createArrayBacked(Ping.class, all -> out -> {
            for (Ping p : all) {
                p.ping(out);
            }
        });
    }

    /** What the lines {@code r} logs said, the logger's stream caught while it runs. */
    private static List<String> logged(Runnable r) {
        java.io.PrintStream was = System.out;
        java.io.ByteArrayOutputStream caught = new java.io.ByteArrayOutputStream();
        System.setOut(new java.io.PrintStream(caught, true, StandardCharsets.UTF_8));
        try {
            r.run();
        } finally {
            System.setOut(was);
        }
        return caught.toString(StandardCharsets.UTF_8).lines().toList();
    }

    /** What a firing did: the listeners called, in order, and its answer or its exception (with those added to it). */
    private static String outcome(List<String> calls, java.util.function.Supplier<Object> fire) {
        calls.clear();
        String said;
        try {
            Object got = fire.get();
            said = "answered " + (got instanceof Object[] a ? java.util.Arrays.toString(a) : String.valueOf(got));
        } catch (RuntimeException | Error e) {
            StringBuilder b = new StringBuilder("threw " + e.getClass().getName() + ": " + e.getMessage());
            for (Throwable t : e.getSuppressed()) {
                b.append(" +").append(t.getMessage());
            }
            said = b.toString();
        }
        return calls + " " + said;
    }

    /** Embroidery's witness: off, nothing wrapped; on, the same calls, answers and exceptions, and lines that say them. */
    private static void witness() {
        java.util.concurrent.atomic.AtomicLong now = new java.util.concurrent.atomic.AtomicLong(1_000_000);
        Witness.clock(now::get);
        List<String> calls = new ArrayList<>();
        java.util.function.BiFunction<String, Boolean, Yes> yes = (n, b) -> out -> {
            calls.add(n);
            return b;
        };
        java.util.function.Function<String, Yes> boom = m -> out -> {
            calls.add(m);
            throw new IllegalStateException(m);
        };
        java.util.function.Function<String, Says> says = a -> s -> {
            calls.add(a);
            return a.equals("null") ? null : a + s;
        };
        // every way an event is made, each made, listened to and fired anew: off, then on
        Map<String, java.util.function.Supplier<String>> ways = new java.util.LinkedHashMap<>();
        for (EventFactory.Behavior b : List.of(EventFactory.Behavior.STOP_ON_FALSE, EventFactory.Behavior.STOP_ON_TRUE,
                EventFactory.Behavior.ALL_TRUE, EventFactory.Behavior.ANY_TRUE)) {
            for (EventFactory.ExceptionHandling x : EventFactory.ExceptionHandling.values()) {
                ways.put(b + " " + x, () -> {
                    Event<Yes> e = EventFactory.create(Yes.class, b, x);
                    String before = outcome(calls, () -> e.invoker().yes(calls));
                    e.register(yes.apply("a", true));
                    e.register(boom.apply("b"));
                    e.register(yes.apply("c", false));
                    e.register(boom.apply("d"));
                    e.register(yes.apply("e", true));
                    return before + " / " + outcome(calls, () -> e.invoker().yes(calls));
                });
            }
        }
        ways.put("INVOKE_ALL", () -> {
            Event<Ping> e = EventFactory.create(Ping.class);
            e.register(out -> out.add("a"));
            e.register(out -> out.add("b"));
            return outcome(calls, () -> {
                e.invoker().ping(calls);
                return null;
            });
        });
        ways.put("FIRST_NON_NULL", () -> {
            Event<Says> e = EventFactory.create(Says.class, EventFactory.Behavior.FIRST_NON_NULL);
            e.register(says.apply("null"));
            e.register(says.apply("b"));
            e.register(says.apply("c"));
            return outcome(calls, () -> e.invoker().say("!")) + " " + e.invoker().twice("ab");
        });
        ways.put("CHAIN", () -> {
            Event<Grow> e = EventFactory.create(Grow.class, EventFactory.Behavior.CHAIN);
            e.register((n, str) -> {
                calls.add("a");
                return str + n;
            });
            e.register((n, str) -> {
                calls.add("b");
                return str + "-" + n * 2;
            });
            return outcome(calls, () -> e.invoker().grow(3, "x"));
        });
        ways.put("invokerUntil", () -> {
            Event<Count> e = EventFactory.createArrayBacked(Count.class, EventFactory.invokerUntil(Count.class, 0));
            e.register(out -> {
                calls.add("a");
                return 0;
            });
            e.register(out -> {
                calls.add("b");
                return 5;
            });
            e.register(out -> {
                calls.add("c");
                return 7;
            });
            return outcome(calls, () -> e.invoker().count(calls));
        });
        ways.put("by hand, an Error", () -> {
            Event<Says> e = EventFactory.createArrayBacked(Says.class, s -> null, all -> s -> {
                List<Object> got = new ArrayList<>();
                for (Says l : all) {
                    got.add(l.say(s));
                }
                return got.toArray();
            });
            String nobody = outcome(calls, () -> e.invoker().say("?"));
            e.register(says.apply("a"));
            e.register(says.apply("b"));
            String two = outcome(calls, () -> e.invoker().say("?"));
            e.register(s -> {
                calls.add("err");
                throw new AssertionError("an error");
            });
            e.register(says.apply("never"));
            return nobody + " / " + two + " / " + outcome(calls, () -> e.invoker().say("?"));
        });
        Map<String, String> off = new java.util.LinkedHashMap<>();
        Witness.configure(null);
        ways.forEach((n, w) -> off.put(n, w.get()));
        Map<String, String> on = new java.util.LinkedHashMap<>();
        List<String> onLines = new ArrayList<>(logged(() -> {
            Witness.configure("1");
            ways.forEach((n, w) -> on.put(n, w.get()));
        }));
        List<String> differ = new ArrayList<>();
        off.forEach((n, o) -> {
            if (!o.equals(on.get(n))) {
                differ.add(n + ": " + o + " | " + on.get(n));
            }
        });
        check("witness: every behavior, every exception handling, an Error and a hand-made invoker: the same listeners in the same order,"
                + " the same answers, the same exceptions (and those added to them) as without it" + (differ.isEmpty() ? "" : " " + differ),
                differ.isEmpty() && off.size() == 21 && off.get("ANY_TRUE ADD_SUPPRESSED").equals(
                        "[] answered false / [a, b, c, d, e] threw java.lang.IllegalStateException: b +d"));
        check("witness: on, each firing is a line, a stopped one saying who stopped it, an exception who threw it",
                onLines.stream().anyMatch(l -> l.endsWith("[Witness] SelfTest.Yes([]) 0 listeners => false"))
                        && onLines.stream().anyMatch(l -> l.contains("[Witness] SelfTest.Yes([]) 5 listeners: #0 io.github.hronosin.miracle.embroidery.SelfTest (lambda) -> true; stopped by #0, 4 not asked => true"))
                        && onLines.stream().anyMatch(l -> l.contains("#1 io.github.hronosin.miracle.embroidery.SelfTest (lambda) threw java.lang.IllegalStateException: b")
                                && l.endsWith("=> threw java.lang.IllegalStateException: b (from #1, rethrown)"))
                        && onLines.stream().anyMatch(l -> l.contains("[Witness] SelfTest.Ping([]) 2 listeners: #0 ") && l.endsWith("=> done"))
                        && onLines.stream().anyMatch(l -> l.contains("[Witness] SelfTest.Says(\"?\") 0 listeners => null")));

        // off, and on for other events: the invoker is the factory's own
        Ping made = out -> {
        };
        Ping empty = out -> {
        };
        Witness.configure(null);
        Event<Ping> plain = EventFactory.createArrayBacked(Ping.class, empty, all -> made);
        boolean emptyOff = plain.invoker() == empty;
        plain.register(out -> {
        });
        boolean madeOff = plain.invoker() == made;
        Witness.configure("UseBlockCallback, ServerTickEvents.END_SERVER_TICK");
        Event<Ping> other = EventFactory.createArrayBacked(Ping.class, all -> made);
        other.register(out -> {
        });
        Witness.configure("all");
        Event<Ping> watched = EventFactory.createArrayBacked(Ping.class, empty, all -> made);
        boolean emptyOn = watched.invoker() != empty && java.lang.reflect.Proxy.isProxyClass(watched.invoker().getClass());
        watched.register(out -> {
        });
        check("witness: off, an event's invoker is its factory's own (the empty one too); on, a watcher; on for other events, the factory's own",
                emptyOff && madeOff && other.invoker() == made && emptyOn && watched.invoker() != made
                        && java.lang.reflect.Proxy.isProxyClass(watched.invoker().getClass()) && watched.invoker().toString().equals(made.toString()));
        IllegalStateException thrown = new IllegalStateException("the very one");
        Event<Yes> same = EventFactory.create(Yes.class, EventFactory.Behavior.ANY_TRUE);
        same.register(out -> {
            throw thrown;
        });
        Throwable[] caught = new Throwable[1];
        List<String> threw = logged(() -> {
            try {
                same.invoker().yes(calls);
            } catch (IllegalStateException e) {
                caught[0] = e;
            }
        });
        check("witness: a listener's exception comes through as the very same object, said with its listener",
                caught[0] == thrown && threw.size() == 1 && threw.getFirst().endsWith("1 listener: #0 io.github.hronosin.miracle.embroidery.SelfTest (lambda)"
                        + " threw java.lang.IllegalStateException: the very one => threw java.lang.IllegalStateException: the very one (from #0, rethrown)"));

        // named by their fields; frequent events folded unless named
        Witness.configure("all");
        List<String> folded = logged(() -> {
            Witnessed.ASKED.register(yes.apply("x", false));
            Witnessed.ASKED.register(yes.apply("y", true));
            Witnessed.ASKED.invoker().yes(new ArrayList<>());
            Witnessed.TICK.register(out -> {
            });
            for (int i = 0; i < 10; i++) {
                now.addAndGet(10);
                Witnessed.TICK.invoker().ping(new ArrayList<>());
            }
            now.addAndGet(1000);
            Witness.flush();
            for (int i = 0; i < 10; i++) {
                now.addAndGet(10);
                Witnessed.TICK.invoker().ping(new ArrayList<>());
            }
            now.addAndGet(1000);
            Witness.flush();
            now.addAndGet(9000);
            Witness.flush();
        });
        check("witness: an event is named by the field holding it, and its listeners by the class they were written in",
                folded.stream().anyMatch(l -> l.contains("[Witness] SelfTest.Witnessed.ASKED([]) 2 listeners: #0 io.github.hronosin.miracle.embroidery.SelfTest (lambda) -> false,"
                        + " #1 io.github.hronosin.miracle.embroidery.SelfTest (lambda) -> true => true")));
        List<String> ticks = folded.stream().filter(l -> l.contains("SelfTest.Witnessed.TICK")).map(l -> l.substring(l.indexOf("[Witness]"))).toList();
        String tick = "[Witness] SelfTest.Witnessed.TICK([]) 1 listener: #0 io.github.hronosin.miracle.embroidery.SelfTest (lambda) => done";
        boolean foldedRight = ticks.equals(List.of(tick, tick, tick, "[Witness] SelfTest.Witnessed.TICK fired 10 times in the last second (3 shown, 7 folded), 1 listener(s)",
                tick, tick, tick, "[Witness] SelfTest.Witnessed.TICK fired 10 times in the last 10 seconds (3 shown, 7 folded), 1 listener(s)"));
        check("witness: an event heard more than 3 times a second, not named, is 3 lines and then one saying how often it fired; from then on, so each ten seconds"
                + (foldedRight ? "" : " " + ticks), foldedRight);
        Witness.configure("SelfTest.Witnessed.TICK");
        List<String> named = logged(() -> {
            for (int i = 0; i < 10; i++) {
                now.addAndGet(10);
                Witnessed.TICK.invoker().ping(new ArrayList<>());
            }
            Witnessed.ASKED.invoker().yes(new ArrayList<>());
            now.addAndGet(1000);
            Witness.flush();
        });
        Witness.configure("Witnessed");
        List<String> byHolder = logged(() -> Witnessed.ASKED.invoker().yes(new ArrayList<>()));
        Witness.configure(null);
        List<String> none = logged(() -> Witnessed.TICK.invoker().ping(new ArrayList<>()));
        check("witness: named by its field, an event has every firing said, and the others nothing; named by its holder too; off again, nothing",
                named.stream().filter(l -> l.contains("[Witness] SelfTest.Witnessed.TICK([]) 1 listener")).count() == 10
                        && named.stream().noneMatch(l -> l.contains("ASKED") || l.contains("folded"))
                        && byHolder.stream().anyMatch(l -> l.contains("[Witness] SelfTest.Witnessed.ASKED(")) && none.isEmpty());
    }

    /** The interaction events: their shapes, Fabric's whole module, and what's asked of them without a game. */
    private static void interaction() throws IOException {
        conformance("interaction events", FABRIC_INTERACTION, 58);
        check("interaction events with nobody listening pass: PASS, null, false, true as Fabric's",
                net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.invoker().interact(null, null, null, null) == net.minecraft.world.InteractionResult.PASS
                        && net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.invoker().interact(null, null, null) == net.minecraft.world.InteractionResult.PASS
                        && net.fabricmc.fabric.api.event.player.UseEntityCallback.EVENT.invoker().interact(null, null, null, null, null) == net.minecraft.world.InteractionResult.PASS
                        && net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.invoker().interact(null, null, null, null, null) == net.minecraft.world.InteractionResult.PASS
                        && net.fabricmc.fabric.api.event.player.BlockEvents.USE_ITEM_ON.invoker().useItemOn(null, null, null, null, null, null, null) == null
                        && net.fabricmc.fabric.api.event.player.BlockEvents.USE_WITHOUT_ITEM.invoker().useWithoutItem(null, null, null, null, null) == null
                        && net.fabricmc.fabric.api.event.player.ItemEvents.USE.invoker().use(null, null, null) == null
                        && net.fabricmc.fabric.api.event.player.ItemEvents.USE_ON.invoker().useOn(null) == null
                        && net.fabricmc.fabric.api.event.player.PlayerPickItemEvents.BLOCK.invoker().onPickItemFromBlock(null, null, null, false) == null
                        && net.fabricmc.fabric.api.event.player.PlayerPickItemEvents.ENTITY.invoker().onPickItemFromEntity(null, null, false) == null
                        && !net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback.EVENT.invoker().onClientPlayerPreAttack(null, null, 0)
                        && net.fabricmc.fabric.api.event.client.player.ClientHotbarScrollEvents.ALLOW.invoker().allowScroll(null, 0, 1, 0, 0));
        List<String> asked = new ArrayList<>();
        net.fabricmc.fabric.api.event.player.ItemEvents.USE.register((l, pl, h) -> {
            asked.add("first");
            return null;
        });
        net.fabricmc.fabric.api.event.player.ItemEvents.USE.register((l, pl, h) -> net.minecraft.world.InteractionResult.FAIL);
        net.fabricmc.fabric.api.event.player.ItemEvents.USE.register((l, pl, h) -> {
            asked.add("never");
            return net.minecraft.world.InteractionResult.SUCCESS;
        });
        net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((pl, l, h) -> net.minecraft.world.InteractionResult.PASS);
        net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((pl, l, h) -> net.minecraft.world.InteractionResult.CONSUME);
        net.fabricmc.fabric.api.event.client.player.ClientHotbarScrollEvents.ALLOW.register((i, o, n, x, y) -> n != 4);
        net.fabricmc.fabric.api.event.client.player.ClientHotbarScrollEvents.ALLOW.register((i, o, n, x, y) -> {
            asked.add("allow " + n);
            return true;
        });
        check("ItemEvents: the first answer not null, the rest not asked; UseItemCallback: the first not PASS; ALLOW stops at a false",
                net.fabricmc.fabric.api.event.player.ItemEvents.USE.invoker().use(null, null, null) == net.minecraft.world.InteractionResult.FAIL
                        && net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.invoker().interact(null, null, null) == net.minecraft.world.InteractionResult.CONSUME
                        && !net.fabricmc.fabric.api.event.client.player.ClientHotbarScrollEvents.ALLOW.invoker().allowScroll(null, 0, 4, 0, 0)
                        && net.fabricmc.fabric.api.event.client.player.ClientHotbarScrollEvents.ALLOW.invoker().allowScroll(null, 0, 5, 0, 0)
                        && asked.equals(List.of("first", "allow 5")));
        check("fake players: Fabric's UUID, and a null level or profile refused in Fabric's words",
                net.fabricmc.fabric.api.entity.FakePlayer.DEFAULT_UUID.toString().equals("41c82c87-7afb-4024-ba57-13d2c99cae77")
                        && throwsWith(() -> net.fabricmc.fabric.api.entity.FakePlayer.get((net.minecraft.server.level.ServerLevel) null), "Level may not be null.")
                        && throwsWith(() -> net.fabricmc.fabric.api.entity.FakePlayer.get(null, null), "Level may not be null."));
    }

    /** The items' default components, bound as a server binds them as it loads: stacks need them. */
    private static void itemsBound() {
        net.minecraft.core.HolderLookup.Provider world = net.minecraft.data.registries.VanillaRegistries.createWorldLookup();
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(net.minecraft.data.registries.VanillaRegistries.createReloadableLookup(world))
                .forEach(net.minecraft.core.component.DataComponentInitializers.PendingComponents::apply);
    }

    /** A storage of one item variant, up to ten: what the transactions are tried on. */
    private static final class Ten extends net.fabricmc.fabric.api.transfer.v1.storage.base.SingleVariantStorage<
            net.fabricmc.fabric.api.transfer.v1.item.ItemVariant> {
        int finalCommits;

        @Override
        protected net.fabricmc.fabric.api.transfer.v1.item.ItemVariant getBlankVariant() {
            return net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.blank();
        }

        @Override
        protected long getCapacity(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant variant) {
            return 10;
        }

        @Override
        protected void onFinalCommit() {
            finalCommits++;
        }
    }

    /** Fabric API's transactions: commit, abort, nesting, the callbacks' order, and Fabric's refusals. */
    private static void transactions() {
        net.fabricmc.fabric.api.transfer.v1.item.ItemVariant dirt = net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.DIRT);
        Ten ten = new Ten();
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            ten.insert(dirt, 4, tx);
            tx.commit();
        }
        long committed = ten.getAmount();
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            ten.insert(dirt, 3, tx);
            tx.abort();
        }
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            ten.insert(dirt, 2, tx);
        }
        check("transactions: a commit keeps what was done (once told, at the end), an abort or a close undoes it",
                committed == 4 && ten.getAmount() == 4 && ten.variant.equals(dirt) && ten.finalCommits == 1);

        long inner;
        long afterNestedAbort;
        try (var outer = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            ten.extract(dirt, 1, outer);
            try (var nested = outer.openNested()) {
                ten.extract(dirt, 3, nested);
                inner = ten.getAmount();
            }
            afterNestedAbort = ten.getAmount();
            try (var nested = outer.openNested()) {
                ten.insert(dirt, 5, nested);
                nested.commit();
            }
            outer.abort();
        }
        check("transactions: a nested abort puts back what it did, the outer's own kept; a nested commit is undone by the outer abort",
                inner == 0 && afterNestedAbort == 3 && ten.getAmount() == 4 && ten.finalCommits == 1);

        Ten untouched = new Ten();
        long nestedOnly;
        try (var outer = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            try (var nested = outer.openNested()) {
                untouched.insert(dirt, 6, nested);
                nested.commit();
            }
            nestedOnly = untouched.getAmount();
            outer.abort();
        }
        check("transactions: what only a nested transaction did, committed, is the outer's to keep or undo (its abort undoes it, nobody told)",
                nestedOnly == 6 && untouched.getAmount() == 0 && untouched.variant.isBlank() && untouched.finalCommits == 0);

        List<String> order = new ArrayList<>();
        try (var outer = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            outer.addCloseCallback((t, r) -> order.add("outer a " + r));
            outer.addOuterCloseCallback(r -> order.add("outer-close 1 " + r));
            try (var nested = outer.openNested()) {
                nested.addCloseCallback((t, r) -> order.add("nested a " + r));
                nested.addCloseCallback((t, r) -> order.add("nested b " + r));
                nested.addOuterCloseCallback(r -> order.add("outer-close 2 " + r + " " + net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.getLifecycle()));
                nested.commit();
            }
            outer.addCloseCallback((t, r) -> order.add("outer b " + r + " " + t.nestingDepth()));
            outer.commit();
        }
        check("transactions: close callbacks last to first, nested as they close; outer close callbacks after, last to first, while OUTER_CLOSING",
                order.equals(List.of("nested b COMMITTED", "nested a COMMITTED", "outer b COMMITTED 0", "outer a COMMITTED",
                        "outer-close 2 COMMITTED OUTER_CLOSING", "outer-close 1 COMMITTED")));

        boolean refusals;
        try (var outer = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            var nested = outer.openNested();
            refusals = throwsWith(net.fabricmc.fabric.api.transfer.v1.transaction.Transaction::openOuter, "An outer transaction is already active on this thread.")
                    && throwsWith(outer::commit, "Transaction function was called on a transaction with depth 0, but the current transaction has depth 1.")
                    && throwsWith(() -> outer.getOpenTransaction(2), "There is no open transaction for nesting depth 2")
                    && throwsWith(() -> outer.getOpenTransaction(-1), "Nesting depth may not be negative.")
                    && net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.getCurrentUnsafe() == nested
                    && net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.isOpen();
            nested.abort();
            refusals &= throwsWith(nested::commit, "Transaction function was called on a transaction with depth 1, but the current transaction has depth 0.")
                    && throwsWith(() -> ten.insert(dirt, 1, null), "");
        }
        boolean thread = false;
        try (var outer = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            Throwable[] seen = new Throwable[1];
            Thread other = new Thread(() -> {
                try {
                    outer.openNested();
                } catch (Throwable t) {
                    seen[0] = t;
                }
            }, "another");
            other.start();
            try {
                other.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            thread = seen[0] != null && String.valueOf(seen[0].getMessage()).startsWith("Attempted to access transaction state from thread another,");
        }
        check("transactions: refused as Fabric refuses (a second outer, a call on one not innermost, depths out of range, another thread), in Fabric's words",
                refusals && thread && !net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.isOpen()
                        && net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.getLifecycle() == net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.Lifecycle.NONE);
        List<String> thrown = new ArrayList<>();
        try (var outer = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            outer.addCloseCallback((t, r) -> thrown.add("ran"));
            outer.addCloseCallback((t, r) -> {
                throw new IllegalStateException("boom");
            });
            outer.commit();
        } catch (RuntimeException e) {
            thrown.add(e.getMessage() + " / " + e.getCause().getMessage());
        }
        check("transactions: a callback's exception lets the others run, then is thrown, wrapped in Fabric's words",
                thrown.equals(List.of("ran", "Encountered an exception while invoking a transaction close callback. / boom"))
                        && !net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.isOpen());
    }

    /** A container's storage: into and out of a SimpleContainer, as much as fits, undone by an abort. */
    private static void containerStorage() {
        var dirt = net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.DIRT);
        var stone = net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.STONE);
        net.minecraft.world.SimpleContainer box = new net.minecraft.world.SimpleContainer(3);
        box.setItem(1, new net.minecraft.world.item.ItemStack(Items.STONE, 60));
        var storage = net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage.of(box, null);
        long in;
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            in = storage.insert(dirt, 100, tx);
            tx.commit();
        }
        check("container storage: as much as fits goes in, each slot to its stack's size (64 + 64 of 100 into the free two)",
                in == 100 && box.getItem(0).is(Items.DIRT) && box.getItem(0).getCount() == 64 && box.getItem(2).getCount() == 36
                        && box.getItem(1).getCount() == 60 && storage.getSlots().size() == 3 && storage.getSlot(1).getResource().equals(stone));
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            long out = storage.extract(dirt, 70, tx);
            long more = storage.insert(stone, 10, tx);
            check("container storage: extract takes no more than it's asked; both go slot by slot, in order, as Fabric's combined storage",
                    out == 70 && more == 10 && box.getItem(0).is(Items.STONE) && box.getItem(0).getCount() == 10
                            && box.getItem(1).getCount() == 60 && box.getItem(2).getCount() == 30);
            tx.abort();
        }
        check("container storage: aborted, every slot is as it was, the same stacks",
                box.getItem(0).getCount() == 64 && box.getItem(1).getCount() == 60 && box.getItem(2).getCount() == 36 && box.getItem(2).is(Items.DIRT));
        long moved = net.fabricmc.fabric.api.transfer.v1.storage.StorageUtil.move(storage,
                net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage.of(new net.minecraft.world.SimpleContainer(1), null),
                v -> v.equals(stone), 5, null);
        check("StorageUtil.move: only what the filter lets through, no more than asked",
                moved == 5 && box.getItem(1).getCount() == 55
                        && net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage.of(box, null) == storage);
        check("container storage: a blank or negative ask is refused as Fabric refuses it",
                throwsWith(() -> storage.insert(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.blank(), 1, null), "")
                        && throwsWith(() -> net.fabricmc.fabric.api.transfer.v1.storage.StoragePreconditions.notNegative(-1),
                                "Amount may not be negative, but it is: -1"));
    }

    /** Item and fluid variants: one per item, equal by components, what Fabric says they are. */
    private static void variants() {
        var dirt = net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.DIRT);
        net.minecraft.world.item.ItemStack named = new net.minecraft.world.item.ItemStack(Items.DIRT, 3);
        named.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Gold"));
        var gold = net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(named);
        check("item variants: one per item without components; with them, equal by them, never to the plain one",
                dirt == net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(new net.minecraft.world.item.ItemStack(Items.DIRT, 5))
                        && gold.equals(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(named.copy()))
                        && gold.hashCode() == net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(named.copy()).hashCode()
                        && !gold.equals(dirt) && gold.isOf(Items.DIRT) && gold.hasComponents() && !dirt.hasComponents()
                        && gold.matches(named) && !dirt.matches(named) && gold.getComponents().get(DataComponents.CUSTOM_NAME) != null);
        net.minecraft.world.item.ItemStack back = gold.toStack(7);
        check("item variants: a stack made of one has its components and the count asked; blank is air",
                back.getCount() == 7 && back.getHoverName().getString().equals("Gold")
                        && net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.blank().isBlank()
                        && net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(net.minecraft.world.item.ItemStack.EMPTY).isBlank()
                        && net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.DIRT, gold.getComponentsPatch()).equals(gold) && dirt.getItem() == Items.DIRT);
        var water = net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.WATER);
        // 26.4 has no flowing fluids of their own: water flows as water
        check("fluid variants: a flowing fluid (where the game has one) is its source's; empty is blank",
                BuiltInRegistries.FLUID.getOptional(Identifier.withDefaultNamespace("flowing_water"))
                        .map(f -> net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(f) == water).orElse(true)
                        && net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.blank().isBlank()
                        && net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.EMPTY).isBlank()
                        && water.isOf(net.minecraft.world.level.material.Fluids.WATER) && !water.isBlank());
        check("fluid attributes: water's and lava's handlers as Fabric's (lava's light 15, 1300 K, 6000 thick without a level; water's 300 K, 1000)",
                net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.getLuminance(
                        net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.LAVA)) == 15
                        && net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.getTemperature(
                        net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.LAVA)) == 1300
                        && net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.getViscosity(
                        net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.LAVA), null)
                        == net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants.LAVA_VISCOSITY
                        && net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.getViscosity(water, null) == 1000
                        && net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.getTemperature(water) == 300
                        && net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.getName(water).getString().equals("Water")
                        && net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.isLighterThanAir(water) == false);
    }

    /** A context for the stack in a container's one slot: what the item becomes, it becomes there. */
    private static net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext inSlot(net.minecraft.world.SimpleContainer c) {
        return net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext.ofSingleSlot(
                net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage.of(c, null).getSlot(0));
    }

    /** Fabric's own registrations for the game's vessels: buckets, bottles, cauldrons, shulker boxes. */
    private static void vessels() {
        var water = net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.WATER);
        net.minecraft.world.SimpleContainer held = new net.minecraft.world.SimpleContainer(new net.minecraft.world.item.ItemStack(Items.WATER_BUCKET));
        var full = inSlot(held).find(net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.ITEM);
        var view = full == null ? null : full.iterator().next();
        boolean seen = view != null && view.getResource().equals(water) && view.getAmount() == 81000;
        long drained;
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            drained = full == null ? -1 : full.extract(water, net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants.BUCKET, tx);
            tx.commit();
        }
        check("buckets: a water bucket holds a bucket of water (81000), and drained it's an empty bucket",
                seen && drained == 81000 && held.getItem(0).is(Items.BUCKET) && held.getItem(0).getCount() == 1);
        long filled;
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            filled = inSlot(held).find(net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.ITEM)
                    .insert(net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(net.minecraft.world.level.material.Fluids.LAVA), 81000, tx);
            tx.commit();
        }
        check("buckets: an empty bucket takes a bucket of lava, and is a lava bucket", filled == 81000 && held.getItem(0).is(Items.LAVA_BUCKET));
        net.minecraft.world.SimpleContainer bottle = new net.minecraft.world.SimpleContainer(new net.minecraft.world.item.ItemStack(Items.GLASS_BOTTLE));
        long poured;
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            poured = inSlot(bottle).find(net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.ITEM).insert(water, 81000, tx);
            tx.commit();
        }
        var potion = inSlot(bottle).find(net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.ITEM);
        check("bottles: a glass bottle takes a third of a bucket of water (27000), and is a water bottle, holding it",
                poured == 27000 && bottle.getItem(0).is(Items.POTION) && potion != null && potion.iterator().next().getAmount() == 27000
                        && potion.iterator().next().getResource().equals(water));
        var constant = net.fabricmc.fabric.api.transfer.v1.context.ContainerItemContext.withConstant(new net.minecraft.world.item.ItemStack(Items.WATER_BUCKET));
        long fromConstant;
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            fromConstant = constant.find(net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage.ITEM).extract(water, 81000, tx);
            tx.commit();
        }
        check("a constant context gives what's asked and stays as it was, as Fabric's",
                fromConstant == 81000 && constant.getItemVariant().isOf(Items.WATER_BUCKET)
                        && constant.getMainSlot().insert(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.DIRT), 1, null) == 0);
        var cauldron = net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent.getForBlock(Blocks.WATER_CAULDRON);
        check("cauldrons: the game's three, as Fabric registers them (water in thirds, by its level); a block again is its registration",
                cauldron.fluid == net.minecraft.world.level.material.Fluids.WATER && cauldron.amountPerLevel == 27000 && cauldron.maxLevel == 3
                        && net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent.getForFluid(net.minecraft.world.level.material.Fluids.LAVA).block == Blocks.LAVA_CAULDRON
                        && net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent.getForBlock(Blocks.CAULDRON).fluid == net.minecraft.world.level.material.Fluids.EMPTY
                        && net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent.registerCauldron(Blocks.WATER_CAULDRON,
                                net.minecraft.world.level.material.Fluids.LAVA, 1, null) == cauldron
                        && throwsWith(() -> net.fabricmc.fabric.api.transfer.v1.fluid.CauldronFluidContent.registerCauldron(
                                Blocks.STONE, net.minecraft.world.level.material.Fluids.LAVA, 1, null), "Fluid already has a mapping for a different block."));
        net.minecraft.world.SimpleContainer shulker = new net.minecraft.world.SimpleContainer(new net.minecraft.world.item.ItemStack(Items.SHULKER_BOX));
        long packed;
        long boxed;
        try (var tx = net.fabricmc.fabric.api.transfer.v1.transaction.Transaction.openOuter()) {
            var inside = inSlot(shulker).find(net.fabricmc.fabric.api.transfer.v1.item.ItemStorage.ITEM);
            packed = inside.insert(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.DIRT), 100, tx);
            boxed = inside.insert(net.fabricmc.fabric.api.transfer.v1.item.ItemVariant.of(Items.SHULKER_BOX), 1, tx);
            tx.commit();
        }
        var contents = shulker.getItem(0).get(DataComponents.CONTAINER);
        check("shulker boxes: items go into the box's contents, never a shulker box",
                packed == 100 && boxed == 0 && shulker.getItem(0).is(Items.SHULKER_BOX) && contents != null
                        && contents.nonEmptyItemCopyStream().mapToInt(net.minecraft.world.item.ItemStack::getCount).sum() == 100);
    }

    /** The lookups: one per id and classes, Fabric's refusals, the first provider kept. */
    private static void lookups() {
        Identifier id = Identifier.fromNamespaceAndPath("selftest", "lookup");
        var items = net.fabricmc.fabric.api.lookup.v1.item.ItemApiLookup.get(id, String.class, Integer.class);
        items.registerForItems((stack, n) -> "first " + n, Items.DIRT);
        items.registerForItems((stack, n) -> "second " + n, Items.DIRT, Items.STONE);
        items.registerFallback((stack, n) -> stack.is(Items.APPLE) ? "fallback" : null);
        check("item lookups: the same for the same id and classes; the first provider for an item is kept; fallbacks after",
                items == net.fabricmc.fabric.api.lookup.v1.item.ItemApiLookup.get(id, String.class, Integer.class)
                        && "first 1".equals(items.find(new net.minecraft.world.item.ItemStack(Items.DIRT), 1))
                        && "second 2".equals(items.find(new net.minecraft.world.item.ItemStack(Items.STONE), 2))
                        && "fallback".equals(items.find(new net.minecraft.world.item.ItemStack(Items.APPLE), 3))
                        && items.find(new net.minecraft.world.item.ItemStack(Items.GLASS), 4) == null
                        && items.getId().equals(id) && items.apiClass() == String.class && items.contextClass() == Integer.class);
        check("lookups: an id taken with other classes, a null, or nothing to register for is refused in Fabric's words",
                throwsWith(() -> net.fabricmc.fabric.api.lookup.v1.item.ItemApiLookup.get(id, Object.class, Integer.class),
                        "Lookup with id selftest:lookup is already registered with api class java.lang.String and context class java.lang.Integer."
                                + " It can't be registered with api class java.lang.Object and context class java.lang.Integer.")
                        && throwsWith(() -> items.registerForItems((s, n) -> "x"), "Must register at least one ItemLike instance with an ItemApiProvider.")
                        && throwsWith(() -> items.registerForItems(null, Items.DIRT), "ItemApiProvider may not be null.")
                        && throwsWith(() -> items.find(null, 1), "ItemStack may not be null.")
                        && throwsWith(() -> items.registerSelf(Items.DIRT), "Failed to register self-implementing items."));
        var blocks = net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup.get(id, String.class, Integer.class);
        net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup.BlockApiProvider<String, Integer> one = (l, p, s, b, n) -> "one";
        blocks.registerForBlocks(one, Blocks.CHEST);
        blocks.registerForBlocks((l, p, s, b, n) -> "two", Blocks.CHEST);
        check("block lookups: their own map, by id apart from items'; the first provider for a block kept; Fabric's refusals",
                blocks.getProvider(Blocks.CHEST) == one && blocks.getProvider(Blocks.STONE) == null
                        && throwsWith(() -> blocks.registerForBlocks(one), "Must register at least one Block instance with a BlockApiProvider.")
                        && throwsWith(() -> blocks.find(null, null, null, null, 1), "Level may not be null.")
                        && throwsWith(() -> blocks.registerForBlockEntities((b, n) -> "x"), "Must register at least one BlockEntityType instance with a BlockEntityApiProvider.")
                        && throwsWith(() -> net.fabricmc.fabric.api.lookup.v1.block.BlockApiCache.create(blocks, null, net.minecraft.core.BlockPos.ZERO),
                                "ServerLevel may not be null."));
        var entities = net.fabricmc.fabric.api.lookup.v1.entity.EntityApiLookup.get(id, String.class, Integer.class);
        net.fabricmc.fabric.api.lookup.v1.entity.EntityApiLookup.EntityApiProvider<String, Integer> pig = (e, n) -> "pig";
        entities.registerForTypes(pig, net.minecraft.world.entity.EntityTypes.PIG);
        entities.registerForTypes((e, n) -> "other", net.minecraft.world.entity.EntityTypes.PIG);
        check("entity lookups: the first provider for a type kept; Fabric's refusals",
                entities.getProvider(net.minecraft.world.entity.EntityTypes.PIG) == pig
                        && throwsWith(() -> entities.registerForTypes(pig), "Must register at least one EntityType instance with an EntityApiProvider.")
                        && throwsWith(() -> entities.find(null, 1), "Entity may not be null."));
        var map = net.fabricmc.fabric.api.lookup.v1.custom.ApiProviderMap.<String, String>create();
        check("ApiProviderMap: putIfAbsent keeps the first, nulls refused in Fabric's words",
                map.putIfAbsent("a", "1") == null && "1".equals(map.putIfAbsent("a", "2")) && "1".equals(map.get("a"))
                        && throwsWith(() -> map.get(null), "Key may not be null.") && throwsWith(() -> map.putIfAbsent("b", null), "Provider may not be null."));
        var lookups = net.fabricmc.fabric.api.lookup.v1.custom.ApiLookupMap.<Object>create((i, a, c) -> i + " " + a.getSimpleName());
        Object made = lookups.getLookup(id, String.class, Integer.class);
        check("ApiLookupMap: one lookup per id, made once, listed; other classes refused",
                made == lookups.getLookup(id, String.class, Integer.class) && "selftest:lookup String".equals(made)
                        && lookups.iterator().hasNext() && throwsWith(() -> lookups.getLookup(id, Object.class, Integer.class), "is already registered"));
    }

    /** The modules Embroidery says it brings whole (FabricLoader answers isModLoaded by them) are the ones checked whole. */
    private static void wholeModules() throws IOException {
        Set<String> listed = new HashSet<>(resource("META-INF/embroidery/modules.txt").lines()
                .map(String::trim).filter(l -> !l.isEmpty() && !l.startsWith("#")).toList());
        check("the modules Embroidery says are whole (" + String.join(", ", new java.util.TreeSet<>(listed)) + ") are those checked whole",
                listed.equals(WHOLE));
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
